
from django.conf import settings
from django.db import models

from .storage import PrivateMonitoringStorage


class MonitoringEvent(models.Model):

    class EventType(models.TextChoices):
        RESTRICTED_ENTRY = (
            "RESTRICTED_ENTRY",
            "Restricted entry"
        )
        FALL_SUSPECTED = (
            "FALL_SUSPECTED",
            "Fall suspected"
        )

    class Status(models.TextChoices):
        UNCONFIRMED = (
            "UNCONFIRMED",
            "Unconfirmed"
        )
        CONFIRMED = (
            "CONFIRMED",
            "Confirmed"
        )

    event_id = models.UUIDField(
        unique=True,
        editable=False
    )

    event_type = models.CharField(
        max_length=32,
        choices=EventType.choices
    )

    occurred_at = models.DateTimeField()

    description = models.TextField()

    image = models.ImageField(
        storage=PrivateMonitoringStorage(),
        upload_to="events/%Y/%m/%d/",
        max_length=255
    )

    status = models.CharField(
        max_length=16,
        choices=Status.choices,
        default=Status.UNCONFIRMED
    )

    acknowledged_at = models.DateTimeField(
        null=True,
        blank=True
    )

    created_at = models.DateTimeField(
        auto_now_add=True
    )

    class Meta:

        ordering = ["-occurred_at", "-id"]

        indexes = [
            models.Index(
                fields=["occurred_at"],
                name="monitor_occurred_idx"
            ),
            models.Index(
                fields=["status", "occurred_at"],
                name="monitor_status_time_idx"
            )
        ]

        constraints = [
            models.CheckConstraint(
                condition=(
                    models.Q(
                        status="UNCONFIRMED",
                        acknowledged_at__isnull=True
                    )
                    |
                    models.Q(
                        status="CONFIRMED",
                        acknowledged_at__isnull=False
                    )
                ),
                name="monitor_valid_ack_state"
            )
        ]

    def __str__(self):

        return (
            f"{self.event_type} | "
            f"{self.event_id}"
        )


class DeviceToken(models.Model):

    user = models.ForeignKey(
        settings.AUTH_USER_MODEL,
        on_delete=models.CASCADE,
        related_name="monitoring_devices"
    )

    token = models.CharField(
        max_length=512,
        unique=True
    )

    is_active = models.BooleanField(
        default=True
    )

    created_at = models.DateTimeField(
        auto_now_add=True
    )

    updated_at = models.DateTimeField(
        auto_now=True
    )

    class Meta:

        ordering = ["-updated_at", "-id"]

    def __str__(self):

        return f"Device {self.pk} | {self.user_id}"
