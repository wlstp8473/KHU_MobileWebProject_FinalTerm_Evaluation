package com.example.photoviewer.monitoring.api;

/**
 * Monitoring REST API 서버 및 통신 설정.
 */
public final class MonitoringConfig {

    private MonitoringConfig() {
    }

    // false: 로컬 Django 서버
    // true: PythonAnywhere 클라우드 서버
    public static final boolean USE_CLOUD = false;

    public static final String LOCAL_BASE_URL =
            "http://10.0.2.2:8000/";

    public static final String CLOUD_BASE_URL =
            "https://kimjinse.pythonanywhere.com/";

    public static final String BASE_URL =
            USE_CLOUD
                    ? CLOUD_BASE_URL
                    : LOCAL_BASE_URL;

    // HTTP 통신 제한 시간 (초)
    public static final int CONNECT_TIMEOUT = 5;

    public static final int READ_TIMEOUT = 15;

    public static final int WRITE_TIMEOUT = 15;

    // 이벤트 목록 기본 페이지 크기
    public static final int DEFAULT_PAGE_SIZE = 10;

    // 서버에서 허용하는 최대 페이지 크기
    public static final int MAX_PAGE_SIZE = 50;

    // 서버의 최대 이미지 업로드 크기
    public static final int MAX_IMAGE_BYTES =
            5 * 1024 * 1024;
}
