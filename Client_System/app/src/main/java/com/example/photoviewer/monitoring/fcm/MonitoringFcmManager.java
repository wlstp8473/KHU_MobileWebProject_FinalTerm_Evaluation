package com.example.photoviewer.monitoring.fcm;

import android.util.Log;

import com.example.photoviewer.monitoring.api.MonitoringApiClient;
import com.example.photoviewer.monitoring.auth.TokenManager;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.messaging.FirebaseMessaging;

import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * 관리자 인증 상태에 따른 FCM 기기 Token 관리.
 *
 * Firebase Token 발급 및 Django API 요청은
 * 백그라운드 스레드에서 수행한다.
 */
public final class MonitoringFcmManager {

    private static final String TAG = "MonitoringFCM";

    private static final MonitoringFcmManager INSTANCE =
            new MonitoringFcmManager();

    private final MonitoringApiClient apiClient =
            new MonitoringApiClient();

    private final TokenManager tokenManager =
            TokenManager.getInstance();

    private final ExecutorService executor =
            Executors.newSingleThreadExecutor();

    // 서버 등록을 시도한 FCM Token 목록.
    // executor 내부에서만 접근한다.
    private final Set<String> registeredTokens =
            new HashSet<>();

    // 로그인·로그아웃 작업의 충돌을 줄이기 위한 세션 번호.
    private long generation = 0;

    private MonitoringFcmManager() {
    }

    public static MonitoringFcmManager getInstance() {
        return INSTANCE;
    }

    // ========================================
    // 1. 현재 기기 FCM Token 등록
    // ========================================

    public synchronized void registerCurrentDevice() {

        String authToken = tokenManager.getToken();

        if (authToken == null) {
            return;
        }

        long requestGeneration = ++generation;

        executor.execute(() -> {

            try {

                if (!isCurrentSession(
                        authToken,
                        requestGeneration
                )) {
                    return;
                }

                String fcmToken = Tasks.await(
                        FirebaseMessaging.getInstance().getToken(),
                        15,
                        TimeUnit.SECONDS
                );

                if (!isCurrentSession(
                        authToken,
                        requestGeneration
                )) {
                    return;
                }

                // 응답 유실 가능성까지 고려하여
                // 서버 요청 전에 정리 대상에 포함한다.
                registeredTokens.add(fcmToken);

                apiClient.registerDeviceToken(
                        authToken,
                        fcmToken
                );

                Log.i(
                        TAG,
                        "FCM device registration succeeded."
                );

                // Token이 갱신된 경우 이전 Token 정리.
                Set<String> oldTokens =
                        new HashSet<>(registeredTokens);

                oldTokens.remove(fcmToken);

                for (String oldToken : oldTokens) {

                    if (!isCurrentSession(
                            authToken,
                            requestGeneration
                    )) {
                        return;
                    }

                    deactivateSafely(
                            authToken,
                            oldToken
                    );
                }

            } catch (Exception exception) {

                // FCM 실패가 기존 관리자 기능에
                // 영향을 주지 않도록 처리한다.
                Log.w(
                        TAG,
                        "FCM device registration failed: "
                                + exception.getClass().getSimpleName()
                );
            }
        });
    }

    // ========================================
    // 2. 관리자 로그아웃
    // ========================================

    public synchronized void logoutAndDeactivate() {

        String authToken = tokenManager.getToken();

        // 기존 등록 작업 무효화.
        generation++;

        // 네트워크 실패와 관계없이
        // 로컬 로그아웃은 즉시 수행한다.
        tokenManager.clearToken();

        if (authToken == null) {
            return;
        }

        executor.execute(() -> {

            Set<String> targets =
                    new HashSet<>(registeredTokens);

            try {

                String currentToken = Tasks.await(
                        FirebaseMessaging.getInstance().getToken(),
                        15,
                        TimeUnit.SECONDS
                );

                if (currentToken != null
                        && !currentToken.trim().isEmpty()) {

                    targets.add(currentToken);
                }

            } catch (Exception exception) {

                Log.w(
                        TAG,
                        "Current FCM token unavailable."
                );
            }

            // 등록 요청 이후 순차적으로 실행되므로
            // 로그아웃 직전 등록 작업과의 충돌을 줄인다.
            for (String fcmToken : targets) {

                deactivateSafely(
                        authToken,
                        fcmToken
                );
            }
        });
    }

    // ========================================
    // 3. 공통 처리
    // ========================================

    private void deactivateSafely(
            String authToken,
            String fcmToken
    ) {

        try {

            apiClient.deactivateDeviceToken(
                    authToken,
                    fcmToken
            );

            registeredTokens.remove(fcmToken);

            Log.i(
                    TAG,
                    "FCM device deactivation succeeded."
            );

        } catch (Exception exception) {

            Log.w(
                    TAG,
                    "FCM device deactivation failed: "
                            + exception.getClass().getSimpleName()
            );
        }
    }

    private synchronized boolean isCurrentSession(
            String authToken,
            long requestGeneration
    ) {

        return generation == requestGeneration
                && authToken.equals(
                tokenManager.getToken()
        );
    }
}
