import mimetypes

from datetime import datetime, time, timedelta
from zoneinfo import ZoneInfo
from functools import partial

from .fcm_service import send_event_notification

from django.db import IntegrityError, transaction
from django.http import FileResponse
from django.shortcuts import get_object_or_404
from django.utils import timezone

from rest_framework import status
from rest_framework.authentication import TokenAuthentication
from rest_framework.exceptions import NotFound, ValidationError
from rest_framework.pagination import PageNumberPagination
from rest_framework.parsers import MultiPartParser, FormParser
from rest_framework.response import Response
from rest_framework.views import APIView

from .models import MonitoringEvent, DeviceToken

from .permissions import (
    IsEdgeUser,
    IsMonitoringAdmin
)

from .serializers import (
    MonitoringEventCreateSerializer,
    MonitoringEventSerializer,
    EventAcknowledgementSerializer,
    DeviceTokenSerializer
)


class EventPagination(PageNumberPagination):

    page_size = 10
    page_size_query_param = "page_size"
    max_page_size = 50


class MonitoringAPIView(APIView):

    authentication_classes = [
        TokenAuthentication
    ]

    permission_classes = [
        IsMonitoringAdmin
    ]


class EventListCreateView(MonitoringAPIView):

    parser_classes = [
        MultiPartParser,
        FormParser
    ]

    def get_permissions(self):

        if self.request.method == "POST":
            return [IsEdgeUser()]

        return [IsMonitoringAdmin()]

    def get(self, request):

        queryset = MonitoringEvent.objects.all()

        event_type = request.query_params.get(
            "event_type"
        )

        event_status = request.query_params.get(
            "status"
        )

        if event_type:

            if event_type not in (
                MonitoringEvent.EventType.values
            ):
                raise ValidationError({
                    "event_type": "Invalid event type."
                })

            queryset = queryset.filter(
                event_type=event_type
            )

        if event_status:

            if event_status not in (
                MonitoringEvent.Status.values
            ):
                raise ValidationError({
                    "status": "Invalid event status."
                })

            queryset = queryset.filter(
                status=event_status
            )

        paginator = EventPagination()

        page = paginator.paginate_queryset(
            queryset,
            request,
            view=self
        )

        serializer = MonitoringEventSerializer(
            page,
            many=True,
            context={"request": request}
        )

        return paginator.get_paginated_response(
            serializer.data
        )


    def post(self, request):

        serializer = MonitoringEventCreateSerializer(
            data=request.data
        )

        serializer.is_valid(raise_exception=True)

        data = serializer.validated_data

        existing = MonitoringEvent.objects.filter(
            event_id=data["event_id"]
        ).first()

        if existing is not None:

            return self.duplicate_response(existing)

        event = MonitoringEvent(**data)

        try:

            with transaction.atomic():

                event.save(force_insert=True)

                # DB Commit 성공 이후 FCM 알림 전송
                transaction.on_commit(
                    partial(
                        send_event_notification,
                        event.pk
                    ),
                    robust=True
                )

        except Exception as exc:

            # Database failure must not leave an
            # unnecessarily stored evidence image.
            if event.image and event.image._committed:

                event.image.storage.delete(
                    event.image.name
                )

            if isinstance(exc, IntegrityError):

                existing = (
                    MonitoringEvent.objects.filter(
                        event_id=data["event_id"]
                    ).first()
                )

                if existing is not None:

                    return self.duplicate_response(
                        existing
                    )

            raise

        return Response(
            {
                "id": event.pk,
                "event_id": str(event.event_id),
                "created": True
            },
            status=status.HTTP_201_CREATED
        )

    @staticmethod
    def duplicate_response(event):

        return Response(
            {
                "id": event.pk,
                "event_id": str(event.event_id),
                "created": False
            },
            status=status.HTTP_200_OK
        )


class EventDetailView(MonitoringAPIView):

    def get(self, request, pk):

        event = get_object_or_404(
            MonitoringEvent,
            pk=pk
        )

        serializer = MonitoringEventSerializer(
            event,
            context={"request": request}
        )

        return Response(serializer.data)

    def patch(self, request, pk):

        serializer = EventAcknowledgementSerializer(
            data=request.data
        )

        serializer.is_valid(raise_exception=True)

        event = get_object_or_404(
            MonitoringEvent,
            pk=pk
        )

        # Conditional UPDATE preserves the original
        # acknowledgement timestamp on repeated calls.
        MonitoringEvent.objects.filter(
            pk=event.pk,
            status=MonitoringEvent.Status.UNCONFIRMED
        ).update(
            status=MonitoringEvent.Status.CONFIRMED,
            acknowledged_at=timezone.now()
        )

        event.refresh_from_db()

        response_serializer = MonitoringEventSerializer(
            event,
            context={"request": request}
        )

        return Response(
            response_serializer.data
        )


class EventImageView(MonitoringAPIView):

    def get(self, request, pk):

        event = get_object_or_404(
            MonitoringEvent,
            pk=pk
        )

        if not event.image:
            raise NotFound("Image not found.")

        try:

            image_file = event.image.open("rb")

        except FileNotFoundError:

            raise NotFound("Image not found.")

        content_type = mimetypes.guess_type(
            event.image.name
        )[0]

        if content_type not in (
            "image/jpeg",
            "image/png"
        ):

            content_type = (
                "application/octet-stream"
            )

        response = FileResponse(
            image_file,
            content_type=content_type
        )

        response["Cache-Control"] = "private, no-store"
        response["X-Content-Type-Options"] = "nosniff"

        return response


class DashboardView(MonitoringAPIView):

    def get(self, request):

        kst = ZoneInfo("Asia/Seoul")

        today = timezone.localdate(
            timezone=kst
        )

        start = datetime.combine(
            today,
            time.min,
            tzinfo=kst
        )

        end = datetime.combine(
            today + timedelta(days=1),
            time.min,
            tzinfo=kst
        )

        queryset = MonitoringEvent.objects.filter(
            occurred_at__gte=start,
            occurred_at__lt=end
        )

        recent_events = queryset[:5]

        return Response({
            "date": today.isoformat(),

            "total_count": queryset.count(),

            "unconfirmed_count": queryset.filter(
                status=MonitoringEvent.Status.UNCONFIRMED
            ).count(),

            "confirmed_count": queryset.filter(
                status=MonitoringEvent.Status.CONFIRMED
            ).count(),

            "recent_events": MonitoringEventSerializer(
                recent_events,
                many=True,
                context={"request": request}
            ).data
        })



class DeviceTokenView(MonitoringAPIView):

    def post(self, request):

        serializer = DeviceTokenSerializer(
            data=request.data
        )

        serializer.is_valid(raise_exception=True)

        device, created = (
            DeviceToken.objects.update_or_create(
                token=serializer.validated_data["token"],
                defaults={
                    "user": request.user,
                    "is_active": True
                }
            )
        )

        return Response(
            {
                "id": device.pk,
                "is_active": device.is_active,
                "created": created
            },
            status=(
                status.HTTP_201_CREATED
                if created
                else status.HTTP_200_OK
            )
        )

    def delete(self, request):

        serializer = DeviceTokenSerializer(
            data=request.data
        )

        serializer.is_valid(raise_exception=True)

        DeviceToken.objects.filter(
            user=request.user,
            token=serializer.validated_data["token"],
            is_active=True
        ).update(
            is_active=False,
            updated_at=timezone.now()
        )

        return Response(
            {
                "is_active": False
            },
            status=status.HTTP_200_OK
        )
