from django.urls import path

from .views import (
    EventListCreateView,
    EventDetailView,
    EventImageView,
    DashboardView,
    DeviceTokenView
)


app_name = "monitoring"


urlpatterns = [

    path(
        "events/",
        EventListCreateView.as_view(),
        name="event-list"
    ),

    path(
        "events/<int:pk>/",
        EventDetailView.as_view(),
        name="event-detail"
    ),

    path(
        "events/<int:pk>/image/",
        EventImageView.as_view(),
        name="event-image"
    ),

    path(
        "dashboard/",
        DashboardView.as_view(),
        name="dashboard"
    ),

    path(
        "devices/token/",
        DeviceTokenView.as_view(),
        name="device-token"
    )
]