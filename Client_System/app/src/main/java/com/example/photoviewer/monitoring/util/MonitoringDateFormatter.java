package com.example.photoviewer.monitoring.util;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Monitoring 서비스의 날짜 및 시간 표시 형식을 관리한다.
 *
 * 서버의 ISO 8601 날짜를 한국 표준시(KST)로 변환한다.
 * Android API 24 이상에서 사용할 수 있도록 구성한다.
 */
public final class MonitoringDateFormatter {

    private static final TimeZone DISPLAY_TIME_ZONE =
            TimeZone.getTimeZone("Asia/Seoul");

    private static final Pattern ISO_DATE_TIME_PATTERN =
            Pattern.compile(
                    "^(\\d{4}-\\d{2}-\\d{2}T"
                            + "\\d{2}:\\d{2}:\\d{2})"
                            + "(?:\\.(\\d{1,9}))?"
                            + "(Z|[+-]\\d{2}:\\d{2})$"
            );

    private MonitoringDateFormatter() {
    }

    /**
     * 이벤트 발생 시간 또는 확인 시간을 화면 표시 형식으로 변환한다.
     *
     * 예:
     * 2026-12-07T04:11:36.917517+09:00
     * -> 2026.12.07 04:11:36
     */
    public static String formatDateTime(String value) {

        if (value == null || value.trim().isEmpty()) {
            return "-";
        }

        String input = value.trim();

        Matcher matcher =
                ISO_DATE_TIME_PATTERN.matcher(input);

        // 알 수 없는 형식의 데이터는 원본을 반환한다.
        if (!matcher.matches()) {
            return input;
        }

        String dateTime = matcher.group(1);
        String fraction = matcher.group(2);
        String offset = matcher.group(3);

        // SimpleDateFormat의 밀리초 형식으로 정규화
        String milliseconds =
                fraction == null
                        ? "000"
                        : (fraction + "000").substring(0, 3);

        // UTC 표기를 +00:00 형식으로 통일
        if ("Z".equals(offset)) {
            offset = "+00:00";
        }

        String normalized =
                dateTime
                        + "."
                        + milliseconds
                        + offset;

        SimpleDateFormat parser =
                new SimpleDateFormat(
                        "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
                        Locale.US
                );

        parser.setLenient(false);

        SimpleDateFormat formatter =
                new SimpleDateFormat(
                        "yyyy.MM.dd HH:mm:ss",
                        Locale.KOREA
                );

        formatter.setTimeZone(DISPLAY_TIME_ZONE);

        try {

            Date parsed = parser.parse(normalized);

            if (parsed == null) {
                return input;
            }

            return formatter.format(parsed);

        } catch (java.text.ParseException exception) {

            return input;
        }
    }
}
