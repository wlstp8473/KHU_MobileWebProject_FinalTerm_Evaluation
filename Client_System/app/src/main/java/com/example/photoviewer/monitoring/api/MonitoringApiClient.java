
package com.example.photoviewer.monitoring.api;

import com.example.photoviewer.monitoring.model.DashboardResponse;
import com.example.photoviewer.monitoring.model.EventListResponse;
import com.example.photoviewer.monitoring.model.MonitoringEvent;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.TimeUnit;

import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Django Monitoring REST API 통신 모듈.
 *
 * 모든 네트워크 요청은 백그라운드 스레드에서 실행해야 한다.
 */
public final class MonitoringApiClient {

    private static final MediaType JSON =
            MediaType.get("application/json; charset=utf-8");

    private static final OkHttpClient SHARED_CLIENT =
            new OkHttpClient.Builder()
                    .connectTimeout(
                            MonitoringConfig.CONNECT_TIMEOUT,
                            TimeUnit.SECONDS
                    )
                    .readTimeout(
                            MonitoringConfig.READ_TIMEOUT,
                            TimeUnit.SECONDS
                    )
                    .writeTimeout(
                            MonitoringConfig.WRITE_TIMEOUT,
                            TimeUnit.SECONDS
                    )
                    .followRedirects(false)
                    .followSslRedirects(false)
                    .build();

    private final OkHttpClient client;

    private final HttpUrl baseUrl;

    /**
     * 기본 서버 설정으로 API Client를 생성한다.
     */
    public MonitoringApiClient() {

        this(MonitoringConfig.BASE_URL);
    }

    /**
     * 테스트 및 서버 환경 전환을 위한 생성자.
     */
    public MonitoringApiClient(String baseUrl) {

        this.baseUrl = HttpUrl.get(baseUrl);

        if (!this.baseUrl.encodedPath().equals("/")
                || this.baseUrl.query() != null
                || this.baseUrl.fragment() != null
                || !this.baseUrl.username().isEmpty()
                || !this.baseUrl.password().isEmpty()) {

            throw new IllegalArgumentException(
                    "Invalid monitoring base URL."
            );
        }

        this.client = SHARED_CLIENT;
    }

    // ========================================
    // 1. 관리자 로그인
    // ========================================

    public String login(
            String username,
            String password
    ) throws IOException, JSONException {

        if (username == null || username.trim().isEmpty()
                || password == null || password.isEmpty()) {

            throw new IllegalArgumentException(
                    "Username and password are required."
            );
        }

        JSONObject json = new JSONObject();

        json.put("username", username.trim());
        json.put("password", password);

        RequestBody body =
                RequestBody.create(json.toString(), JSON);

        Request request =
                new Request.Builder()
                        .url(endpoint("api-token-auth/"))
                        .header("Accept", "application/json")
                        .post(body)
                        .build();

        JSONObject response = executeJson(request);

        String token = response.getString("token");

        if (!token.matches("[0-9a-fA-F]{40}")) {

            throw new IOException(
                    "Invalid authentication token."
            );
        }

        return token;
    }

    // ========================================
    // 2. 대시보드 조회
    // ========================================

    public DashboardResponse getDashboard(
            String token
    ) throws IOException, JSONException {

        Request request =
                authenticatedRequest(
                        endpoint("api/dashboard/"),
                        token
                )
                        .get()
                        .build();

        return DashboardResponse.fromJson(
                executeJson(request)
        );
    }

    // ========================================
    // 3. 이벤트 목록 조회
    // ========================================

    public EventListResponse getEvents(
            String token,
            String eventType,
            String eventStatus,
            int page,
            int pageSize
    ) throws IOException, JSONException {

        if (page < 1) {

            throw new IllegalArgumentException(
                    "Page must be at least 1."
            );
        }

        if (pageSize < 1
                || pageSize > MonitoringConfig.MAX_PAGE_SIZE) {

            throw new IllegalArgumentException(
                    "Invalid page size."
            );
        }

        HttpUrl.Builder urlBuilder =
                endpoint("api/events/")
                        .newBuilder()
                        .addQueryParameter(
                                "page",
                                String.valueOf(page)
                        )
                        .addQueryParameter(
                                "page_size",
                                String.valueOf(pageSize)
                        );

        if (eventType != null && !eventType.isEmpty()) {

            urlBuilder.addQueryParameter(
                    "event_type",
                    eventType
            );
        }

        if (eventStatus != null && !eventStatus.isEmpty()) {

            urlBuilder.addQueryParameter(
                    "status",
                    eventStatus
            );
        }

        Request request =
                authenticatedRequest(
                        urlBuilder.build(),
                        token
                )
                        .get()
                        .build();

        return EventListResponse.fromJson(
                executeJson(request)
        );
    }

    /**
     * 필터 없이 첫 페이지를 조회한다.
     */
    public EventListResponse getEvents(
            String token
    ) throws IOException, JSONException {

        return getEvents(
                token,
                null,
                null,
                1,
                MonitoringConfig.DEFAULT_PAGE_SIZE
        );
    }

    // ========================================
    // 4. 이벤트 상세 조회
    // ========================================

    public MonitoringEvent getEventDetail(
            String token,
            long eventId
    ) throws IOException, JSONException {

        Request request =
                authenticatedRequest(
                        eventEndpoint(eventId, ""),
                        token
                )
                        .get()
                        .build();

        return MonitoringEvent.fromJson(
                executeJson(request)
        );
    }

    // ========================================
    // 5. 이벤트 증거 이미지 조회
    // ========================================

    public byte[] getEventImage(
            String token,
            long eventId
    ) throws IOException {

        Request request =
                authenticatedRequest(
                        eventEndpoint(eventId, "image/"),
                        token
                )
                        .header(
                                "Accept",
                                "*/*"
                        )
                        .get()
                        .build();

        try (Response response =
                     client.newCall(request).execute()) {

            if (!response.isSuccessful()) {

                throw new MonitoringApiException(
                        response.code()
                );
            }

            ResponseBody body = response.body();

            if (body == null) {

                throw new IOException(
                        "Empty image response."
                );
            }

            MediaType contentType = body.contentType();

            if (contentType == null
                    || !"image".equals(contentType.type())
                    || !("jpeg".equals(contentType.subtype())
                    || "png".equals(contentType.subtype()))) {

                throw new IOException(
                        "Invalid image content type."
                );
            }

            if (body.contentLength()
                    > MonitoringConfig.MAX_IMAGE_BYTES) {

                throw new IOException(
                        "Image size exceeds limit."
                );
            }

            try (InputStream input = body.byteStream();
                 ByteArrayOutputStream output =
                         new ByteArrayOutputStream()) {

                byte[] buffer = new byte[8192];

                int count;
                int total = 0;

                while ((count = input.read(buffer)) != -1) {

                    total += count;

                    if (total > MonitoringConfig.MAX_IMAGE_BYTES) {

                        throw new IOException(
                                "Image size exceeds limit."
                        );
                    }

                    output.write(buffer, 0, count);
                }

                if (total == 0) {

                    throw new IOException(
                            "Empty image response."
                    );
                }

                return output.toByteArray();
            }
        }
    }

    // ========================================
    // 6. 이벤트 확인 처리
    // ========================================

    public MonitoringEvent acknowledgeEvent(
            String token,
            long eventId
    ) throws IOException, JSONException {

        JSONObject json = new JSONObject();

        json.put(
                "status",
                MonitoringEvent.STATUS_CONFIRMED
        );

        RequestBody body =
                RequestBody.create(json.toString(), JSON);

        Request request =
                authenticatedRequest(
                        eventEndpoint(eventId, ""),
                        token
                )
                        .patch(body)
                        .build();

        return MonitoringEvent.fromJson(
                executeJson(request)
        );
    }


// ========================================
// 7. FCM 기기 Token 등록 및 해제
// ========================================

    /**
     * 현재 관리자 계정에 FCM Token을 등록한다.
     *
     * 신규 Token은 생성하고,
     * 기존 Token은 활성 상태로 갱신한다.
     */
    public void registerDeviceToken(
            String authToken,
            String fcmToken
    ) throws IOException, JSONException {

        RequestBody body = createDeviceTokenBody(fcmToken);

        Request request =
                authenticatedRequest(
                        endpoint("api/devices/token/"),
                        authToken
                )
                        .post(body)
                        .build();

        JSONObject response = executeJson(request);

        if (!response.getBoolean("is_active")) {

            throw new IOException(
                    "Device token registration failed."
            );
        }
    }

    /**
     * 현재 관리자 계정의 FCM Token을 비활성화한다.
     */
    public void deactivateDeviceToken(
            String authToken,
            String fcmToken
    ) throws IOException, JSONException {

        RequestBody body = createDeviceTokenBody(fcmToken);

        Request request =
                authenticatedRequest(
                        endpoint("api/devices/token/"),
                        authToken
                )
                        .delete(body)
                        .build();

        JSONObject response = executeJson(request);

        if (response.getBoolean("is_active")) {

            throw new IOException(
                    "Device token deactivation failed."
            );
        }
    }

    /**
     * FCM Token 등록 및 해제에 사용하는 JSON Body.
     */
    private RequestBody createDeviceTokenBody(
            String fcmToken
    ) throws JSONException {

        if (fcmToken == null
                || fcmToken.trim().isEmpty()
                || fcmToken.trim().length() > 512) {

            throw new IllegalArgumentException(
                    "Invalid FCM device token."
            );
        }

        JSONObject json = new JSONObject();

        json.put("token", fcmToken.trim());

        return RequestBody.create(
                json.toString(),
                JSON
        );
    }

    // ========================================
    // 공통 HTTP 요청 처리
    // ========================================

    private Request.Builder authenticatedRequest(
            HttpUrl url,
            String token
    ) {

        if (token == null
                || !token.matches("[0-9a-fA-F]{40}")) {

            throw new IllegalArgumentException(
                    "Valid authentication token is required."
            );
        }

        return new Request.Builder()
                .url(url)
                .header(
                        "Authorization",
                        "Token " + token
                )
                .header(
                        "Accept",
                        "application/json"
                );
    }

    private JSONObject executeJson(
            Request request
    ) throws IOException, JSONException {

        try (Response response =
                     client.newCall(request).execute()) {

            if (!response.isSuccessful()) {

                throw new MonitoringApiException(
                        response.code()
                );
            }

            ResponseBody body = response.body();

            if (body == null) {

                throw new IOException(
                        "Empty API response."
                );
            }

            String responseText = body.string();

            if (responseText.trim().isEmpty()) {

                throw new IOException(
                        "Empty JSON response."
                );
            }

            return new JSONObject(responseText);
        }
    }

    // ========================================
    // 공통 URL 생성
    // ========================================

    private HttpUrl endpoint(String path) {

        return baseUrl.newBuilder()
                .addPathSegments(path)
                .build();
    }

    private HttpUrl eventEndpoint(
            long eventId,
            String suffix
    ) {

        if (eventId <= 0) {

            throw new IllegalArgumentException(
                    "Invalid event ID."
            );
        }

        return endpoint(
                "api/events/"
                        + eventId
                        + "/"
                        + suffix
        );
    }
}
