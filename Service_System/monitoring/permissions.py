from rest_framework.permissions import BasePermission


class IsEdgeUser(BasePermission):

    message = "Edge account required."

    def has_permission(self, request, view):

        user = request.user

        return bool(
            user
            and user.is_authenticated
            and user.is_active
            and not user.is_staff
            and user.groups.filter(
                name="Edge"
            ).exists()
        )


class IsMonitoringAdmin(BasePermission):

    message = "Administrator account required."

    def has_permission(self, request, view):

        user = request.user

        return bool(
            user
            and user.is_authenticated
            and user.is_active
            and user.is_staff
            and not user.groups.filter(
                name="EvaluationViewer"
            ).exists()
        )