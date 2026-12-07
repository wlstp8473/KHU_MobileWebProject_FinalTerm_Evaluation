package com.example.photoviewer.monitoring.fcm;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

import com.example.photoviewer.monitoring.auth.TokenManager;
import com.example.photoviewer.monitoring.ui.DashboardActivity;
import com.example.photoviewer.monitoring.ui.LoginActivity;

/**
 * 알림 클릭 시 관리자 인증 상태에 따라
 * 적절한 화면으로 이동한다.
 */
public final class NotificationRouterActivity
        extends Activity {

    public static final String EXTRA_NOTIFICATION_EVENT_ID =
            "monitoring_notification_event_id";

    @Override
    protected void onCreate(Bundle savedInstanceState) {

        super.onCreate(savedInstanceState);

        long eventId = getIntent().getLongExtra(
                EXTRA_NOTIFICATION_EVENT_ID,
                -1L
        );

        boolean loggedIn =
                TokenManager.getInstance().hasToken();

        Intent intent = new Intent(
                this,
                loggedIn
                        ? DashboardActivity.class
                        : LoginActivity.class
        );

        if (eventId > 0) {

            intent.putExtra(
                    EXTRA_NOTIFICATION_EVENT_ID,
                    eventId
            );
        }

        intent.addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_CLEAR_TASK
        );

        startActivity(intent);

        finish();
    }
}
