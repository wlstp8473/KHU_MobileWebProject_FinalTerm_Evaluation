package com.example.photoviewer.monitoring.model;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Django Monitoring REST API의 개별 이벤트 데이터 모델.
 */
public final class MonitoringEvent {

    public static final String TYPE_RESTRICTED_ENTRY =
            "RESTRICTED_ENTRY";

    public static final String TYPE_FALL_SUSPECTED =
            "FALL_SUSPECTED";

    public static final String STATUS_UNCONFIRMED =
            "UNCONFIRMED";

    public static final String STATUS_CONFIRMED =
            "CONFIRMED";

    public final long id;
    public final String eventId;
    public final String eventType;
    public final String occurredAt;
    public final String description;
    public final String imageUrl;
    public final String status;
    public final String acknowledgedAt;
    public final String createdAt;

    private MonitoringEvent(
            long id,
            String eventId,
            String eventType,
            String occurredAt,
            String description,
            String imageUrl,
            String status,
            String acknowledgedAt,
            String createdAt
    ) {
        this.id = id;
        this.eventId = eventId;
        this.eventType = eventType;
        this.occurredAt = occurredAt;
        this.description = description;
        this.imageUrl = imageUrl;
        this.status = status;
        this.acknowledgedAt = acknowledgedAt;
        this.createdAt = createdAt;
    }

    /**
     * Django JSON 응답을 MonitoringEvent 객체로 변환한다.
     */
    public static MonitoringEvent fromJson(
            JSONObject json
    ) throws JSONException {

        return new MonitoringEvent(
                json.getLong("id"),
                json.getString("event_id"),
                json.getString("event_type"),
                json.getString("occurred_at"),
                json.getString("description"),
                json.getString("image_url"),
                json.getString("status"),
                json.isNull("acknowledged_at")
                        ? null
                        : json.getString("acknowledged_at"),
                json.getString("created_at")
        );
    }

    /**
     * JSON 배열을 이벤트 목록으로 변환한다.
     */
    public static List<MonitoringEvent> fromJsonArray(
            JSONArray array
    ) throws JSONException {

        List<MonitoringEvent> events = new ArrayList<>();

        for (int i = 0; i < array.length(); i++) {
            events.add(
                    fromJson(array.getJSONObject(i))
            );
        }

        return events;
    }

    /**
     * 관리자 확인 완료 여부를 반환한다.
     */
    public boolean isConfirmed() {
        return STATUS_CONFIRMED.equals(status);
    }

    /**
     * Android 화면에서 사용할 이벤트 유형 명칭.
     */
    public String getEventTypeLabel() {

        switch (eventType) {

            case TYPE_RESTRICTED_ENTRY:
                return "제한구역 침입 감지";

            case TYPE_FALL_SUSPECTED:
                return "쓰러짐 의심 감지";

            default:
                return "알 수 없는 이벤트";
        }
    }

    /**
     * Android 화면에서 사용할 확인 상태 명칭.
     */
    public String getStatusLabel() {

        switch (status) {

            case STATUS_UNCONFIRMED:
                return "미확인";

            case STATUS_CONFIRMED:
                return "확인 완료";

            default:
                return "알 수 없는 상태";
        }
    }
}
