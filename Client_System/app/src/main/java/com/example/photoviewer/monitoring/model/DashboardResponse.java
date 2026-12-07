package com.example.photoviewer.monitoring.model;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Django 대시보드 API 응답 데이터 모델.
 */
public final class DashboardResponse {

    public final String date;

    public final int totalCount;

    public final int unconfirmedCount;

    public final int confirmedCount;

    public final List<MonitoringEvent> recentEvents;

    private DashboardResponse(
            String date,
            int totalCount,
            int unconfirmedCount,
            int confirmedCount,
            List<MonitoringEvent> recentEvents
    ) {
        this.date = date;
        this.totalCount = totalCount;
        this.unconfirmedCount = unconfirmedCount;
        this.confirmedCount = confirmedCount;

        this.recentEvents =
                Collections.unmodifiableList(
                        new ArrayList<>(recentEvents)
                );
    }

    /**
     * 대시보드 JSON 응답을 Java 객체로 변환한다.
     */
    public static DashboardResponse fromJson(
            JSONObject json
    ) throws JSONException {

        return new DashboardResponse(
                json.getString("date"),
                json.getInt("total_count"),
                json.getInt("unconfirmed_count"),
                json.getInt("confirmed_count"),
                MonitoringEvent.fromJsonArray(
                        json.getJSONArray("recent_events")
                )
        );
    }
}
