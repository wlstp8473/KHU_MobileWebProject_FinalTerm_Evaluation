package com.example.photoviewer.monitoring.util;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

/**
 * Monitoring 날짜 및 시간 변환 기능 테스트.
 */
public class MonitoringDateFormatterTest {

    // DT01. 정상 한국 표준시
    @Test
    public void formatDateTime_formatsKoreanTime() {

        String result =
                MonitoringDateFormatter.formatDateTime(
                        "2026-12-07T04:11:36+09:00"
                );

        assertEquals(
                "2026.12.07 04:11:36",
                result
        );
    }

    // DT02. 소수점 이하 시간이 포함된 날짜
    @Test
    public void formatDateTime_handlesFractionalSeconds() {

        String result =
                MonitoringDateFormatter.formatDateTime(
                        "2026-12-07T04:11:36.917517+09:00"
                );

        assertEquals(
                "2026.12.07 04:11:36",
                result
        );

        assertEquals(
                "2026.12.07 04:11:36",
                MonitoringDateFormatter.formatDateTime(
                        "2026-12-07T04:11:36.1+09:00"
                )
        );
    }

    // DT03. UTC 시간의 한국 표준시 변환
    @Test
    public void formatDateTime_convertsUtcToKst() {

        String result =
                MonitoringDateFormatter.formatDateTime(
                        "2026-12-07T01:00:00Z"
                );

        assertEquals(
                "2026.12.07 10:00:00",
                result
        );
    }

    // DT04. 시간대 변환에 따른 날짜 변경
    @Test
    public void formatDateTime_handlesDateBoundary() {

        String result =
                MonitoringDateFormatter.formatDateTime(
                        "2026-12-06T19:11:36Z"
                );

        assertEquals(
                "2026.12.07 04:11:36",
                result
        );
    }

    // DT05. null 값 처리
    @Test
    public void formatDateTime_handlesNull() {

        assertEquals(
                "-",
                MonitoringDateFormatter.formatDateTime(null)
        );
    }

    // DT06. 빈 문자열 처리
    @Test
    public void formatDateTime_handlesBlankValue() {

        assertEquals(
                "-",
                MonitoringDateFormatter.formatDateTime("")
        );

        assertEquals(
                "-",
                MonitoringDateFormatter.formatDateTime("   ")
        );
    }

    // DT07. 잘못된 날짜 형식
    @Test
    public void formatDateTime_preservesInvalidFormat() {

        String invalid = "invalid-date";

        assertEquals(
                invalid,
                MonitoringDateFormatter.formatDateTime(invalid)
        );
    }

    // DT08. 존재하지 않는 날짜
    @Test
    public void formatDateTime_preservesInvalidDate() {

        String invalid =
                "2026-02-30T10:00:00+09:00";

        assertEquals(
                invalid,
                MonitoringDateFormatter.formatDateTime(invalid)
        );
    }
}
