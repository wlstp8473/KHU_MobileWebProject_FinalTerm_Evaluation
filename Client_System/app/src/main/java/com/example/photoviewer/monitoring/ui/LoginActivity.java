package com.example.photoviewer.monitoring.ui;

import android.Manifest;
import android.content.pm.PackageManager;
import android.os.Build;
import android.content.Intent;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.content.ContextCompat;

import com.example.photoviewer.monitoring.api.MonitoringConfig;

import android.os.Bundle;
import android.content.Context;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.photoviewer.R;
import com.example.photoviewer.monitoring.api.MonitoringApiException;
import com.example.photoviewer.monitoring.auth.MonitoringAuthService;
import com.example.photoviewer.monitoring.fcm.NotificationRouterActivity;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import org.json.JSONException;

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Safety Monitor 관리자 로그인 화면.
 */
public class LoginActivity extends AppCompatActivity {

    // 인증 요청을 순차적으로 실행하기 위한 공용 Executor
    private static final ExecutorService AUTH_EXECUTOR =
            Executors.newSingleThreadExecutor();

    private final MonitoringAuthService authService =
            new MonitoringAuthService();

    private TextInputLayout usernameLayout;
    private TextInputLayout passwordLayout;

    private TextInputEditText usernameInput;
    private TextInputEditText passwordInput;

    private MaterialButton loginButton;

    private TextView errorText;

    private View loadingContainer;

    private boolean isLoading = false;

    private boolean destroyed = false;


    // 로컬 네트워크 권한 요청 진행 여부
    private boolean permissionRequestInProgress = false;

    // 로컬 네트워크 접근 권한 요청
    private final ActivityResultLauncher<String>
            localNetworkPermissionLauncher =
            registerForActivityResult(
                    new ActivityResultContracts.RequestPermission(),
                    granted -> {

                        permissionRequestInProgress = false;

                        if (destroyed || isFinishing()) {
                            return;
                        }

                        if (!isLoading) {
                            loginButton.setEnabled(true);
                        }

                        if (granted) {

                            // 권한 허용 후 현재 입력값으로 로그인
                            attemptLogin();

                        } else {

                            showError(
                                    R.string.monitoring_error_permission
                            );
                        }
                    }
            );


    /**
     * 로컬 Django 서버에 접근하기 위한 권한이
     * 필요한지 확인한다.
     */
    private boolean needsLocalNetworkPermission() {

        // 클라우드 서버 사용 시 로컬 네트워크 권한 불필요
        if (MonitoringConfig.USE_CLOUD) {
            return false;
        }

        // 기존 프로젝트의 SDK 37 기준 권한 처리 방식 유지
        if (Build.VERSION.SDK_INT < 37) {
            return false;
        }

        return ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.ACCESS_LOCAL_NETWORK
        ) != PackageManager.PERMISSION_GRANTED;
    }

    // ========================================
    // 1. Activity 초기화
    // ========================================

    @Override
    protected void onCreate(Bundle savedInstanceState) {

        super.onCreate(savedInstanceState);

        setContentView(
                R.layout.activity_monitoring_login
        );

        configureWindowInsets();

        initializeViews();

        initializeListeners();
    }

    /**
     * 시스템 상태 표시줄, 하단 내비게이션 및
     * 키보드 영역과 화면이 겹치지 않도록 처리한다.
     */
    private void configureWindowInsets() {

        View root = findViewById(
                R.id.monitoring_login_root
        );

        ViewCompat.setOnApplyWindowInsetsListener(
                root,
                (view, windowInsets) -> {

                    Insets insets =
                            windowInsets.getInsets(
                                    WindowInsetsCompat.Type.systemBars()
                                            | WindowInsetsCompat.Type.displayCutout()
                                            | WindowInsetsCompat.Type.ime()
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

        usernameLayout = findViewById(
                R.id.monitoring_username_layout
        );

        passwordLayout = findViewById(
                R.id.monitoring_password_layout
        );

        usernameInput = findViewById(
                R.id.monitoring_username_input
        );

        passwordInput = findViewById(
                R.id.monitoring_password_input
        );

        loginButton = findViewById(
                R.id.monitoring_login_button
        );

        errorText = findViewById(
                R.id.monitoring_login_error
        );

        loadingContainer = findViewById(
                R.id.monitoring_login_loading_container
        );
    }

    private void initializeListeners() {

        loginButton.setOnClickListener(
                view -> attemptLogin()
        );

        passwordInput.setOnEditorActionListener(
                (view, actionId, event) -> {

                    if (actionId == EditorInfo.IME_ACTION_DONE) {

                        attemptLogin();

                        return true;
                    }

                    return false;
                }
        );
    }

    // ========================================
    // 3. 로그인 요청
    // ========================================

    private void attemptLogin() {

        // 중복 로그인 요청 방지
        if (isLoading
                || destroyed
                || permissionRequestInProgress) {
            return;
        }

        clearErrors();

        String username =
                usernameInput.getText() == null
                        ? ""
                        : usernameInput.getText()
                        .toString()
                        .trim();

        String password =
                passwordInput.getText() == null
                        ? ""
                        : passwordInput.getText()
                        .toString();


        if (!validateInput(username, password)) {
            return;
        }

// 로컬 네트워크 접근 권한 확인
        if (needsLocalNetworkPermission()) {

            hideKeyboard();

            permissionRequestInProgress = true;

            loginButton.setEnabled(false);

            localNetworkPermissionLauncher.launch(
                    Manifest.permission.ACCESS_LOCAL_NETWORK
            );

            return;
        }

        hideKeyboard();

        setLoading(true);

        // 네트워크 통신은 백그라운드 스레드에서 수행
        AUTH_EXECUTOR.execute(() -> {

            int errorMessage = 0;

            try {

                authService.login(
                        username,
                        password
                );

            } catch (MonitoringApiException exception) {

                errorMessage =
                        resolveHttpError(exception);

            } catch (SocketTimeoutException exception) {

                errorMessage =
                        R.string.monitoring_error_timeout;

            } catch (IOException exception) {

                errorMessage =
                        R.string.monitoring_error_network;

            } catch (JSONException exception) {

                errorMessage =
                        R.string.monitoring_error_response;

            } catch (IllegalArgumentException exception) {

                errorMessage =
                        R.string.monitoring_error_unknown;
            }

            final int resultError = errorMessage;

            // UI 변경은 Main Thread에서 수행
            runOnUiThread(() -> {

                if (destroyed || isFinishing()) {
                    return;
                }

                setLoading(false);

                if (resultError == 0) {

                    handleLoginSuccess();

                } else {

                    showError(resultError);
                }
            });
        });
    }

    // ========================================
    // 4. 입력값 검증
    // ========================================

    private boolean validateInput(
            String username,
            String password
    ) {

        boolean valid = true;

        if (username.isEmpty()) {

            usernameLayout.setError(
                    getString(
                            R.string.monitoring_error_username_required
                    )
            );

            usernameInput.requestFocus();

            valid = false;
        }

        if (password.isEmpty()) {

            passwordLayout.setError(
                    getString(
                            R.string.monitoring_error_password_required
                    )
            );

            if (valid) {
                passwordInput.requestFocus();
            }

            valid = false;
        }

        return valid;
    }

    // ========================================
    // 5. 로그인 성공 처리
    // ========================================


    private void handleLoginSuccess() {

        // 비밀번호 입력값 제거
        if (passwordInput.getText() != null) {

            passwordInput.getText().clear();
        }

        clearErrors();

        Toast.makeText(
                this,
                R.string.monitoring_login_success,
                Toast.LENGTH_SHORT
        ).show();

        // 관리자 대시보드로 이동
        Intent intent = new Intent(
                this,
                DashboardActivity.class
        );

        // 알림을 통해 로그인 화면으로 진입한 경우
        // 로그인 성공 후 해당 이벤트 ID를 전달한다.
        long notificationEventId = getIntent().getLongExtra(
                NotificationRouterActivity.EXTRA_NOTIFICATION_EVENT_ID,
                -1L
        );

        if (notificationEventId > 0) {

            intent.putExtra(
                    NotificationRouterActivity.EXTRA_NOTIFICATION_EVENT_ID,
                    notificationEventId
            );
        }


        // 기존 로그인 화면 및 Activity Stack 초기화
        intent.addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_CLEAR_TASK
        );

        startActivity(intent);

        finish();
    }

    // ========================================
    // 6. HTTP 오류 메시지 처리
    // ========================================

    private int resolveHttpError(
            MonitoringApiException exception
    ) {

        switch (exception.getStatusCode()) {

            case 400:
                return R.string
                        .monitoring_error_invalid_credentials;

            case 401:
                return R.string
                        .monitoring_error_unauthorized;

            case 403:
                return R.string
                        .monitoring_error_forbidden;

            default:

                if (exception.isServerError()) {

                    return R.string
                            .monitoring_error_server;
                }

                return R.string
                        .monitoring_error_unknown;
        }
    }

    // ========================================
    // 7. UI 상태 관리
    // ========================================

    private void setLoading(boolean loading) {

        isLoading = loading;

        loginButton.setEnabled(!loading);

        usernameLayout.setEnabled(!loading);

        passwordLayout.setEnabled(!loading);

        usernameInput.setEnabled(!loading);

        passwordInput.setEnabled(!loading);

        loadingContainer.setVisibility(
                loading
                        ? View.VISIBLE
                        : View.GONE
        );
    }

    private void showError(int messageResId) {

        errorText.setText(messageResId);

        errorText.setVisibility(View.VISIBLE);
    }

    private void clearErrors() {

        usernameLayout.setError(null);

        passwordLayout.setError(null);

        errorText.setText("");

        errorText.setVisibility(View.GONE);
    }

    private void hideKeyboard() {

        View focusedView = getCurrentFocus();

        if (focusedView == null) {
            return;
        }

        InputMethodManager inputMethodManager =
                (InputMethodManager) getSystemService(
                        Context.INPUT_METHOD_SERVICE
                );

        if (inputMethodManager != null) {

            inputMethodManager.hideSoftInputFromWindow(
                    focusedView.getWindowToken(),
                    0
            );
        }

        focusedView.clearFocus();
    }

    // ========================================
    // 8. Activity 생명주기 처리
    // ========================================

    @Override
    protected void onDestroy() {

        destroyed = true;

        // 로그인 진행 중 화면이 종료된 경우
        // 기존 인증 요청 완료 후 인증 상태를 초기화한다.
        if (isLoading) {

            AUTH_EXECUTOR.execute(
                    authService::logout
            );
        }

        super.onDestroy();
    }
}
