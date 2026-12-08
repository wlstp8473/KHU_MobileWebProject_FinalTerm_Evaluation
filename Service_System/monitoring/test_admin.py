import io
import tempfile
import uuid

from PIL import Image

from django.contrib.auth import get_user_model
from django.contrib.auth.models import Permission
from django.core.files.storage import FileSystemStorage
from django.core.files.uploadedfile import SimpleUploadedFile
from django.test import TestCase
from django.urls import reverse
from django.utils import timezone

from .models import MonitoringEvent


User = get_user_model()


class MonitoringAdminImageTest(TestCase):

    def setUp(self):

        # 실제 증거 이미지와 분리된 테스트 저장소
        self.temp_dir = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp_dir.cleanup)

        image_field = MonitoringEvent._meta.get_field("image")

        original_storage = image_field.storage

        image_field.storage = FileSystemStorage(
            location=self.temp_dir.name
        )

        self.addCleanup(
            setattr,
            image_field,
            "storage",
            original_storage
        )

        # 전체 권한을 가진 관리자
        self.admin_user = User.objects.create_superuser(
            username="image_test_admin",
            password="test-password"
        )

        # 일반 사용자
        self.normal_user = User.objects.create_user(
            username="image_test_normal",
            password="test-password"
        )

        # MonitoringEvent 조회 권한이 없는 staff
        self.staff_user = User.objects.create_user(
            username="image_test_staff",
            password="test-password",
            is_staff=True
        )

        # MonitoringEvent 조회 권한이 있는 staff
        self.viewer_user = User.objects.create_user(
            username="image_test_viewer",
            password="test-password",
            is_staff=True
        )

        view_permission = Permission.objects.get(
            content_type__app_label="monitoring",
            codename="view_monitoringevent"
        )

        self.viewer_user.user_permissions.add(
            view_permission
        )

        # 테스트용 JPEG 이미지 생성
        buffer = io.BytesIO()

        Image.new(
            "RGB",
            (64, 64),
            color="white"
        ).save(buffer, format="JPEG")

        self.image_bytes = buffer.getvalue()

        image = SimpleUploadedFile(
            "5604_admin_test.jpg",
            self.image_bytes,
            content_type="image/jpeg"
        )

        self.event = MonitoringEvent.objects.create(
            event_id=uuid.uuid4(),
            event_type=MonitoringEvent.EventType.RESTRICTED_ENTRY,
            occurred_at=timezone.now(),
            description="Admin image test",
            image=image
        )

        self.image_url = reverse(
            "admin:monitoring_monitoringevent_evidence_image",
            args=[self.event.pk]
        )

        self.detail_url = reverse(
            "admin:monitoring_monitoringevent_change",
            args=[self.event.pk]
        )

    # T1. 관리자 상세 화면
    def test_01_admin_detail_contains_image(self):

        self.client.force_login(self.admin_user)

        response = self.client.get(self.detail_url)

        self.assertEqual(response.status_code, 200)

        self.assertContains(
            response,
            self.event.image.name
        )

        self.assertContains(
            response,
            f'src="{self.image_url}"'
        )

    # T2. 관리자 이미지 조회 및 보안 헤더
    def test_02_admin_can_read_image(self):

        self.client.force_login(self.admin_user)

        response = self.client.get(self.image_url)

        self.assertEqual(response.status_code, 200)

        try:

            self.assertEqual(
                response["Content-Type"],
                "image/jpeg"
            )

            self.assertIn(
                "no-store",
                response["Cache-Control"]
            )

            self.assertEqual(
                response["X-Content-Type-Options"],
                "nosniff"
            )

            self.assertEqual(
                b"".join(response.streaming_content),
                self.image_bytes
            )

        finally:
            response.close()

    # T3. 비로그인 사용자 접근 제한
    def test_03_anonymous_cannot_read_image(self):

        response = self.client.get(self.image_url)

        self.assertEqual(response.status_code, 302)

        self.assertIn(
            reverse("admin:login"),
            response.url
        )

    # T4. 일반 사용자 접근 제한
    def test_04_normal_user_cannot_read_image(self):

        self.client.force_login(self.normal_user)

        response = self.client.get(self.image_url)

        self.assertEqual(response.status_code, 302)

        self.assertIn(
            reverse("admin:login"),
            response.url
        )

    # T5. 조회 권한 없는 staff 접근 제한
    def test_05_staff_without_permission_denied(self):

        self.client.force_login(self.staff_user)

        response = self.client.get(self.image_url)

        self.assertEqual(response.status_code, 403)

    # T6. 조회 권한이 있는 staff 접근 허용
    def test_06_staff_with_permission_allowed(self):

        self.client.force_login(self.viewer_user)

        response = self.client.get(self.image_url)

        try:
            self.assertEqual(response.status_code, 200)
        finally:
            response.close()

    # T7. 존재하지 않는 이벤트
    def test_07_missing_event_returns_404(self):

        self.client.force_login(self.admin_user)

        missing_url = reverse(
            "admin:monitoring_monitoringevent_evidence_image",
            args=[self.event.pk + 99999]
        )

        response = self.client.get(missing_url)

        self.assertEqual(response.status_code, 404)

    # T8. 실제 이미지 파일 누락
    def test_08_missing_image_returns_404(self):

        self.client.force_login(self.admin_user)

        self.event.image.storage.delete(
            self.event.image.name
        )

        response = self.client.get(self.image_url)

        self.assertEqual(response.status_code, 404)

    # T9. POST 요청 제한
    def test_09_post_not_allowed(self):

        self.client.force_login(self.admin_user)

        response = self.client.post(self.image_url)

        self.assertEqual(response.status_code, 405)

    # T10. 비공개 이미지 직접 접근 제한
    def test_10_private_image_not_public(self):

        response = self.client.get(
            f"/private_media/{self.event.image.name}"
        )

        self.assertEqual(response.status_code, 404)

class EvaluationViewerPermissionTest(TestCase):

    def test_evaluation_viewer_api_permission(self):
        from django.contrib.auth import get_user_model
        from django.contrib.auth.models import Group
        from types import SimpleNamespace

        from monitoring.permissions import (
            IsMonitoringAdmin,
            IsEdgeUser,
        )

        User = get_user_model()

        viewer = User.objects.create_user(
            username="test_evaluation_viewer",
            is_staff=True,
            is_active=True,
        )

        group, _ = Group.objects.get_or_create(
            name="EvaluationViewer"
        )

        viewer.groups.add(group)

        request = SimpleNamespace(user=viewer)

        self.assertFalse(
            IsMonitoringAdmin().has_permission(
                request, None
            )
        )

        self.assertFalse(
            IsEdgeUser().has_permission(
                request, None
            )
        )

    def test_existing_admin_api_permission(self):
        from django.contrib.auth import get_user_model
        from types import SimpleNamespace

        from monitoring.permissions import (
            IsMonitoringAdmin,
        )

        User = get_user_model()

        admin_user = User.objects.create_user(
            username="test_operating_admin",
            is_staff=True,
            is_superuser=True,
            is_active=True,
        )

        request = SimpleNamespace(user=admin_user)

        self.assertTrue(
            IsMonitoringAdmin().has_permission(
                request, None
            )
        )