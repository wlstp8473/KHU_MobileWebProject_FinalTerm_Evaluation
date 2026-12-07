
package com.example.photoviewer.monitoring.model;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.*;

/**
 * Monitoring 데이터 모델의 JSON 파싱 및
 * 상태 변환 기능을 검증한다.
 */
public class MonitoringModelTest {

    private static final String RESTRICTED_EVENT_ID =
            "7986aab2-a397-46cf-94b8-47b37afa3c66";

    private static final String FALL_EVENT_ID =
            "46ae23a6-57b0-4a82-b577-c829ea41fbe7";

    // ========================================
    // 공통 테스트 데이터 생성
    // ========================================

    private JSONObject createEvent(
            long id,
            String eventId,
            String eventType,
            String status
    ) throws JSONException {

        JSONObject json = new JSONObject();

        json.put("id", id);
        json.put("event_id", eventId);
        json.put("event_type", eventType);

        json.put(
                "occurred_at",
                "2026-12-07T03:46:20+09:00"
        );

        json.put(
                "description",
                "Monitoring test event"
        );

        json.put(
                "image_url",
                "http://10.0.2.2:8000/api/events/"
                        + id + "/image/"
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

    private JSONObject createRestrictedEvent()
            throws JSONException {

        return createEvent(
                1,
                RESTRICTED_EVENT_ID,
                MonitoringEvent.TYPE_RESTRICTED_ENTRY,
                MonitoringEvent.STATUS_CONFIRMED
        );
    }

    private JSONObject createFallEvent()
            throws JSONException {

        return createEvent(
                2,
                FALL_EVENT_ID,
                MonitoringEvent.TYPE_FALL_SUSPECTED,
                MonitoringEvent.STATUS_UNCONFIRMED
        );
    }

    private JSONArray createEventArray()
            throws JSONException {

        JSONArray array = new JSONArray();

        array.put(createFallEvent());
        array.put(createRestrictedEvent());

        return array;
    }

    // ========================================
    // MonitoringEvent 테스트
    // ========================================

    // M01. 제한구역 침입 이벤트 파싱
    @Test
    public void restrictedEntryEvent_parsesAllFields()
            throws JSONException {

        MonitoringEvent event =
                MonitoringEvent.fromJson(
                        createRestrictedEvent()
                );

        assertEquals(1L, event.id);

        assertEquals(
                RESTRICTED_EVENT_ID,
                event.eventId
        );

        assertEquals(
                "RESTRICTED_ENTRY",
                event.eventType
        );

        assertEquals(
                "2026-12-07T03:46:20+09:00",
                event.occurredAt
        );

        assertEquals(
                "Monitoring test event",
                event.description
        );

        assertEquals(
                "http://10.0.2.2:8000/api/events/1/image/",
                event.imageUrl
        );

        assertEquals(
                "CONFIRMED",
                event.status
        );

        assertEquals(
                "2026-12-07T04:11:36+09:00",
                event.acknowledgedAt
        );

        assertEquals(
                "2026-12-07T03:46:21+09:00",
                event.createdAt
        );
    }

    // M02. 쓰러짐 의심 이벤트 파싱
    @Test
    public void fallSuspectedEvent_parsesAllFields()
            throws JSONException {

        MonitoringEvent event =
                MonitoringEvent.fromJson(
                        createFallEvent()
                );

        assertEquals(2L, event.id);

        assertEquals(
                FALL_EVENT_ID,
                event.eventId
        );

        assertEquals(
                "FALL_SUSPECTED",
                event.eventType
        );

        assertEquals(
                "UNCONFIRMED",
                event.status
        );

        assertEquals(
                "2026-12-07T03:46:20+09:00",
                event.occurredAt
        );

        assertEquals(
                "Monitoring test event",
                event.description
        );

        assertEquals(
                "http://10.0.2.2:8000/api/events/2/image/",
                event.imageUrl
        );

        assertEquals(
                "2026-12-07T03:46:21+09:00",
                event.createdAt
        );

        assertNull(event.acknowledgedAt);
    }

    // M03. 미확인 이벤트 null 처리
    @Test
    public void unconfirmedEvent_acknowledgedAtIsNull()
            throws JSONException {

        MonitoringEvent event =
                MonitoringEvent.fromJson(
                        createFallEvent()
                );

        assertNull(event.acknowledgedAt);
    }

    // M04. 확인 완료 상태 판단
    @Test
    public void confirmedEvent_returnsTrue()
            throws JSONException {

        MonitoringEvent event =
                MonitoringEvent.fromJson(
                        createRestrictedEvent()
                );

        assertTrue(event.isConfirmed());
    }

    // M05. 미확인 상태 판단
    @Test
    public void unconfirmedEvent_returnsFalse()
            throws JSONException {

        MonitoringEvent event =
                MonitoringEvent.fromJson(
                        createFallEvent()
                );

        assertFalse(event.isConfirmed());
    }

    // M06. 이벤트 유형 한국어 변환
    @Test
    public void eventType_returnsKoreanLabel()
            throws JSONException {

        MonitoringEvent restricted =
                MonitoringEvent.fromJson(
                        createRestrictedEvent()
                );

        MonitoringEvent fall =
                MonitoringEvent.fromJson(
                        createFallEvent()
                );

        assertEquals(
                "제한구역 침입 감지",
                restricted.getEventTypeLabel()
        );

        assertEquals(
                "쓰러짐 의심 감지",
                fall.getEventTypeLabel()
        );
    }

    // M07. 상태 한국어 변환
    @Test
    public void status_returnsKoreanLabel()
            throws JSONException {

        MonitoringEvent confirmed =
                MonitoringEvent.fromJson(
                        createRestrictedEvent()
                );

        MonitoringEvent unconfirmed =
                MonitoringEvent.fromJson(
                        createFallEvent()
                );

        assertEquals(
                "확인 완료",
                confirmed.getStatusLabel()
        );

        assertEquals(
                "미확인",
                unconfirmed.getStatusLabel()
        );
    }

    // M08. 알 수 없는 이벤트 및 상태
    @Test
    public void unknownValues_returnDefaultLabels()
            throws JSONException {

        JSONObject json = createEvent(
                3,
                "00000000-0000-0000-0000-000000000003",
                "UNKNOWN_EVENT",
                "UNKNOWN_STATUS"
        );

        MonitoringEvent event =
                MonitoringEvent.fromJson(json);

        assertEquals(
                "알 수 없는 이벤트",
                event.getEventTypeLabel()
        );

        assertEquals(
                "알 수 없는 상태",
                event.getStatusLabel()
        );

        assertFalse(event.isConfirmed());
    }

    // M09. 이벤트 JSON 배열 파싱
    @Test
    public void eventArray_parsesEventList()
            throws JSONException {

        List<MonitoringEvent> events =
                MonitoringEvent.fromJsonArray(
                        createEventArray()
                );

        assertEquals(2, events.size());

        assertEquals(2L, events.get(0).id);

        assertEquals(1L, events.get(1).id);

        assertEquals(
                "FALL_SUSPECTED",
                events.get(0).eventType
        );

        assertEquals(
                "RESTRICTED_ENTRY",
                events.get(1).eventType
        );
    }

    // ========================================
    // DashboardResponse 테스트
    // ========================================

    // M10. 대시보드 데이터 파싱
    @Test
    public void dashboard_parsesSummaryAndRecentEvents()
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

        DashboardResponse dashboard =
                DashboardResponse.fromJson(json);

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

        assertEquals(
                FALL_EVENT_ID,
                dashboard.recentEvents.get(0).eventId
        );

        assertEquals(
                RESTRICTED_EVENT_ID,
                dashboard.recentEvents.get(1).eventId
        );
    }

    // M11. 빈 대시보드 데이터 처리
    @Test
    public void emptyDashboard_parsesZeroCounts()
            throws JSONException {

        JSONObject json = new JSONObject();

        json.put("date", "2026-12-07");
        json.put("total_count", 0);
        json.put("unconfirmed_count", 0);
        json.put("confirmed_count", 0);

        json.put(
                "recent_events",
                new JSONArray()
        );

        DashboardResponse dashboard =
                DashboardResponse.fromJson(json);

        assertEquals(0, dashboard.totalCount);
        assertEquals(0, dashboard.unconfirmedCount);
        assertEquals(0, dashboard.confirmedCount);

        assertTrue(
                dashboard.recentEvents.isEmpty()
        );
    }

    // ========================================
    // EventListResponse 테스트
    // ========================================

    // M12. 이벤트 목록 데이터 파싱
    @Test
    public void eventList_parsesCountAndResults()
            throws JSONException {

        JSONObject json = new JSONObject();

        json.put("count", 2);
        json.put("next", JSONObject.NULL);
        json.put("previous", JSONObject.NULL);
        json.put("results", createEventArray());

        EventListResponse response =
                EventListResponse.fromJson(json);

        assertEquals(2, response.count);

        assertEquals(
                2,
                response.results.size()
        );

        assertNull(response.next);
        assertNull(response.previous);

        assertFalse(response.hasNextPage());

        assertFalse(response.hasPreviousPage());
    }

    // M13. 페이지네이션 처리
    @Test
    public void pagination_detectsPreviousAndNext()
            throws JSONException {

        JSONObject json = new JSONObject();

        json.put("count", 25);

        String nextUrl =
                "http://10.0.2.2:8000/api/events/?page=3";

        String previousUrl =
                "http://10.0.2.2:8000/api/events/?page=1";

        json.put("next", nextUrl);

        json.put("previous", previousUrl);

        json.put("results", createEventArray());

        EventListResponse response =
                EventListResponse.fromJson(json);

        assertEquals(25, response.count);

        assertEquals(nextUrl, response.next);

        assertEquals(previousUrl, response.previous);

        assertTrue(response.hasNextPage());

        assertTrue(response.hasPreviousPage());

        // 첫 페이지
        json.put("previous", JSONObject.NULL);

        EventListResponse firstPage =
                EventListResponse.fromJson(json);

        assertFalse(firstPage.hasPreviousPage());
        assertTrue(firstPage.hasNextPage());

        // 마지막 페이지
        json.put("next", JSONObject.NULL);
        json.put("previous", previousUrl);

        EventListResponse lastPage =
                EventListResponse.fromJson(json);

        assertFalse(lastPage.hasNextPage());
        assertTrue(lastPage.hasPreviousPage());
    }

    // M14. 빈 이벤트 목록 처리
    @Test
    public void emptyEventList_parsesEmptyResults()
            throws JSONException {

        JSONObject json = new JSONObject();

        json.put("count", 0);
        json.put("next", JSONObject.NULL);
        json.put("previous", JSONObject.NULL);
        json.put("results", new JSONArray());

        EventListResponse response =
                EventListResponse.fromJson(json);

        assertEquals(0, response.count);

        assertTrue(response.results.isEmpty());

        assertFalse(response.hasNextPage());

        assertFalse(response.hasPreviousPage());
    }

    // M15. 필수 JSON 필드 누락
    @Test(expected = JSONException.class)
    public void missingRequiredField_throwsJSONException()
            throws JSONException {

        JSONObject json = createRestrictedEvent();

        json.remove("event_id");

        MonitoringEvent.fromJson(json);
    }
}
