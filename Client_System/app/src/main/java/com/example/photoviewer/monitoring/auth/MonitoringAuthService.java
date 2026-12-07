
package com.example.photoviewer.monitoring.auth;

import com.example.photoviewer.monitoring.api.MonitoringApiClient;
import com.example.photoviewer.monitoring.model.DashboardResponse;

import org.json.JSONException;

import java.io.IOException;

/**
 * Monitoring 관리자 로그인 및 인증 상태를 관리한다.
 *
 * Token 발급 이후 관리자 권한을 검증하고,
 * 검증에 성공한 경우에만 Token을 저장한다.
 *
 * login()은 백그라운드 스레드에서 실행해야 한다.
 */
public final class MonitoringAuthService {

    private final MonitoringApiClient apiClient;

    private final TokenManager tokenManager;

    /**
     * 실제 Android 애플리케이션에서 사용하는 생성자.
     */
    public MonitoringAuthService() {

        this(
                new MonitoringApiClient(),
                TokenManager.getInstance()
        );
    }

    /**
     * 테스트 환경에서 API Client를 전달하기 위한 생성자.
     */
    public MonitoringAuthService(
            MonitoringApiClient apiClient,
            TokenManager tokenManager
    ) {

        this.apiClient = apiClient;
        this.tokenManager = tokenManager;
    }

    /**
     * 관리자 로그인 및 권한 검증을 수행한다.
     *
     * 1. 기존 인증 상태 초기화
     * 2. Django 인증 Token 발급
     * 3. 관리자 대시보드 접근 권한 검증
     * 4. 검증 완료된 Token 저장
     * 5. 대시보드 데이터 반환
     */
    public synchronized DashboardResponse login(
            String username,
            String password
    ) throws IOException, JSONException {

        // 새로운 로그인 시도 전 기존 인증 상태 제거
        tokenManager.clearToken();

        // 1. Django 인증 Token 발급
        String token = apiClient.login(
                username,
                password
        );

        // 2. 관리자 API 접근 권한 검증
        DashboardResponse dashboard =
                apiClient.getDashboard(token);

        // 3. 관리자 권한 검증 성공 후 Token 저장
        tokenManager.saveToken(token);

        // 4. 최초 대시보드 데이터 반환
        return dashboard;
    }

    /**
     * 현재 인증 Token 존재 여부를 반환한다.
     *
     * 서버에서 Token이 유효한지는
     * 실제 API 요청으로 확인해야 한다.
     */
    public boolean isLoggedIn() {

        return tokenManager.hasToken();
    }

    /**
     * 현재 인증 Token을 반환한다.
     */
    public String getToken() {

        return tokenManager.getToken();
    }

    /**
     * 앱 내부의 관리자 인증 상태를 초기화한다.
     *
     * 서버에서 발급된 Token 자체를 폐기하지는 않는다.
     */
    public synchronized void logout() {

        tokenManager.clearToken();
    }
}
