
from django.contrib import admin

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
        "created_at"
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
