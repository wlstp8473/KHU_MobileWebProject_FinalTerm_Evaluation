import logging

from datetime import timedelta
from threading import Lock

import firebase_admin

from firebase_admin import messaging

from django.conf import settings
from django.utils import timezone

from .models import DeviceToken, MonitoringEvent


logger = logging.getLogger(__name__)

_firebase_lock = Lock()


# ========================================
# 1. Firebase Admin SDK 초기화
# ========================================

def get_firebase_app():

    with _firebase_lock:

        try:

            return firebase_admin.get_app()

        except ValueError:

            return firebase_admin.initialize_app(
                options={
                    "httpTimeout": 10
                }
            )


# ========================================
# 2. 이벤트 알림 데이터 생성
# ========================================

def build_event_message(event):

    titles = {
        MonitoringEvent.EventType.RESTRICTED_ENTRY:
            "제한구역 침입 감지",

        MonitoringEvent.EventType.FALL_SUSPECTED:
            "쓰러짐 의심 감지"
    }

    title = titles.get(
        event.event_type,
        "위험 상황 감지"
    )

    return {
        "type": "MONITORING_EVENT",
        "event_id": str(event.pk),
        "event_type": str(event.event_type),
        "title": title,
        "body": "위험 상황이 감지되었습니다. 확인해주세요."
    }


# ========================================
# 3. 관리자 기기 FCM 알림 전송
# ========================================

def send_event_notification(event_pk):

    result = {
        "target_count": 0,
        "success_count": 0,
        "failure_count": 0,
        "deactivated_count": 0
    }

    if not settings.FCM_ENABLED:

        logger.info(
            "[FCM] Disabled. event=%s",
            event_pk
        )

        return result

    try:

        event = MonitoringEvent.objects.get(
            pk=event_pk
        )

        devices = list(
            DeviceToken.objects.filter(
                is_active=True,
                user__is_active=True,
                user__is_staff=True
            )
        )

        result["target_count"] = len(devices)

        if not devices:

            logger.info(
                "[FCM] No active devices. event=%s",
                event_pk
            )

            return result

        app = get_firebase_app()

        data = build_event_message(event)

        for device in devices:

            try:

                message = messaging.Message(
                    token=device.token,
                    data=data,
                    android=messaging.AndroidConfig(
                        priority="high",
                        ttl=timedelta(minutes=5)
                    )
                )

                messaging.send(
                    message,
                    app=app
                )

                result["success_count"] += 1

            except messaging.UnregisteredError:

                result["failure_count"] += 1

                updated = DeviceToken.objects.filter(
                    pk=device.pk,
                    token=device.token,
                    updated_at=device.updated_at,
                    is_active=True
                ).update(
                    is_active=False,
                    updated_at=timezone.now()
                )

                result["deactivated_count"] += updated

                logger.warning(
                    "[FCM] Unregistered device. device_id=%s",
                    device.pk
                )

            except Exception as exc:

                result["failure_count"] += 1

                logger.warning(
                    "[FCM] Send failed. event=%s device=%s error=%s",
                    event_pk,
                    device.pk,
                    type(exc).__name__
                )

    except Exception as exc:

        logger.error(
            "[FCM] Dispatch failed. event=%s error=%s",
            event_pk,
            type(exc).__name__
        )

        result["failure_count"] = (
            result["target_count"]
            - result["success_count"]
        )

    logger.info(
        "[FCM] event=%s targets=%s success=%s "
        "failure=%s deactivated=%s",
        event_pk,
        result["target_count"],
        result["success_count"],
        result["failure_count"],
        result["deactivated_count"]
    )

    return result
