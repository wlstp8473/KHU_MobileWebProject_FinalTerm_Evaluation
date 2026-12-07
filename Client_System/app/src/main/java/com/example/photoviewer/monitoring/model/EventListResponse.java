package com.example.photoviewer.monitoring.model;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Django 이벤트 목록 API의 페이지네이션 응답 모델.
 */
public final class EventListResponse {

    public final int count;

    public final String next;

    public final String previous;

    public final List<MonitoringEvent> results;

    private EventListResponse(
            int count,
            String next,
            String previous,
            List<MonitoringEvent> results
    ) {
        this.count = count;
        this.next = next;
        this.previous = previous;

        this.results =
                Collections.unmodifiableList(
                        new ArrayList<>(results)
                );
    }

    /**
     * 이벤트 목록 JSON 응답을 Java 객체로 변환한다.
     */
    public static EventListResponse fromJson(
            JSONObject json
    ) throws JSONException {

        return new EventListResponse(
                json.getInt("count"),
                json.isNull("next")
                        ? null
                        : json.getString("next"),
                json.isNull("previous")
                        ? null
                        : json.getString("previous"),
                MonitoringEvent.fromJsonArray(
                        json.getJSONArray("results")
                )
        );
    }

    /**
     * 다음 페이지 존재 여부.
     */
    public boolean hasNextPage() {
        return next != null && !next.isEmpty();
    }

    /**
     * 이전 페이지 존재 여부.
     */
    public boolean hasPreviousPage() {
        return previous != null && !previous.isEmpty();
    }
}
