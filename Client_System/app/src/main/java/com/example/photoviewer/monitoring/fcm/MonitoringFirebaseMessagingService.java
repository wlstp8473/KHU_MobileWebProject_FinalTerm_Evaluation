package com.example.photoviewer.monitoring.fcm;

import android.util.Log;

import androidx.annotation.NonNull;

import com.example.photoviewer.monitoring.auth.TokenManager;
import com.example.photoviewer.monitoring.model.MonitoringEvent;

import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;

import java.util.Map;

/**
 * Firebase 위험 상황 메시지 수신 및 처리.
 */
public final class MonitoringFirebaseMessagingService
        extends FirebaseMessagingService {

    private static final String TAG = "MonitoringFCM";

    // ========================================
    // 1. FCM Token 갱신
    // ========================================

    @Override
    public void onNewToken(@NonNull String token) {

        super.onNewToken(token);

        Log.i(
                TAG,
                "FCM device token refreshed."
        );

        // 현재 관리자 인증 상태인 경우에만
        // 갱신된 기기 Token을 서버에 등록한다.
        if (TokenManager.getInstance().hasToken()) {

            MonitoringFcmManager.getInstance()
                    .registerCurrentDevice();
        }
    }

    // ========================================
    // 2. FCM 메시지 수신
    // ========================================

    @Override
    public void onMessageReceived(
            @NonNull RemoteMessage remoteMessage
    ) {

        super.onMessageReceived(remoteMessage);

        Map<String, String> data =
                remoteMessage.getData();

        if (!"MONITORING_EVENT".equals(
                data.get("type")
        )) {

            Log.w(
                    TAG,
                    "Unsupported FCM message."
            );

            return;
        }

        // 관리자 인증 상태 확인
        if (!TokenManager.getInstance().hasToken()) {

            Log.i(
                    TAG,
                    "Notification ignored: no active session."
            );

            return;
        }

        long eventId;

        try {

            eventId = Long.parseLong(
                    data.get("event_id")
            );

        } catch (NumberFormatException exception) {

            Log.w(
                    TAG,
                    "Invalid notification event ID."
            );

            return;
        }

        if (eventId <= 0) {

            Log.w(
                    TAG,
                    "Invalid notification event ID."
            );

            return;
        }

        String eventType =
                data.get("event_type");

        String title;

        if (MonitoringEvent.TYPE_RESTRICTED_ENTRY
                .equals(eventType)) {

            title = "제한구역 침입 감지";

        } else if (MonitoringEvent.TYPE_FALL_SUSPECTED
                .equals(eventType)) {

            title = "쓰러짐 의심 감지";

        } else {

            Log.w(
                    TAG,
                    "Unknown monitoring event type."
            );

            return;
        }

        String body =
                "위험 상황이 감지되었습니다. 확인해주세요.";

        Log.i(
                TAG,
                "FCM message received. eventId="
                        + eventId
                        + ", eventType="
                        + eventType
        );

        MonitoringNotificationHelper
                .showEventNotification(
                        this,
                        eventId,
                        title,
                        body
                );
    }
}
