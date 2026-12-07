package com.example.photoviewer.monitoring.util;

import com.example.photoviewer.R;
import com.example.photoviewer.monitoring.model.MonitoringEvent;

/**
 * 서버의 원본 이벤트 설명을 사용자 친화적인
 * Android 문자열 리소스로 변환한다.
 *
 * 서버 데이터 및 감지 알고리즘은 변경하지 않는다.
 */
public final class MonitoringDescriptionFormatter {

    private MonitoringDescriptionFormatter() {
    }

    /**
     * 이벤트 설명에 대응하는 문자열 리소스 ID를 반환한다.
     *
     * 변환할 수 없는 설명은 0을 반환하여
     * 호출 측에서 원본 설명을 유지하도록 한다.
     */
    public static int resolveResId(
            String eventType,
            String description
    ) {

        if (description == null
                || description.trim().isEmpty()) {

            return R.string.monitoring_event_detail_no_description;
        }

        String normalized = description.trim();

        // F1. 제한구역 침입 감지
        if (MonitoringEvent.TYPE_RESTRICTED_ENTRY
                .equals(eventType)) {

            return R.string.monitoring_description_restricted_entry;
        }

        // F2. 쓰러짐 의심 감지
        if (MonitoringEvent.TYPE_FALL_SUSPECTED
                .equals(eventType)) {

            switch (normalized) {

                case "Suspected fall: Condition A":

                    return R.string.monitoring_description_fall_a;

                case "Suspected fall: Condition B":

                    return R.string.monitoring_description_fall_b;

                case "Suspected fall: Condition A + B":

                    return R.string.monitoring_description_fall_ab;

                case "Suspected fall: Condition A (Hysteresis)":

                    return R.string.monitoring_description_fall_a_hysteresis;

                default:

                    // 새로운 감지 조건이나 알 수 없는 설명은
                    // 원본 내용을 그대로 유지한다.
                    return 0;
            }
        }

        // 알 수 없는 이벤트 유형은 원본 설명 유지
        return 0;
    }
}
