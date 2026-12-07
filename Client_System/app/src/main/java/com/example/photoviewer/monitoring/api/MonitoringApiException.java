package com.example.photoviewer.monitoring.api;

import java.io.IOException;

/**
 * Monitoring REST API의 HTTP 오류 정보를 관리한다.
 */
public final class MonitoringApiException
        extends IOException {

    private final int statusCode;

    public MonitoringApiException(int statusCode) {

        super("Monitoring API HTTP error: "
                + statusCode);

        this.statusCode = statusCode;
    }

    public int getStatusCode() {
        return statusCode;
    }

    public boolean isUnauthorized() {
        return statusCode == 401;
    }

    public boolean isForbidden() {
        return statusCode == 403;
    }

    public boolean isNotFound() {
        return statusCode == 404;
    }

    public boolean isServerError() {
        return statusCode >= 500
                && statusCode <= 599;
    }

    /**
     * HTTP 상태 코드에 따른 사용자 안내 메시지.
     */
    public String getUserMessage() {

        switch (statusCode) {

            case 400:
                return "요청 정보를 확인해주세요.";

            case 401:
                return "인증 정보가 올바르지 않습니다.";

            case 403:
                return "관리자 접근 권한이 없습니다.";

            case 404:
                return "요청한 정보를 찾을 수 없습니다.";

            case 429:
                return "요청이 너무 많습니다. 잠시 후 다시 시도해주세요.";

            default:

                if (isServerError()) {
                    return "서버 오류가 발생했습니다.";
                }

                return "서버 요청에 실패했습니다. (HTTP "
                        + statusCode + ")";
        }
    }
}
