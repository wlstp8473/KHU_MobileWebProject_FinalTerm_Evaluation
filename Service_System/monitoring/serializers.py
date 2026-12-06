
from rest_framework import serializers
from rest_framework.reverse import reverse

from .models import MonitoringEvent, DeviceToken


class MonitoringEventCreateSerializer(serializers.Serializer):

    event_id = serializers.UUIDField()

    event_type = serializers.ChoiceField(
        choices=MonitoringEvent.EventType.choices
    )

    occurred_at = serializers.DateTimeField()

    description = serializers.CharField(
        max_length=2000
    )

    image = serializers.ImageField()

    def validate_image(self, image):

        max_size = 5 * 1024 * 1024

        if image.size > max_size:
            raise serializers.ValidationError(
                "Image size must not exceed 5MB."
            )

        image_format = getattr(
            image.image,
            "format",
            None
        )

        if image_format not in ("JPEG", "PNG"):
            raise serializers.ValidationError(
                "Only JPEG and PNG images are allowed."
            )

        return image


class MonitoringEventSerializer(
    serializers.ModelSerializer
):

    image_url = serializers.SerializerMethodField()

    class Meta:

        model = MonitoringEvent

        fields = (
            "id",
            "event_id",
            "event_type",
            "occurred_at",
            "description",
            "image_url",
            "status",
            "acknowledged_at",
            "created_at"
        )

        read_only_fields = fields

    def get_image_url(self, obj):

        return reverse(
            "monitoring:event-image",
            kwargs={"pk": obj.pk},
            request=self.context.get("request")
        )


class EventAcknowledgementSerializer(
    serializers.Serializer
):

    status = serializers.ChoiceField(
        choices=[
            MonitoringEvent.Status.CONFIRMED
        ]
    )


class DeviceTokenSerializer(serializers.Serializer):

    token = serializers.CharField(
        max_length=512,
        trim_whitespace=True,
        write_only=True
    )
