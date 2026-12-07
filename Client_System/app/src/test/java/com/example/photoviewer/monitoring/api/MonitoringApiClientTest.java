
package com.example.photoviewer.monitoring.api;

import com.example.photoviewer.monitoring.model.DashboardResponse;
import com.example.photoviewer.monitoring.model.EventListResponse;
import com.example.photoviewer.monitoring.model.MonitoringEvent;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

import okhttp3.HttpUrl;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;

import okio.Buffer;

import static org.junit.Assert.*;

/**
 * Monitoring REST API Client의 HTTP 요청,
 * 응답 파싱 및 예외 처리를 검증한다.
 *
 * 실제 Django 서버에는 요청하지 않는다.
 */
public class MonitoringApiClientTest {

    // 실제 인증 정보가 아닌 테스트 전용 가상 Token
    private static final String TEST_TOKEN =
            "0123456789abcdef0123456789abcdef01234567";

    private MockWebServer server;

    private MonitoringApiClient apiClient;

    // ========================================
    // 테스트 환경 초기화 및 종료
    // ========================================

    @Before
    public void setUp() throws IOException {

        server = new MockWebServer();

        server.start();

        apiClient = new MonitoringApiClient(
                server.url("/").toString()
        );
    }

    @After
    public void tearDown() throws IOException {

        if (server != null) {
            server.shutdown();
        }
    }

    // ========================================
    // 공통 테스트 데이터 생성
    // ========================================

    private JSONObject createEvent(
            long id,
            String eventType,
            String status
    ) throws JSONException {

        JSONObject json = new JSONObject();

        json.put("id", id);

        json.put(
                "event_id",
                id == 1
                        ? "00000000-0000-0000-0000-000000000001"
                        : "00000000-0000-0000-0000-000000000002"
        );

        json.put("event_type", eventType);

        json.put(
                "occurred_at",
                "2026-12-07T03:46:20+09:00"
        );

        json.put(
                "description",
                "Monitoring API test event"
        );

        json.put(
                "image_url",
                server.url(
                        "/api/events/" + id + "/image/"
                ).toString()
        );

        json.put("status", status);

        if (MonitoringEvent.STATUS_CONFIRMED.equals(status)) {

            json.put(
                    "acknowledged_at",
                    "2026-12-07T04:11:36+09:00"
            );

        } else {

            json.put(
                    "acknowledged_at",
                    JSONObject.NULL
            );
        }

        json.put(
                "created_at",
                "2026-12-07T03:46:21+09:00"
        );

        return json;
    }

    private JSONArray createEventArray()
            throws JSONException {

        JSONArray events = new JSONArray();

        events.put(
                createEvent(
                        2,
                        MonitoringEvent.TYPE_FALL_SUSPECTED,
                        MonitoringEvent.STATUS_UNCONFIRMED
                )
        );

        events.put(
                createEvent(
                        1,
                        MonitoringEvent.TYPE_RESTRICTED_ENTRY,
                        MonitoringEvent.STATUS_CONFIRMED
                )
        );

        return events;
    }

    private JSONObject createDashboard()
            throws JSONException {

        JSONObject json = new JSONObject();

        json.put("date", "2026-12-07");

        json.put("total_count", 2);

        json.put("unconfirmed_count", 1);

        json.put("confirmed_count", 1);

        json.put(
                "recent_events",
                createEventArray()
        );

        return json;
    }

    private JSONObject createEventList()
            throws JSONException {

        JSONObject json = new JSONObject();

        json.put("count", 2);

        json.put("next", JSONObject.NULL);

        json.put("previous", JSONObject.NULL);

        json.put(
                "results",
                createEventArray()
        );

        return json;
    }

    /**
     * MockWebServer에 JSON 응답을 등록한다.
     */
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

    /**
     * 실제 서버에 전달된 요청을 확인한다.
     */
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

    /**
     * 관리자 인증 헤더를 검증한다.
     */
    private void assertAuthentication(
            RecordedRequest request
    ) {

        assertEquals(
                "Token " + TEST_TOKEN,
                request.getHeader("Authorization")
        );
    }

    // ========================================
    // 1. 로그인 API 테스트
    // ========================================

    // A01. 로그인 요청 및 응답 검증
    @Test
    public void login_sendsCredentialsAndReturnsToken()
            throws Exception {

        JSONObject response = new JSONObject();

        response.put("token", TEST_TOKEN);

        enqueueJson(200, response);

        String token = apiClient.login(
                "test_admin",
                "test_password"
        );

        assertEquals(TEST_TOKEN, token);

        RecordedRequest request = takeRequest();

        assertEquals(
                "POST",
                request.getMethod()
        );

        assertEquals(
                "/api-token-auth/",
                request.getPath()
        );

        assertNull(
                request.getHeader("Authorization")
        );

        JSONObject body = new JSONObject(
                request.getBody().readUtf8()
        );

        assertEquals(
                "test_admin",
                body.getString("username")
        );

        assertEquals(
                "test_password",
                body.getString("password")
        );
    }

    // A02. 잘못된 응답 Token
    @Test
    public void login_rejectsInvalidResponseToken()
            throws Exception {

        JSONObject response = new JSONObject();

        response.put("token", "invalid-token");

        enqueueJson(200, response);

        IOException exception = assertThrows(
                IOException.class,
                () -> apiClient.login(
                        "test_admin",
                        "test_password"
                )
        );

        assertEquals(
                "Invalid authentication token.",
                exception.getMessage()
        );
    }

    // A03. 빈 로그인 입력 검증
    @Test
    public void login_rejectsEmptyCredentials() {

        assertThrows(
                IllegalArgumentException.class,
                () -> apiClient.login("", "password")
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> apiClient.login("admin", "")
        );

        assertEquals(
                0,
                server.getRequestCount()
        );
    }

    // ========================================
    // 2. 대시보드 API 테스트
    // ========================================

    // A04. 대시보드 응답 및 인증 헤더
    @Test
    public void getDashboard_parsesResponseAndAuthentication()
            throws Exception {

        enqueueJson(
                200,
                createDashboard()
        );

        DashboardResponse dashboard =
                apiClient.getDashboard(TEST_TOKEN);

        assertEquals(
                "2026-12-07",
                dashboard.date
        );

        assertEquals(2, dashboard.totalCount);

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
                dashboard.recentEvents.size()
        );

        RecordedRequest request = takeRequest();

        assertEquals("GET", request.getMethod());

        assertEquals(
                "/api/dashboard/",
                request.getPath()
        );

        assertAuthentication(request);
    }

    // ========================================
    // 3. 이벤트 목록 API 테스트
    // ========================================

    // A05. 기본 이벤트 목록 조회
    @Test
    public void getEvents_parsesDefaultPage()
            throws Exception {

        enqueueJson(
                200,
                createEventList()
        );

        EventListResponse response =
                apiClient.getEvents(TEST_TOKEN);

        assertEquals(2, response.count);

        assertEquals(
                2,
                response.results.size()
        );

        assertFalse(response.hasNextPage());

        assertFalse(response.hasPreviousPage());

        RecordedRequest request = takeRequest();

        assertEquals("GET", request.getMethod());

        HttpUrl url = request.getRequestUrl();

        assertNotNull(url);

        assertEquals(
                "/api/events/",
                url.encodedPath()
        );

        assertEquals(
                "1",
                url.queryParameter("page")
        );

        assertEquals(
                "10",
                url.queryParameter("page_size")
        );

        assertNull(
                url.queryParameter("event_type")
        );

        assertNull(
                url.queryParameter("status")
        );

        assertAuthentication(request);
    }

    // A06. 이벤트 필터링 요청 검증
    @Test
    public void getEvents_sendsFilterAndPagination()
            throws Exception {

        JSONObject response = new JSONObject();

        response.put("count", 11);

        response.put("next", JSONObject.NULL);

        response.put(
                "previous",
                server.url(
                        "/api/events/?page=1"
                ).toString()
        );

        JSONArray events = new JSONArray();

        events.put(
                createEvent(
                        2,
                        MonitoringEvent.TYPE_FALL_SUSPECTED,
                        MonitoringEvent.STATUS_UNCONFIRMED
                )
        );

        response.put("results", events);

        enqueueJson(200, response);

        EventListResponse result =
                apiClient.getEvents(
                        TEST_TOKEN,
                        MonitoringEvent.TYPE_FALL_SUSPECTED,
                        MonitoringEvent.STATUS_UNCONFIRMED,
                        2,
                        10
                );

        assertEquals(11, result.count);

        assertEquals(1, result.results.size());

        assertTrue(result.hasPreviousPage());

        assertFalse(result.hasNextPage());

        RecordedRequest request = takeRequest();

        HttpUrl url = request.getRequestUrl();

        assertNotNull(url);

        assertEquals("GET", request.getMethod());

        assertEquals(
                "/api/events/",
                url.encodedPath()
        );

        assertEquals(
                "FALL_SUSPECTED",
                url.queryParameter("event_type")
        );

        assertEquals(
                "UNCONFIRMED",
                url.queryParameter("status")
        );

        assertEquals(
                "2",
                url.queryParameter("page")
        );

        assertEquals(
                "10",
                url.queryParameter("page_size")
        );

        assertAuthentication(request);
    }

    // A07. 잘못된 페이지 번호
    @Test
    public void getEvents_rejectsInvalidPage() {

        assertThrows(
                IllegalArgumentException.class,
                () -> apiClient.getEvents(
                        TEST_TOKEN,
                        null,
                        null,
                        0,
                        10
                )
        );

        assertEquals(
                0,
                server.getRequestCount()
        );
    }

    // A08. 허용 페이지 크기 초과
    @Test
    public void getEvents_rejectsInvalidPageSize() {

        assertThrows(
                IllegalArgumentException.class,
                () -> apiClient.getEvents(
                        TEST_TOKEN,
                        null,
                        null,
                        1,
                        51
                )
        );

        assertEquals(
                0,
                server.getRequestCount()
        );
    }

    // ========================================
    // 4. 이벤트 상세 조회 테스트
    // ========================================

    // A09. 이벤트 상세 조회
    @Test
    public void getEventDetail_parsesEvent()
            throws Exception {

        enqueueJson(
                200,
                createEvent(
                        2,
                        MonitoringEvent.TYPE_FALL_SUSPECTED,
                        MonitoringEvent.STATUS_UNCONFIRMED
                )
        );

        MonitoringEvent event =
                apiClient.getEventDetail(
                        TEST_TOKEN,
                        2
                );

        assertEquals(2L, event.id);

        assertEquals(
                "FALL_SUSPECTED",
                event.eventType
        );

        assertEquals(
                "쓰러짐 의심 감지",
                event.getEventTypeLabel()
        );

        assertNull(event.acknowledgedAt);

        RecordedRequest request = takeRequest();

        assertEquals("GET", request.getMethod());

        assertEquals(
                "/api/events/2/",
                request.getPath()
        );

        assertAuthentication(request);
    }

    // A10. 잘못된 이벤트 ID
    @Test
    public void getEventDetail_rejectsInvalidId() {

        assertThrows(
                IllegalArgumentException.class,
                () -> apiClient.getEventDetail(
                        TEST_TOKEN,
                        0
                )
        );

        assertEquals(
                0,
                server.getRequestCount()
        );
    }

    // ========================================
    // 5. 증거 이미지 조회 테스트
    // ========================================

    // A11. 증거 이미지 응답 및 인증 확인
    @Test
    public void getEventImage_returnsImageBytes()
            throws Exception {

        // 전송된 바이트의 일치 여부를 확인하기 위한
        // 테스트 데이터이며 실제 JPEG 사진은 아니다.
        byte[] expectedImage = {
                1, 2, 3, 4, 5, 6
        };

        server.enqueue(
                new MockResponse()
                        .setResponseCode(200)
                        .setHeader(
                                "Content-Type",
                                "image/jpeg"
                        )
                        .setBody(
                                new Buffer()
                                        .write(expectedImage)
                        )
        );

        byte[] actualImage =
                apiClient.getEventImage(
                        TEST_TOKEN,
                        1
                );

        assertArrayEquals(
                expectedImage,
                actualImage
        );

        RecordedRequest request = takeRequest();

        assertEquals("GET", request.getMethod());

        assertEquals(
                "/api/events/1/image/",
                request.getPath()
        );

        assertEquals(
                "*/*",
                request.getHeader("Accept")
        );

        assertAuthentication(request);
    }

    // A12. 지원하지 않는 이미지 Content-Type
    @Test
    public void getEventImage_rejectsInvalidContentType()
            throws Exception {

        server.enqueue(
                new MockResponse()
                        .setResponseCode(200)
                        .setHeader(
                                "Content-Type",
                                "text/html"
                        )
                        .setBody("<html>Invalid image</html>")
        );

        IOException exception = assertThrows(
                IOException.class,
                () -> apiClient.getEventImage(
                        TEST_TOKEN,
                        1
                )
        );

        assertEquals(
                "Invalid image content type.",
                exception.getMessage()
        );
    }

    // A13. 최대 이미지 크기 초과
    @Test
    public void getEventImage_rejectsOversizedImage()
            throws Exception {

        byte[] oversizedImage =
                new byte[
                        MonitoringConfig.MAX_IMAGE_BYTES + 1
                        ];

        server.enqueue(
                new MockResponse()
                        .setResponseCode(200)
                        .setHeader(
                                "Content-Type",
                                "image/png"
                        )
                        .setBody(
                                new Buffer()
                                        .write(oversizedImage)
                        )
        );

        IOException exception = assertThrows(
                IOException.class,
                () -> apiClient.getEventImage(
                        TEST_TOKEN,
                        1
                )
        );

        assertEquals(
                "Image size exceeds limit.",
                exception.getMessage()
        );
    }

    // A14. 빈 이미지 응답
    @Test
    public void getEventImage_rejectsEmptyImage()
            throws Exception {

        server.enqueue(
                new MockResponse()
                        .setResponseCode(200)
                        .setHeader(
                                "Content-Type",
                                "image/jpeg"
                        )
                        .setBody("")
        );

        IOException exception = assertThrows(
                IOException.class,
                () -> apiClient.getEventImage(
                        TEST_TOKEN,
                        1
                )
        );

        assertEquals(
                "Empty image response.",
                exception.getMessage()
        );
    }

    // ========================================
    // 6. 이벤트 확인 처리 테스트
    // ========================================

    // A15. PATCH 요청 및 확인 상태 처리
    @Test
    public void acknowledgeEvent_sendsPatchAndReturnsConfirmed()
            throws Exception {

        enqueueJson(
                200,
                createEvent(
                        2,
                        MonitoringEvent.TYPE_FALL_SUSPECTED,
                        MonitoringEvent.STATUS_CONFIRMED
                )
        );

        MonitoringEvent event =
                apiClient.acknowledgeEvent(
                        TEST_TOKEN,
                        2
                );

        assertTrue(event.isConfirmed());

        assertEquals(
                "CONFIRMED",
                event.status
        );

        assertNotNull(event.acknowledgedAt);

        RecordedRequest request = takeRequest();

        assertEquals(
                "PATCH",
                request.getMethod()
        );

        assertEquals(
                "/api/events/2/",
                request.getPath()
        );

        assertAuthentication(request);

        JSONObject body = new JSONObject(
                request.getBody().readUtf8()
        );

        assertEquals(
                "CONFIRMED",
                body.getString("status")
        );
    }

    // ========================================
    // 7. HTTP 오류 응답 테스트
    // ========================================

    // A16. HTTP 400
    @Test
    public void badRequest_returnsHttp400()
            throws Exception {

        MonitoringApiException exception =
                verifyHttpError(400);

        assertEquals(
                "요청 정보를 확인해주세요.",
                exception.getUserMessage()
        );
    }

    // A17. HTTP 401
    @Test
    public void unauthorized_returnsHttp401()
            throws Exception {

        MonitoringApiException exception =
                verifyHttpError(401);

        assertTrue(exception.isUnauthorized());
    }

    // A18. HTTP 403
    @Test
    public void forbidden_returnsHttp403()
            throws Exception {

        MonitoringApiException exception =
                verifyHttpError(403);

        assertTrue(exception.isForbidden());
    }

    // A19. HTTP 404
    @Test
    public void notFound_returnsHttp404()
            throws Exception {

        MonitoringApiException exception =
                verifyHttpError(404);

        assertTrue(exception.isNotFound());
    }

    // A20. HTTP 500
    @Test
    public void serverError_returnsHttp500()
            throws Exception {

        MonitoringApiException exception =
                verifyHttpError(500);

        assertTrue(exception.isServerError());
    }

    /**
     * 공통 HTTP 오류 응답 검증.
     */
    private MonitoringApiException verifyHttpError(
            int statusCode
    ) throws Exception {

        JSONObject body = new JSONObject();

        body.put(
                "detail",
                "Test API error"
        );

        enqueueJson(
                statusCode,
                body
        );

        MonitoringApiException exception =
                assertThrows(
                        MonitoringApiException.class,
                        () -> apiClient.getDashboard(
                                TEST_TOKEN
                        )
                );

        assertEquals(
                statusCode,
                exception.getStatusCode()
        );

        return exception;
    }

    // ========================================
    // 8. 기타 예외 처리 테스트
    // ========================================

    // A21. 잘못된 JSON 응답
    @Test
    public void malformedJson_throwsJSONException()
            throws Exception {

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
                () -> apiClient.getDashboard(
                        TEST_TOKEN
                )
        );
    }

    // A22. 잘못된 인증 Token
    @Test
    public void invalidToken_preventsHttpRequest() {

        assertThrows(
                IllegalArgumentException.class,
                () -> apiClient.getDashboard(
                        "invalid-token"
                )
        );

        assertEquals(
                0,
                server.getRequestCount()
        );
    }

    //TEST - FCM Token 등록 요청 검증
    @Test
    public void registerDeviceToken_sendsPostRequest()
            throws Exception {

        String fcmToken = "fcm-test-device-token";

        server.enqueue(
                new MockResponse()
                        .setResponseCode(201)
                        .setHeader(
                                "Content-Type",
                                "application/json"
                        )
                        .setBody(
                                "{\"id\":1,"
                                        + "\"is_active\":true,"
                                        + "\"created\":true}"
                        )
        );

        apiClient.registerDeviceToken(
                TEST_TOKEN,
                fcmToken
        );

        RecordedRequest request =
                server.takeRequest(
                        5,
                        TimeUnit.SECONDS
                );

        assertNotNull(request);

        assertEquals(
                "POST",
                request.getMethod()
        );

        assertEquals(
                "/api/devices/token/",
                request.getPath()
        );

        assertEquals(
                "Token " + TEST_TOKEN,
                request.getHeader("Authorization")
        );

        JSONObject body = new JSONObject(
                request.getBody().readUtf8()
        );

        assertEquals(
                fcmToken,
                body.getString("token")
        );
    }

    //TEST - FCM Token 해제 요청 검증

    @Test
    public void deactivateDeviceToken_sendsDeleteRequest()
            throws Exception {

        String fcmToken = "fcm-test-device-token";

        server.enqueue(
                new MockResponse()
                        .setResponseCode(200)
                        .setHeader(
                                "Content-Type",
                                "application/json"
                        )
                        .setBody(
                                "{\"is_active\":false}"
                        )
        );

        apiClient.deactivateDeviceToken(
                TEST_TOKEN,
                fcmToken
        );

        RecordedRequest request =
                server.takeRequest(
                        5,
                        TimeUnit.SECONDS
                );

        assertNotNull(request);

        assertEquals(
                "DELETE",
                request.getMethod()
        );

        assertEquals(
                "/api/devices/token/",
                request.getPath()
        );

        assertEquals(
                "Token " + TEST_TOKEN,
                request.getHeader("Authorization")
        );

        JSONObject body = new JSONObject(
                request.getBody().readUtf8()
        );

        assertEquals(
                fcmToken,
                body.getString("token")
        );
    }

    //TEST - 잘못된 FCM Token 검증

    @Test
    public void registerDeviceToken_rejectsBlankToken()
            throws Exception {

        try {

            apiClient.registerDeviceToken(
                    TEST_TOKEN,
                    "   "
            );

            fail("Expected IllegalArgumentException.");

        } catch (IllegalArgumentException expected) {

            assertEquals(
                    0,
                    server.getRequestCount()
            );
        }
    }

    //TEST - 인증 실패 응답 검증

    @Test
    public void registerDeviceToken_handlesUnauthorized()
            throws Exception {

        server.enqueue(
                new MockResponse()
                        .setResponseCode(401)
                        .setHeader(
                                "Content-Type",
                                "application/json"
                        )
                        .setBody(
                                "{\"detail\":\"Invalid token.\"}"
                        )
        );

        try {

            apiClient.registerDeviceToken(
                    TEST_TOKEN,
                    "fcm-test-device-token"
            );

            fail("Expected MonitoringApiException.");

        } catch (MonitoringApiException exception) {

            assertEquals(
                    401,
                    exception.getStatusCode()
            );

            assertTrue(
                    exception.isUnauthorized()
            );
        }
    }
}
