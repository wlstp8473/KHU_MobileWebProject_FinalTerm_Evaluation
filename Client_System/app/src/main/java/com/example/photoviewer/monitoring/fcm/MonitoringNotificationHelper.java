package com.example.photoviewer.monitoring.fcm;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.util.Log;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

import android.net.Uri;

import com.example.photoviewer.R;

/**
 * 위험 상황 알림 채널 생성 및 시스템 알림 표시.
 */
public final class MonitoringNotificationHelper {

    private static final String TAG = "MonitoringFCM";

    public static final String CHANNEL_ID =
            "monitoring_safety_alerts";

    private static final String CHANNEL_NAME =
            "위험 상황 알림";

    private static final String CHANNEL_DESCRIPTION =
            "제한구역 침입 및 쓰러짐 의심 상황을 안내합니다.";

    private MonitoringNotificationHelper() {
    }

    // ========================================
    // 1. 알림 채널 생성
    // ========================================

    public static void createNotificationChannel(
            Context context
    ) {

        if (Build.VERSION.SDK_INT
                >= Build.VERSION_CODES.O) {

            NotificationChannel channel =
                    new NotificationChannel(
                            CHANNEL_ID,
                            CHANNEL_NAME,
                            NotificationManager.IMPORTANCE_HIGH
                    );

            channel.setDescription(
                    CHANNEL_DESCRIPTION
            );

            channel.enableVibration(true);

            NotificationManager manager =
                    context.getSystemService(
                            NotificationManager.class
                    );

            if (manager != null) {

                manager.createNotificationChannel(
                        channel
                );
            }
        }
    }

    // ========================================
    // 2. 알림 권한 확인
    // ========================================

    public static boolean canShowNotifications(
            Context context
    ) {

        if (Build.VERSION.SDK_INT
                >= Build.VERSION_CODES.TIRAMISU

                && ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
        ) != PackageManager.PERMISSION_GRANTED) {

            return false;
        }

        return NotificationManagerCompat
                .from(context)
                .areNotificationsEnabled();
    }

    // ========================================
    // 3. 위험 상황 알림 표시
    // ========================================

    public static void showEventNotification(
            Context context,
            long eventId,
            String title,
            String body
    ) {

        createNotificationChannel(context);

        if (!canShowNotifications(context)) {

            Log.w(
                    TAG,
                    "Notification permission unavailable."
            );

            return;
        }


        Intent intent = new Intent(
                context,
                NotificationRouterActivity.class
        );

        intent.putExtra(
                NotificationRouterActivity.EXTRA_NOTIFICATION_EVENT_ID,
                eventId
        );

        // 이벤트마다 고유한 PendingIntent 식별 정보 설정
        intent.setData(
                Uri.parse(
                        "safetymonitor://event/" + eventId
                )
        );

        intent.setFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK
        );


        PendingIntent pendingIntent =
                PendingIntent.getActivity(
                        context,
                        Long.hashCode(eventId),
                        intent,
                        PendingIntent.FLAG_UPDATE_CURRENT
                                | PendingIntent.FLAG_IMMUTABLE
                );

        NotificationCompat.Builder builder =
                new NotificationCompat.Builder(
                        context,
                        CHANNEL_ID
                )
                        .setSmallIcon(
                                R.drawable.ic_safety_notification
                        )
                        .setContentTitle(title)
                        .setContentText(body)
                        .setStyle(
                                new NotificationCompat.BigTextStyle()
                                        .bigText(body)
                        )
                        .setPriority(
                                NotificationCompat.PRIORITY_HIGH
                        )
                        .setCategory(
                                NotificationCompat.CATEGORY_ALARM
                        )
                        .setVisibility(
                                NotificationCompat.VISIBILITY_PRIVATE
                        )
                        .setAutoCancel(true)
                        .setContentIntent(pendingIntent);

        try {

            NotificationManagerCompat.from(context)
                    .notify(
                            "monitoring_event_" + eventId,
                            1,
                            builder.build()
                    );

            Log.i(
                    TAG,
                    "Notification displayed. eventId="
                            + eventId
            );

        } catch (SecurityException exception) {

            Log.w(
                    TAG,
                    "Notification permission denied."
            );
        }
    }
}
