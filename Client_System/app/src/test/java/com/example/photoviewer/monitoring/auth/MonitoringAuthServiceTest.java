
package com.example.photoviewer.monitoring.auth;

import com.example.photoviewer.monitoring.api.MonitoringApiClient;
import com.example.photoviewer.monitoring.api.MonitoringApiException;
import com.example.photoviewer.monitoring.model.DashboardResponse;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;

import static org.junit.Assert.*;

/**
 * 관리자 로그인, 권한 검증 및 인증 상태를 테스트한다.
 *
 * 실제 Django 서버 및 DB에는 접근하지 않는다.
 */
public class MonitoringAuthServiceTest {

    // 실제 인증 정보가 아닌 테스트 전용 Token
    private static final String TEST_TOKEN =
            "0123456789abcdef0123456789abcdef01234567";

    private MockWebServer server;

    private TokenManager tokenManager;

    private MonitoringAuthService authService;

    // ========================================
    // 테스트 초기화 및 종료
    // ========================================

    @Before
    public void setUp() throws IOException {

        server = new MockWebServer();

        server.start();

        tokenManager = TokenManager.getInstance();

        tokenManager.clearToken();

        MonitoringApiClient apiClient =
                new MonitoringApiClient(
                        server.url("/").toString()
                );

        authService = new MonitoringAuthService(
                apiClient,
                tokenManager
        );
    }

    @After
    public void tearDown() throws IOException {

        tokenManager.clearToken();

        if (server != null) {
            server.shutdown();
        }
    }

    // ========================================
    // 공통 테스트 응답 생성
    // ========================================

    private void enqueueJson(
            int statusCode,
            JSONObject body
    ) {

        server.enqueue(
                new MockResponse()
                        .setResponseCode(statusCode)
                        .setHeader(
                                "Content-Type",
                                "application/json"
                        )
                        .setBody(body.toString())
        );
    }

    private void enqueueLoginSuccess()
            throws JSONException {

        JSONObject json = new JSONObject();

        json.put("token", TEST_TOKEN);

        enqueueJson(200, json);
    }

    private void enqueueDashboardSuccess()
            throws JSONException {

        JSONObject json = new JSONObject();

        json.put("date", "2026-12-07");
        json.put("total_count", 2);
        json.put("unconfirmed_count", 1);
        json.put("confirmed_count", 1);
        json.put("recent_events", new JSONArray());

        enqueueJson(200, json);
    }

    private void enqueueError(
            int statusCode
    ) throws JSONException {

        JSONObject json = new JSONObject();

        json.put(
                "detail",
                "Test authentication error"
        );

        enqueueJson(statusCode, json);
    }

    private RecordedRequest takeRequest()
            throws InterruptedException {

        RecordedRequest request =
                server.takeRequest(
                        3,
                        TimeUnit.SECONDS
                );

        assertNotNull(
                "HTTP request was not received.",
                request
        );

        return request;
    }

    private void assertLoggedOut() {

        assertFalse(authService.isLoggedIn());

        assertNull(authService.getToken());

        assertFalse(tokenManager.hasToken());
    }

    // ========================================
    // AUTH01. 정상 관리자 로그인
    // ========================================

    @Test
    public void login_adminSuccessStoresToken()
            throws Exception {

        enqueueLoginSuccess();

        enqueueDashboardSuccess();

        DashboardResponse dashboard =
                authService.login(
                        "test_admin",
                        "test_password"
                );

        assertTrue(authService.isLoggedIn());

        assertEquals(
                TEST_TOKEN,
                authService.getToken()
        );

        assertEquals(
                TEST_TOKEN,
                tokenManager.getToken()
        );

        assertEquals(
                2,
                dashboard.totalCount
        );

        assertEquals(
                1,
                dashboard.unconfirmedCount
        );

        assertEquals(
                1,
                dashboard.confirmedCount
        );

        assertEquals(
                2,
                server.getRequestCount()
        );

        // 첫 번째 요청: Token 발급
        RecordedRequest loginRequest =
                takeRequest();

        assertEquals(
                "POST",
                loginRequest.getMethod()
        );

        assertEquals(
                "/api-token-auth/",
                loginRequest.getPath()
        );

        // 두 번째 요청: 관리자 접근 권한 검증
        RecordedRequest dashboardRequest =
                takeRequest();

        assertEquals(
                "GET",
                dashboardRequest.getMethod()
        );

        assertEquals(
                "/api/dashboard/",
                dashboardRequest.getPath()
        );

        assertEquals(
                "Token " + TEST_TOKEN,
                dashboardRequest.getHeader(
                        "Authorization"
                )
        );
    }

    // ========================================
    // AUTH02. 잘못된 로그인 정보
    // ========================================

    @Test
    public void login_invalidCredentialsDoesNotStoreToken()
            throws Exception {

        enqueueError(400);

        MonitoringApiException exception =
                assertThrows(
                        MonitoringApiException.class,
                        () -> authService.login(
                                "test_admin",
                                "wrong_password"
                        )
                );

        assertEquals(
                400,
                exception.getStatusCode()
        );

        assertLoggedOut();

        // 로그인 실패 시 대시보드 요청 미실행
        assertEquals(
                1,
                server.getRequestCount()
        );
    }

    // ========================================
    // AUTH03. 관리자 권한 부족
    // ========================================

    @Test
    public void login_nonAdminDoesNotStoreToken()
            throws Exception {

        // 일반 사용자도 Token 발급은 가능
        enqueueLoginSuccess();

        // 관리자 API 접근 거부
        enqueueError(403);

        MonitoringApiException exception =
                assertThrows(
                        MonitoringApiException.class,
                        () -> authService.login(
                                "test_user",
                                "test_password"
                        )
                );

        assertTrue(exception.isForbidden());

        assertEquals(
                403,
                exception.getStatusCode()
        );

        assertLoggedOut();

        assertEquals(
                2,
                server.getRequestCount()
        );
    }

    // ========================================
    // AUTH04. 관리자 API 인증 실패
    // ========================================

    @Test
    public void login_unauthorizedDoesNotStoreToken()
            throws Exception {

        enqueueLoginSuccess();

        enqueueError(401);

        MonitoringApiException exception =
                assertThrows(
                        MonitoringApiException.class,
                        () -> authService.login(
                                "test_admin",
                                "test_password"
                        )
                );

        assertTrue(exception.isUnauthorized());

        assertLoggedOut();
    }

    // ========================================
    // AUTH05. 관리자 API 서버 오류
    // ========================================

    @Test
    public void login_serverErrorDoesNotStoreToken()
            throws Exception {

        enqueueLoginSuccess();

        enqueueError(500);

        MonitoringApiException exception =
                assertThrows(
                        MonitoringApiException.class,
                        () -> authService.login(
                                "test_admin",
                                "test_password"
                        )
                );

        assertTrue(exception.isServerError());

        assertLoggedOut();
    }

    // ========================================
    // AUTH06. 잘못된 대시보드 응답
    // ========================================

    @Test
    public void login_invalidDashboardDoesNotStoreToken()
            throws Exception {

        enqueueLoginSuccess();

        server.enqueue(
                new MockResponse()
                        .setResponseCode(200)
                        .setHeader(
                                "Content-Type",
                                "application/json"
                        )
                        .setBody("invalid-json")
        );

        assertThrows(
                JSONException.class,
                () -> authService.login(
                        "test_admin",
                        "test_password"
                )
        );

        assertLoggedOut();
    }

    // ========================================
    // AUTH07. 기존 인증 상태에서 로그인 실패
    // ========================================

    @Test
    public void login_failureClearsPreviousToken()
            throws Exception {

        tokenManager.saveToken(TEST_TOKEN);

        assertTrue(authService.isLoggedIn());

        enqueueError(400);

        assertThrows(
                MonitoringApiException.class,
                () -> authService.login(
                        "another_admin",
                        "wrong_password"
                )
        );

        assertLoggedOut();
    }

    // ========================================
    // AUTH08. 로그아웃
    // ========================================

    @Test
    public void logout_clearsAuthentication()
            throws Exception {

        enqueueLoginSuccess();

        enqueueDashboardSuccess();

        authService.login(
                "test_admin",
                "test_password"
        );

        assertTrue(authService.isLoggedIn());

        authService.logout();

        assertLoggedOut();

        // 로그아웃은 앱 내부 상태만 초기화
        assertEquals(
                2,
                server.getRequestCount()
        );
    }

    // ========================================
    // AUTH09. 초기 인증 상태
    // ========================================

    @Test
    public void initialState_isLoggedOut() {

        assertLoggedOut();

        assertEquals(
                0,
                server.getRequestCount()
        );
    }
}
