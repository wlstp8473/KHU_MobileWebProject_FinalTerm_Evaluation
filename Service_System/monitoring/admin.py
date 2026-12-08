import mimetypes

from django.contrib import admin
from django.core.exceptions import PermissionDenied
from django.http import FileResponse, Http404
from django.urls import path, reverse
from django.utils.html import format_html
from django.views.decorators.http import require_safe

from .models import MonitoringEvent, DeviceToken


@admin.register(MonitoringEvent)
class MonitoringEventAdmin(admin.ModelAdmin):

    list_display = (
        "id",
        "event_type",
        "status",
        "occurred_at",
        "acknowledged_at",
        "created_at"
    )

    list_filter = (
        "event_type",
        "status",
        "occurred_at"
    )

    search_fields = (
        "event_id",
        "description"
    )

    ordering = ("-occurred_at", "-id")

    readonly_fields = (
        "event_id",
        "event_type",
        "occurred_at",
        "description",
        "status",
        "acknowledged_at",
        "created_at",
        "evidence_image_filename",
        "evidence_image"
    )

    exclude = ("image",)

    def has_add_permission(self, request):
        return False

    def has_change_permission(
        self, request, obj=None
    ):
        return False

    def has_delete_permission(
        self, request, obj=None
    ):
        return False

    # 관리자 전용 증거 이미지 조회 URL
    def get_urls(self):

        custom_urls = [
            path(
                "<int:object_id>/evidence-image/",
                self.admin_site.admin_view(
                    require_safe(self.evidence_image_view)
                ),
                name="monitoring_monitoringevent_evidence_image"
            )
        ]

        return custom_urls + super().get_urls()

    # 증거 이미지 파일명 표시
    @admin.display(description="Evidence image filename")
    def evidence_image_filename(self, obj):

        if not obj or not obj.image:
            return "-"

        return obj.image.name

    # 관리자 상세 화면 이미지 미리보기
    @admin.display(description="Evidence image")
    def evidence_image(self, obj):

        if not obj or not obj.pk or not obj.image:
            return "No evidence image."

        image_url = reverse(
            "admin:monitoring_monitoringevent_evidence_image",
            args=[obj.pk],
            current_app=self.admin_site.name
        )

        return format_html(
            '<a href="{}" target="_blank" '
            'rel="noopener noreferrer">'
            '<img src="{}" alt="Evidence image" '
            'style="max-width: 800px; width: 100%; '
            'height: auto; border: 1px solid #ccc; '
            'border-radius: 4px;" />'
            '</a>',
            image_url,
            image_url
        )

    # 관리자 인증 및 조회 권한 기반 이미지 응답
    def evidence_image_view(self, request, object_id):

        if not self.has_view_permission(request):
            raise PermissionDenied

        event = self.get_object(
            request,
            str(object_id)
        )

        if event is None:
            raise Http404("Event not found.")

        if not self.has_view_permission(request, event):
            raise PermissionDenied

        if not event.image:
            raise Http404("Image not found.")

        content_type = mimetypes.guess_type(
            event.image.name
        )[0]

        if content_type not in (
            "image/jpeg",
            "image/png"
        ):
            raise Http404("Unsupported image type.")

        try:

            image_file = event.image.open("rb")

        except FileNotFoundError:

            raise Http404("Image not found.")

        response = FileResponse(
            image_file,
            content_type=content_type
        )

        response["Cache-Control"] = "private, no-store"
        response["X-Content-Type-Options"] = "nosniff"

        return response


@admin.register(DeviceToken)
class DeviceTokenAdmin(admin.ModelAdmin):

    list_display = (
        "id",
        "user",
        "is_active",
        "created_at",
        "updated_at"
    )

    list_filter = ("is_active",)

    readonly_fields = (
        "user",
        "is_active",
        "created_at",
        "updated_at"
    )

    exclude = ("token",)

    def has_add_permission(self, request):
        return False

    def has_change_permission(
        self, request, obj=None
    ):
        return False

    def has_delete_permission(
        self, request, obj=None
    ):
        return False
