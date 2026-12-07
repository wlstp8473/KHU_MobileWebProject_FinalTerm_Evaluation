package com.example.photoviewer.monitoring.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageButton;
import android.widget.TextView;
import android.widget.Toast;

import android.Manifest;
import android.content.pm.PackageManager;
import android.os.Build;

import androidx.core.content.ContextCompat;

import com.example.photoviewer.monitoring.fcm.MonitoringNotificationHelper;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;

import com.example.photoviewer.R;
import com.example.photoviewer.monitoring.adapter.MonitoringEventAdapter;
import com.example.photoviewer.monitoring.api.MonitoringApiClient;
import com.example.photoviewer.monitoring.api.MonitoringApiException;
import com.example.photoviewer.monitoring.auth.TokenManager;
import com.example.photoviewer.monitoring.model.DashboardResponse;
import com.example.photoviewer.monitoring.model.MonitoringEvent;
import com.example.photoviewer.monitoring.fcm.MonitoringFcmManager;
import com.example.photoviewer.monitoring.fcm.NotificationRouterActivity;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import org.json.JSONException;

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Safety Monitor 관리자 대시보드.
 *
 * 오늘의 이벤트 집계 및 최근 발생 이벤트를 조회한다.
 */
public class DashboardActivity extends AppCompatActivity {

    private final MonitoringApiClient apiClient =
            new MonitoringApiClient();

    private final TokenManager tokenManager =
            TokenManager.getInstance();

    private final MonitoringFcmManager fcmManager =
            MonitoringFcmManager.getInstance();
    private final ExecutorService executor =
            Executors.newSingleThreadExecutor();

    // 이벤트 집계 및 기준 날짜
    private TextView dateText;
    private TextView totalCountText;
    private TextView unconfirmedCountText;
    private TextView confirmedCountText;

    // 사용자 동작 버튼
    private ImageButton refreshButton;
    private ImageButton logoutButton;
    private MaterialButton retryButton;
    private MaterialButton viewAllButton;

    // 화면 상태 관리
    private View loadingContainer;
    private View errorContainer;
    private TextView errorText;
    private TextView emptyText;

    // 최근 이벤트 목록
    private RecyclerView recentEventsRecycler;
    private MonitoringEventAdapter eventAdapter;

    private boolean isLoading = false;
    private boolean destroyed = false;

    private static final int REQUEST_NOTIFICATION_PERMISSION = 5604;

    /**
     * 상세 화면 또는 전체 이벤트 목록에서
     * 이벤트 상태 변경 결과를 전달받는다.
     */
    private final ActivityResultLauncher<Intent>
            eventScreenLauncher =
            registerForActivityResult(
                    new ActivityResultContracts.StartActivityForResult(),
                    result -> {

                        if (result.getResultCode() == RESULT_OK
                                && canUpdateUi()) {

                            loadDashboard();
                        }
                    }
            );

    // ========================================
    // 1. Activity 초기화
    // ========================================

    @Override
    protected void onCreate(Bundle savedInstanceState) {

        super.onCreate(savedInstanceState);

        // 인증 Token이 없는 경우 접근 차단
        if (!tokenManager.hasToken()) {

            navigateToLogin();

            return;
        }

        setContentView(
                R.layout.activity_monitoring_dashboard
        );

        configureWindowInsets();

        initializeViews();

        initializeRecyclerView();

        initializeListeners();

        loadDashboard();

        // 신규 추가: 알림 채널 생성 및 권한 요청
        if (savedInstanceState == null) {

            initializeNotifications();
        }

        // 관리자 인증 이후 FCM 기기 등록
        fcmManager.registerCurrentDevice();

        // 알림 대상 이벤트 상세 화면 실행
        if (savedInstanceState == null) {

            openNotificationEventIfNeeded();
        }
    }

    /**
     * 시스템 상태 표시줄과 내비게이션 영역 처리.
     */
    private void configureWindowInsets() {

        View root = findViewById(
                R.id.monitoring_dashboard_root
        );

        ViewCompat.setOnApplyWindowInsetsListener(
                root,
                (view, windowInsets) -> {

                    Insets insets =
                            windowInsets.getInsets(
                                    WindowInsetsCompat.Type.systemBars()
                                            | WindowInsetsCompat.Type.displayCutout()
                            );

                    view.setPadding(
                            insets.left,
                            insets.top,
                            insets.right,
                            insets.bottom
                    );

                    return windowInsets;
                }
        );

        ViewCompat.requestApplyInsets(root);
    }

    // ========================================
    // 2. XML View 연결
    // ========================================

    private void initializeViews() {

        dateText = findViewById(
                R.id.monitoring_dashboard_date
        );

        totalCountText = findViewById(
                R.id.monitoring_dashboard_total_count
        );

        unconfirmedCountText = findViewById(
                R.id.monitoring_dashboard_unconfirmed_count
        );

        confirmedCountText = findViewById(
                R.id.monitoring_dashboard_confirmed_count
        );

        refreshButton = findViewById(
                R.id.monitoring_dashboard_refresh
        );

        logoutButton = findViewById(
                R.id.monitoring_dashboard_logout
        );

        retryButton = findViewById(
                R.id.monitoring_dashboard_retry
        );

        viewAllButton = findViewById(
                R.id.monitoring_dashboard_view_all
        );

        loadingContainer = findViewById(
                R.id.monitoring_dashboard_loading_container
        );

        errorContainer = findViewById(
                R.id.monitoring_dashboard_error_container
        );

        errorText = findViewById(
                R.id.monitoring_dashboard_error
        );

        emptyText = findViewById(
                R.id.monitoring_dashboard_empty
        );

        recentEventsRecycler = findViewById(
                R.id.monitoring_dashboard_recent_events
        );
    }


    /**
     * 위험 상황 알림 채널 생성 및 권한 요청.
     */
    private void initializeNotifications() {

        MonitoringNotificationHelper
                .createNotificationChannel(this);

        if (Build.VERSION.SDK_INT
                >= Build.VERSION_CODES.TIRAMISU) {

            if (ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED) {

                requestPermissions(
                        new String[]{
                                Manifest.permission.POST_NOTIFICATIONS
                        },
                        REQUEST_NOTIFICATION_PERMISSION
                );
            }
        }
    }


    /**
     * 알림을 통해 전달받은 이벤트 상세 화면을 실행한다.
     */
    private void openNotificationEventIfNeeded() {

        long eventId = getIntent().getLongExtra(
                NotificationRouterActivity.EXTRA_NOTIFICATION_EVENT_ID,
                -1L
        );

        if (eventId <= 0) {
            return;
        }

        // 화면 재생성 시 동일한 이벤트가
        // 반복 실행되지 않도록 전달값 제거.
        getIntent().removeExtra(
                NotificationRouterActivity.EXTRA_NOTIFICATION_EVENT_ID
        );

        if (!tokenManager.hasToken()) {

            navigateToLogin();

            return;
        }

        Intent intent = new Intent(
                this,
                EventDetailActivity.class
        );

        intent.putExtra(
                EventDetailActivity.EXTRA_EVENT_ID,
                eventId
        );

        eventScreenLauncher.launch(intent);
    }


    /**
     * 전체 이벤트 목록 화면으로 이동한다.
     */

    private void openEventList() {

        if (isLoading || !canUpdateUi()) {
            return;
        }

        if (!tokenManager.hasToken()) {

            navigateToLogin();

            return;
        }

        Intent intent = new Intent(
                this,
                EventListActivity.class
        );

        eventScreenLauncher.launch(intent);
    }



    /**
     * 선택한 이벤트의 상세 화면으로 이동하고
     * 상태 변경 결과를 전달받는다.
     */
    private void openEventDetail(MonitoringEvent event) {

        if (isLoading || !canUpdateUi()) {
            return;
        }

        if (!tokenManager.hasToken()) {

            navigateToLogin();

            return;
        }

        if (event == null || event.id <= 0) {

            Toast.makeText(
                    this,
                    R.string.monitoring_event_detail_invalid_id,
                    Toast.LENGTH_SHORT
            ).show();

            return;
        }

        Intent intent = new Intent(
                this,
                EventDetailActivity.class
        );

        intent.putExtra(
                EventDetailActivity.EXTRA_EVENT_ID,
                event.id
        );

        eventScreenLauncher.launch(intent);
    }

    /**
     * 백그라운드 스레드의 오류를 UI에 전달한다.
     */
    private void postError(
            int messageResId,
            String requestToken
    ) {

        runOnUiThread(() -> {

            if (!canUpdateUi()) {
                return;
            }

            if (!requestToken.equals(tokenManager.getToken())) {

                navigateToLogin();

                return;
            }

            setLoading(false);

            showError(messageResId);
        });
    }

    // ========================================
    // 3. RecyclerView 설정
    // ========================================


    private void initializeRecyclerView() {

        recentEventsRecycler.setLayoutManager(
                new LinearLayoutManager(this)
        );

        recentEventsRecycler.setNestedScrollingEnabled(
                false
        );

        // 이벤트 카드 클릭 시 상세 화면 이동
        eventAdapter = new MonitoringEventAdapter(
                this::openEventDetail
        );

        recentEventsRecycler.setAdapter(
                eventAdapter
        );
    }

    // ========================================
    // 4. 버튼 이벤트 설정
    // ========================================


    private void initializeListeners() {

        refreshButton.setOnClickListener(
                view -> loadDashboard()
        );

        retryButton.setOnClickListener(
                view -> loadDashboard()
        );

        logoutButton.setOnClickListener(
                view -> showLogoutDialog()
        );

        // 전체 이벤트 목록 조회
        viewAllButton.setEnabled(true);

        viewAllButton.setOnClickListener(
                view -> openEventList()
        );
    }


    // ========================================
    // 5. 대시보드 조회
    // ========================================

    private void loadDashboard() {

        if (isLoading || destroyed || isFinishing()) {
            return;
        }

        String token = tokenManager.getToken();

        // 앱 프로세스 종료 등으로 인증 정보가 제거된 경우
        if (token == null) {

            navigateToLogin();

            return;
        }

        clearError();

        setLoading(true);

        executor.execute(() -> {

            try {

                DashboardResponse dashboard =
                        apiClient.getDashboard(token);

                runOnUiThread(() -> {

                    if (!canUpdateUi()) {
                        return;
                    }

                    // 요청 중 로그아웃 또는 인증 상태 변경 방지
                    if (!token.equals(tokenManager.getToken())) {

                        navigateToLogin();

                        return;
                    }

                    setLoading(false);

                    renderDashboard(dashboard);
                });

            } catch (MonitoringApiException exception) {

                handleHttpError(exception, token);

            } catch (SocketTimeoutException exception) {

                postError(
                        R.string.monitoring_error_timeout,
                        token
                );

            } catch (IOException exception) {

                postError(
                        R.string.monitoring_error_network,
                        token
                );

            } catch (JSONException exception) {

                postError(
                        R.string.monitoring_error_response,
                        token
                );

            } catch (IllegalArgumentException exception) {

                postError(
                        R.string.monitoring_error_unknown,
                        token
                );
            }
        });
    }

    // ========================================
    // 6. 서버 응답 데이터 화면 표시
    // ========================================

    private void renderDashboard(
            DashboardResponse dashboard
    ) {

        // 기준 날짜 표시
        dateText.setText(
                getString(
                        R.string.monitoring_dashboard_date,
                        dashboard.date
                )
        );

        // 전체 이벤트
        totalCountText.setText(
                String.valueOf(dashboard.totalCount)
        );

        // 미확인 이벤트
        unconfirmedCountText.setText(
                String.valueOf(dashboard.unconfirmedCount)
        );

        // 확인 완료 이벤트
        confirmedCountText.setText(
                String.valueOf(dashboard.confirmedCount)
        );

        // 최근 이벤트 목록 갱신
        eventAdapter.submitEvents(
                dashboard.recentEvents
        );

        boolean empty = dashboard.recentEvents.isEmpty();

        recentEventsRecycler.setVisibility(
                empty ? View.GONE : View.VISIBLE
        );

        emptyText.setVisibility(
                empty ? View.VISIBLE : View.GONE
        );

        clearError();
    }

    // ========================================
    // 7. HTTP 오류 처리
    // ========================================

    private void handleHttpError(
            MonitoringApiException exception,
            String requestToken
    ) {

        // 인증 Token 무효 또는 관리자 권한 상실
        if (exception.isUnauthorized()
                || exception.isForbidden()) {

            runOnUiThread(() -> {

                if (!canUpdateUi()) {
                    return;
                }

                // 이전 요청이 새로운 인증 상태에 영향을 주지 않도록 확인
                if (!requestToken.equals(tokenManager.getToken())) {
                    return;
                }

                tokenManager.clearToken();

                Toast.makeText(
                        this,
                        exception.isForbidden()
                                ? R.string.monitoring_error_forbidden
                                : R.string.monitoring_session_expired,
                        Toast.LENGTH_LONG
                ).show();

                navigateToLogin();
            });

            return;
        }

        if (exception.isServerError()) {

            postError(
                    R.string.monitoring_error_server,
                    requestToken
            );

        } else {

            postError(
                    R.string.monitoring_error_unknown,
                    requestToken
            );
        }
    }

    // ========================================
    // 8. UI 상태 관리
    // ========================================

    private void setLoading(boolean loading) {

        isLoading = loading;

        refreshButton.setEnabled(!loading);

        retryButton.setEnabled(!loading);

        loadingContainer.setVisibility(
                loading ? View.VISIBLE : View.GONE
        );

        viewAllButton.setEnabled(!loading);
    }

    private void showError(int messageResId) {

        errorText.setText(messageResId);

        errorContainer.setVisibility(
                View.VISIBLE
        );
    }

    private void clearError() {

        errorText.setText("");

        errorContainer.setVisibility(
                View.GONE
        );
    }

    private boolean canUpdateUi() {

        return !destroyed
                && !isFinishing()
                && !isDestroyed();
    }

    // ========================================
    // 9. 로그아웃 처리
    // ========================================

    private void showLogoutDialog() {

        new MaterialAlertDialogBuilder(this)

                .setTitle(
                        R.string.monitoring_logout_title
                )

                .setMessage(
                        R.string.monitoring_logout_message
                )

                .setNegativeButton(
                        R.string.monitoring_cancel,
                        (dialog, which) -> dialog.dismiss()
                )

                .setPositiveButton(
                        R.string.monitoring_logout,
                        (dialog, which) -> logout()
                )

                .show();
    }


    private void logout() {

        // FCM Token 비활성화 요청 및
        // 로컬 관리자 인증 상태 제거
        fcmManager.logoutAndDeactivate();

        Toast.makeText(
                this,
                R.string.monitoring_logout_success,
                Toast.LENGTH_SHORT
        ).show();

        navigateToLogin();
    }

    // ========================================
    // 10. 로그인 화면 이동
    // ========================================

    private void navigateToLogin() {

        Intent intent = new Intent(
                this,
                LoginActivity.class
        );

        // 로그아웃 후 뒤로가기로 대시보드 접근 방지
        intent.addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_CLEAR_TASK
        );

        startActivity(intent);

        finish();
    }

    // ========================================
    // 11. Activity 생명주기 처리
    // ========================================

    @Override
    protected void onDestroy() {

        destroyed = true;

        executor.shutdownNow();

        super.onDestroy();
    }
}
