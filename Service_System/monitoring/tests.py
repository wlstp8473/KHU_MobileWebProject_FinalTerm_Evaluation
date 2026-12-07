
import io
import tempfile

from datetime import datetime, time, timedelta
from uuid import uuid4
from zoneinfo import ZoneInfo

from PIL import Image

from django.contrib.auth import get_user_model
from django.contrib.auth.models import Group
from django.core.files.uploadedfile import SimpleUploadedFile
from django.test import override_settings
from django.urls import reverse
from django.utils import timezone

from unittest.mock import patch

from rest_framework.authtoken.models import Token
from rest_framework.test import APITestCase

from .models import MonitoringEvent, DeviceToken


User = get_user_model()


class MonitoringAPITest(APITestCase):

    def setUp(self):

        # Isolate monitoring evidence files
        self.temp_dir = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp_dir.cleanup)

        image_field = MonitoringEvent._meta.get_field("image")

        # Storage instance is initialized at model import.
        # Temporarily replace it for test isolation.
        original_storage = image_field.storage

        from django.core.files.storage import FileSystemStorage

        image_field.storage = FileSystemStorage(
            location=self.temp_dir.name
        )

        self.addCleanup(
            setattr,
            image_field,
            "storage",
            original_storage
        )

        # Create test accounts
        self.admin_user = User.objects.create_user(
            username="test_admin",
            password="test-password",
            is_staff=True
        )

        self.edge_user = User.objects.create_user(
            username="test_edge",
            password="test-password"
        )

        self.normal_user = User.objects.create_user(
            username="test_normal",
            password="test-password"
        )

        edge_group, _ = Group.objects.get_or_create(
            name="Edge"
        )

        self.edge_user.groups.add(edge_group)

        self.admin_token = Token.objects.create(
            user=self.admin_user
        )

        self.edge_token = Token.objects.create(
            user=self.edge_user
        )

        self.normal_token = Token.objects.create(
            user=self.normal_user
        )

        self.events_url = reverse(
            "monitoring:event-list"
        )

        self.dashboard_url = reverse(
            "monitoring:dashboard"
        )

        self.device_url = reverse(
            "monitoring:device-token"
        )

    # ---------- Helpers ----------

    def authenticate(self, token):

        self.client.credentials(
            HTTP_AUTHORIZATION=f"Token {token.key}"
        )

    def make_image(self):

        buffer = io.BytesIO()

        image = Image.new(
            "RGB",
            (320, 240),
            color="gray"
        )

        image.save(buffer, format="JPEG")

        return SimpleUploadedFile(
            "5604-test.jpg",
            buffer.getvalue(),
            content_type="image/jpeg"
        )

    def event_payload(self, **kwargs):

        payload = {
            "event_id": str(uuid4()),
            "event_type": "RESTRICTED_ENTRY",
            "occurred_at": timezone.now().isoformat(),
            "description": "5604 Monitoring API Test",
            "image": self.make_image()
        }

        payload.update(kwargs)

        return payload

    def create_event(self, **kwargs):

        payload = self.event_payload(**kwargs)

        return MonitoringEvent.objects.create(
            **payload
        )

    def detail_url(self, event):

        return reverse(
            "monitoring:event-detail",
            kwargs={"pk": event.pk}
        )

    def image_url(self, event):

        return reverse(
            "monitoring:event-image",
            kwargs={"pk": event.pk}
        )

    # ---------- Authentication ----------

    def test_01_unauthenticated_requests(self):

        for url in [
            self.events_url,
            self.dashboard_url,
            reverse(
                "monitoring:event-detail",
                kwargs={"pk": 1}
            ),
            reverse(
                "monitoring:event-image",
                kwargs={"pk": 1}
            )
        ]:

            response = self.client.get(url)
            self.assertEqual(response.status_code, 401)

        response = self.client.post(
            self.events_url,
            self.event_payload(),
            format="multipart"
        )

        self.assertEqual(response.status_code, 401)

    def test_02_invalid_token(self):

        self.client.credentials(
            HTTP_AUTHORIZATION="Token invalid-token"
        )

        response = self.client.get(self.events_url)

        self.assertEqual(response.status_code, 401)

    # ---------- Authorization ----------

    def test_03_edge_cannot_read_events(self):

        self.authenticate(self.edge_token)

        response = self.client.get(self.events_url)

        self.assertEqual(response.status_code, 403)

    def test_04_admin_cannot_create_event(self):

        self.authenticate(self.admin_token)

        response = self.client.post(
            self.events_url,
            self.event_payload(),
            format="multipart"
        )

        self.assertEqual(response.status_code, 403)
        self.assertEqual(MonitoringEvent.objects.count(), 0)

    def test_05_normal_user_permissions(self):

        self.authenticate(self.normal_token)

        response = self.client.get(self.events_url)
        self.assertEqual(response.status_code, 403)

        response = self.client.post(
            self.events_url,
            self.event_payload(),
            format="multipart"
        )

        self.assertEqual(response.status_code, 403)

    def test_06_edge_cannot_acknowledge(self):

        event = self.create_event()

        self.authenticate(self.edge_token)

        response = self.client.patch(
            self.detail_url(event),
            {"status": "CONFIRMED"},
            format="json"
        )

        self.assertEqual(response.status_code, 403)

        event.refresh_from_db()

        self.assertEqual(event.status, "UNCONFIRMED")

    # ---------- Event creation ----------

    def test_07_create_restricted_entry(self):

        self.authenticate(self.edge_token)

        response = self.client.post(
            self.events_url,
            self.event_payload(),
            format="multipart"
        )

        self.assertEqual(response.status_code, 201)
        self.assertTrue(response.data["created"])

        event = MonitoringEvent.objects.get()

        self.assertEqual(
            event.event_type,
            "RESTRICTED_ENTRY"
        )

        self.assertEqual(event.status, "UNCONFIRMED")
        self.assertIsNone(event.acknowledged_at)
        self.assertTrue(event.image.storage.exists(
            event.image.name
        ))

    def test_08_create_fall_event(self):

        self.authenticate(self.edge_token)

        response = self.client.post(
            self.events_url,
            self.event_payload(
                event_type="FALL_SUSPECTED"
            ),
            format="multipart"
        )

        self.assertEqual(response.status_code, 201)

        self.assertEqual(
            MonitoringEvent.objects.get().event_type,
            "FALL_SUSPECTED"
        )

    # ---------- Input validation ----------

    def test_09_invalid_uuid(self):

        self.authenticate(self.edge_token)

        response = self.client.post(
            self.events_url,
            self.event_payload(event_id="invalid"),
            format="multipart"
        )

        self.assertEqual(response.status_code, 400)

    def test_10_invalid_event_type(self):

        self.authenticate(self.edge_token)

        response = self.client.post(
            self.events_url,
            self.event_payload(event_type="INVALID"),
            format="multipart"
        )

        self.assertEqual(response.status_code, 400)

    def test_11_invalid_occurred_at(self):

        self.authenticate(self.edge_token)

        response = self.client.post(
            self.events_url,
            self.event_payload(
                occurred_at="invalid-date"
            ),
            format="multipart"
        )

        self.assertEqual(response.status_code, 400)

    def test_12_invalid_image(self):

        self.authenticate(self.edge_token)

        invalid_image = SimpleUploadedFile(
            "invalid.jpg",
            b"not-an-image",
            content_type="image/jpeg"
        )

        response = self.client.post(
            self.events_url,
            self.event_payload(image=invalid_image),
            format="multipart"
        )

        self.assertEqual(response.status_code, 400)
        self.assertEqual(MonitoringEvent.objects.count(), 0)

    # ---------- Idempotency ----------


    @override_settings(FCM_ENABLED=True)
    @patch("monitoring.views.send_event_notification")
    def test_13_duplicate_event(self, mock_send_notification):

        self.authenticate(self.edge_token)

        event_id = str(uuid4())

        # ========================================
        # 1. 최초 이벤트 생성
        # ========================================

        with self.captureOnCommitCallbacks(
            execute=True
        ) as first_callbacks:

            first = self.client.post(
                self.events_url,
                self.event_payload(event_id=event_id),
                format="multipart"
            )

            # Commit 이전에는 FCM을 호출하지 않는다.
            mock_send_notification.assert_not_called()

        self.assertEqual(first.status_code, 201)

        self.assertTrue(first.data["created"])

        # 최초 이벤트의 Commit 콜백은 1개
        self.assertEqual(len(first_callbacks), 1)

        # 최초 이벤트에 대해서만 FCM 함수 호출
        mock_send_notification.assert_called_once_with(
            first.data["id"]
        )

        # ========================================
        # 2. 동일 UUID 이벤트 재요청
        # ========================================

        with self.captureOnCommitCallbacks(
            execute=True
        ) as duplicate_callbacks:

            second = self.client.post(
                self.events_url,
                self.event_payload(event_id=event_id),
                format="multipart"
            )

        self.assertEqual(second.status_code, 200)

        self.assertFalse(second.data["created"])

        # 중복 이벤트는 Commit 콜백을 추가하지 않는다.
        self.assertEqual(len(duplicate_callbacks), 0)

        # 전체 FCM 호출 횟수는 여전히 1회
        mock_send_notification.assert_called_once_with(
            first.data["id"]
        )

        # ========================================
        # 3. 중복 DB 저장 방지 검증
        # ========================================

        self.assertEqual(
            first.data["id"],
            second.data["id"]
        )

        self.assertEqual(
            MonitoringEvent.objects.count(),
            1
        )

        # ========================================
        # 4. 중복 증거 이미지 저장 방지 검증
        # ========================================

        from pathlib import Path

        saved_images = [
            path
            for path in Path(self.temp_dir.name).rglob("*")
            if path.is_file()
        ]

        self.assertEqual(len(saved_images), 1)


    # ---------- Event list ----------

    def test_14_event_list_ordering(self):

        now = timezone.now()

        older = self.create_event(
            occurred_at=now - timedelta(minutes=5)
        )

        newer = self.create_event(
            occurred_at=now
        )

        self.authenticate(self.admin_token)

        response = self.client.get(self.events_url)

        self.assertEqual(response.status_code, 200)

        results = response.data["results"]

        self.assertEqual(results[0]["id"], newer.pk)
        self.assertEqual(results[1]["id"], older.pk)

    def test_15_filter_event_type(self):

        self.create_event()

        self.create_event(
            event_type="FALL_SUSPECTED"
        )

        self.authenticate(self.admin_token)

        response = self.client.get(
            self.events_url,
            {"event_type": "FALL_SUSPECTED"}
        )

        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.data["count"], 1)

        self.assertEqual(
            response.data["results"][0]["event_type"],
            "FALL_SUSPECTED"
        )

    def test_16_filter_event_status(self):

        self.create_event()

        self.create_event(
            status="CONFIRMED",
            acknowledged_at=timezone.now()
        )

        self.authenticate(self.admin_token)

        response = self.client.get(
            self.events_url,
            {"status": "UNCONFIRMED"}
        )

        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.data["count"], 1)

    def test_17_pagination(self):

        for _ in range(12):
            self.create_event()

        self.authenticate(self.admin_token)

        response = self.client.get(self.events_url)

        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.data["count"], 12)
        self.assertEqual(len(response.data["results"]), 10)
        self.assertIsNotNone(response.data["next"])

        response = self.client.get(
            self.events_url,
            {"page": 2}
        )

        self.assertEqual(response.status_code, 200)
        self.assertEqual(len(response.data["results"]), 2)

    # ---------- Event detail ----------

    def test_18_event_detail(self):

        event = self.create_event()

        self.authenticate(self.admin_token)

        response = self.client.get(
            self.detail_url(event)
        )

        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.data["id"], event.pk)

        self.assertTrue(
            response.data["image_url"].endswith(
                f"/api/events/{event.pk}/image/"
            )
        )

    def test_19_event_not_found(self):

        self.authenticate(self.admin_token)

        response = self.client.get(
            reverse(
                "monitoring:event-detail",
                kwargs={"pk": 999999}
            )
        )

        self.assertEqual(response.status_code, 404)

    # ---------- Acknowledgement ----------

    def test_20_acknowledge_event(self):

        event = self.create_event()

        self.authenticate(self.admin_token)

        response = self.client.patch(
            self.detail_url(event),
            {"status": "CONFIRMED"},
            format="json"
        )

        self.assertEqual(response.status_code, 200)

        event.refresh_from_db()

        self.assertEqual(event.status, "CONFIRMED")
        self.assertIsNotNone(event.acknowledged_at)

    def test_21_repeated_acknowledgement(self):

        event = self.create_event()

        self.authenticate(self.admin_token)

        first = self.client.patch(
            self.detail_url(event),
            {"status": "CONFIRMED"},
            format="json"
        )

        second = self.client.patch(
            self.detail_url(event),
            {"status": "CONFIRMED"},
            format="json"
        )

        self.assertEqual(first.status_code, 200)
        self.assertEqual(second.status_code, 200)

        self.assertEqual(
            first.data["acknowledged_at"],
            second.data["acknowledged_at"]
        )

    def test_22_invalid_acknowledgement_status(self):

        event = self.create_event()

        self.authenticate(self.admin_token)

        response = self.client.patch(
            self.detail_url(event),
            {"status": "INVALID"},
            format="json"
        )

        self.assertEqual(response.status_code, 400)

    # ---------- Dashboard ----------

    def test_23_dashboard_counts(self):

        self.create_event()

        self.create_event(
            event_type="FALL_SUSPECTED",
            status="CONFIRMED",
            acknowledged_at=timezone.now()
        )

        self.authenticate(self.admin_token)

        response = self.client.get(
            self.dashboard_url
        )

        self.assertEqual(response.status_code, 200)

        self.assertEqual(response.data["total_count"], 2)
        self.assertEqual(response.data["unconfirmed_count"], 1)
        self.assertEqual(response.data["confirmed_count"], 1)
        self.assertEqual(len(response.data["recent_events"]), 2)

    def test_24_dashboard_kst_boundary(self):

        kst = ZoneInfo("Asia/Seoul")

        start = datetime.combine(
            timezone.localdate(timezone=kst),
            time.min,
            tzinfo=kst
        )

        self.create_event(
            occurred_at=start - timedelta(seconds=1)
        )

        self.create_event(
            occurred_at=start
        )

        self.create_event(
            occurred_at=start + timedelta(days=1)
        )

        self.authenticate(self.admin_token)

        response = self.client.get(
            self.dashboard_url
        )

        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.data["total_count"], 1)

    # ---------- Image security ----------

    def test_25_admin_can_read_image(self):

        event = self.create_event()

        self.authenticate(self.admin_token)

        response = self.client.get(
            self.image_url(event)
        )

        self.assertEqual(response.status_code, 200)
        self.assertEqual(
            response["Content-Type"],
            "image/jpeg"
        )

        self.assertEqual(
            response["Cache-Control"],
            "private, no-store"
        )

        try:
            content = b"".join(response.streaming_content)
            self.assertGreater(len(content), 0)
        finally:
            response.close()

    def test_26_image_permission_denied(self):

        event = self.create_event()

        response = self.client.get(
            self.image_url(event)
        )

        self.assertEqual(response.status_code, 401)

        self.authenticate(self.edge_token)

        response = self.client.get(
            self.image_url(event)
        )

        self.assertEqual(response.status_code, 403)

    @override_settings(DEBUG=True)
    def test_27_private_image_not_public(self):

        event = self.create_event()

        response = self.client.get(
            f"/private_media/{event.image.name}"
        )

        self.assertEqual(response.status_code, 404)

        response = self.client.get(
            f"/media/{event.image.name}"
        )

        self.assertEqual(response.status_code, 404)

    # ---------- Device token ----------

    def test_28_register_device_token(self):

        self.authenticate(self.admin_token)

        response = self.client.post(
            self.device_url,
            {"token": "test-fcm-token-5604"},
            format="json"
        )

        self.assertEqual(response.status_code, 201)
        self.assertTrue(response.data["created"])

        device = DeviceToken.objects.get()

        self.assertEqual(device.user, self.admin_user)
        self.assertTrue(device.is_active)

        self.assertNotIn("token", response.data)

    def test_29_duplicate_device_token(self):

        self.authenticate(self.admin_token)

        payload = {
            "token": "test-fcm-token-5604"
        }

        first = self.client.post(
            self.device_url,
            payload,
            format="json"
        )

        second = self.client.post(
            self.device_url,
            payload,
            format="json"
        )

        self.assertEqual(first.status_code, 201)
        self.assertEqual(second.status_code, 200)

        self.assertFalse(second.data["created"])
        self.assertEqual(DeviceToken.objects.count(), 1)

    def test_30_invalid_device_token(self):

        self.authenticate(self.admin_token)

        response = self.client.post(
            self.device_url,
            {"token": ""},
            format="json"
        )

        self.assertEqual(response.status_code, 400)
        self.assertEqual(DeviceToken.objects.count(), 0)

    def test_31_deactivate_device_token(self):

        self.authenticate(self.admin_token)

        device = DeviceToken.objects.create(
            user=self.admin_user,
            token="fcm-test-deactivate",
            is_active=True
        )

        response = self.client.delete(
            self.device_url,
            {"token": device.token},
            format="json"
        )

        self.assertEqual(response.status_code, 200)

        device.refresh_from_db()

        self.assertFalse(device.is_active)

        self.assertFalse(response.data["is_active"])

    def test_32_cannot_deactivate_other_admin_device(self):

        other_admin = User.objects.create_user(
            username="other_admin",
            password="test-password",
            is_staff=True
        )

        device = DeviceToken.objects.create(
            user=other_admin,
            token="fcm-other-admin-device",
            is_active=True
        )

        self.authenticate(self.admin_token)

        response = self.client.delete(
            self.device_url,
            {"token": device.token},
            format="json"
        )

        self.assertEqual(response.status_code, 200)

        device.refresh_from_db()

        self.assertTrue(device.is_active)

    def test_33_reactivate_device_token(self):

        self.authenticate(self.admin_token)

        device = DeviceToken.objects.create(
            user=self.admin_user,
            token="fcm-test-reactivate",
            is_active=False
        )

        response = self.client.post(
            self.device_url,
            {"token": device.token},
            format="json"
        )

        self.assertEqual(response.status_code, 200)

        device.refresh_from_db()

        self.assertTrue(device.is_active)

        self.assertTrue(response.data["is_active"])

        self.assertFalse(response.data["created"])

        self.assertEqual(
            DeviceToken.objects.filter(
                token=device.token
            ).count(),
            1
        )