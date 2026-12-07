package com.example.photoviewer.monitoring.util;

import com.example.photoviewer.R;
import com.example.photoviewer.monitoring.model.MonitoringEvent;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class MonitoringDescriptionFormatterTest {

    @Test
    public void restrictedEntry_returnsKoreanDescription() {

        assertEquals(
                R.string.monitoring_description_restricted_entry,
                MonitoringDescriptionFormatter.resolveResId(
                        MonitoringEvent.TYPE_RESTRICTED_ENTRY,
                        "Restricted area entry detected"
                )
        );
    }

    @Test
    public void conditionA_returnsCorrectDescription() {

        assertEquals(
                R.string.monitoring_description_fall_a,
                MonitoringDescriptionFormatter.resolveResId(
                        MonitoringEvent.TYPE_FALL_SUSPECTED,
                        "Suspected fall: Condition A"
                )
        );
    }

    @Test
    public void conditionB_returnsCorrectDescription() {

        assertEquals(
                R.string.monitoring_description_fall_b,
                MonitoringDescriptionFormatter.resolveResId(
                        MonitoringEvent.TYPE_FALL_SUSPECTED,
                        "Suspected fall: Condition B"
                )
        );
    }

    @Test
    public void conditionAB_returnsCorrectDescription() {

        assertEquals(
                R.string.monitoring_description_fall_ab,
                MonitoringDescriptionFormatter.resolveResId(
                        MonitoringEvent.TYPE_FALL_SUSPECTED,
                        "Suspected fall: Condition A + B"
                )
        );
    }

    @Test
    public void hysteresis_returnsCorrectDescription() {

        assertEquals(
                R.string.monitoring_description_fall_a_hysteresis,
                MonitoringDescriptionFormatter.resolveResId(
                        MonitoringEvent.TYPE_FALL_SUSPECTED,
                        "Suspected fall: Condition A (Hysteresis)"
                )
        );
    }

    @Test
    public void unknownCondition_preservesOriginalDescription() {

        assertEquals(
                0,
                MonitoringDescriptionFormatter.resolveResId(
                        MonitoringEvent.TYPE_FALL_SUSPECTED,
                        "Suspected fall: Unknown condition"
                )
        );
    }

    @Test
    public void unknownEventType_preservesOriginalDescription() {

        assertEquals(
                0,
                MonitoringDescriptionFormatter.resolveResId(
                        "UNKNOWN",
                        "Original event description"
                )
        );
    }

    @Test
    public void nullDescription_returnsEmptyDescriptionResource() {

        assertEquals(
                R.string.monitoring_event_detail_no_description,
                MonitoringDescriptionFormatter.resolveResId(
                        MonitoringEvent.TYPE_FALL_SUSPECTED,
                        null
                )
        );
    }

    @Test
    public void blankDescription_returnsEmptyDescriptionResource() {

        assertEquals(
                R.string.monitoring_event_detail_no_description,
                MonitoringDescriptionFormatter.resolveResId(
                        MonitoringEvent.TYPE_FALL_SUSPECTED,
                        "   "
                )
        );
    }

    @Test
    public void surroundingWhitespace_isIgnored() {

        assertEquals(
                R.string.monitoring_description_fall_b,
                MonitoringDescriptionFormatter.resolveResId(
                        MonitoringEvent.TYPE_FALL_SUSPECTED,
                        "  Suspected fall: Condition B  "
                )
        );
    }
}
