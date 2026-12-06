
import cv2


STATE_COLORS = {
    "OUTSIDE": (0, 255, 0),
    "INSIDE": (0, 0, 255),
    "UNKNOWN": (0, 255, 255)
}


def draw_monitoring_frame(
    frame,
    polygon_pixels,
    roi_result,
    frame_index,
    total_frames,
    timestamp,
    event_count,
    event_created,
    confirmed_state="UNKNOWN",
    candidate_state=None,
    candidate_elapsed=0.0
):

    output = frame.copy()

    height, width = output.shape[:2]

    state = roi_result.state

    color = STATE_COLORS[state]

    confirmed_color = STATE_COLORS[
        confirmed_state
    ]

    # 1. ROI transparent overlay
    overlay = output.copy()

    cv2.fillPoly(
        overlay,
        [polygon_pixels],
        (0, 0, 255)
    )

    output = cv2.addWeighted(
        overlay, 0.20,
        output, 0.80,
        0
    )

    # 2. ROI boundary
    cv2.polylines(
        output,
        [polygon_pixels],
        True,
        (0, 0, 255),
        3
    )

    # 3. Person bounding box
    if roi_result.bbox is not None:

        x1, y1, x2, y2 = map(
            int,
            roi_result.bbox
        )

        x1 = max(0, min(width - 1, x1))
        x2 = max(0, min(width - 1, x2))
        y1 = max(0, min(height - 1, y1))
        y2 = max(0, min(height - 1, y2))

        cv2.rectangle(
            output,
            (x1, y1),
            (x2, y2),
            color,
            3
        )

        cv2.putText(
            output,
            f"person {roi_result.confidence:.2f}",
            (x1, max(30, y1 - 10)),
            cv2.FONT_HERSHEY_SIMPLEX,
            0.9,
            color,
            2
        )

    # 4. Valid bottom-center point
    if roi_result.bottom_point is not None:

        bx, by = map(
            int,
            roi_result.bottom_point
        )

        bx = max(0, min(width - 1, bx))
        by = max(0, min(height - 1, by))

        cv2.circle(
            output,
            (bx, by),
            9,
            (0, 255, 255),
            -1
        )

    # 5. Additional ROI information
    aspect_ratio_text = (
        f"{roi_result.aspect_ratio:.3f}"
        if roi_result.aspect_ratio is not None
        else "N/A"
    )

    candidate_text = (
        f"{candidate_state} ({candidate_elapsed:.2f}s)"
        if candidate_state is not None
        else "-"
    )

    reason = roi_result.reason or "-"

    # 6. Monitoring status panel
    cv2.rectangle(
        output,
        (10, 10),
        (850, 310),
        (0, 0, 0),
        -1
    )

    lines = [
        (
            "5604 | F1 Restricted Entry Monitoring",
            (255, 255, 255)
        ),
        (
            f"Raw ROI State: {state}",
            color
        ),
        (
            f"Confirmed State: {confirmed_state}",
            confirmed_color
        ),
        (
            f"Candidate: {candidate_text}",
            (255, 255, 255)
        ),
        (
            f"Ratio: {aspect_ratio_text} | {reason}",
            color
        ),
        (
            f"Frame: {frame_index}/{total_frames}"
            f" | Time: {timestamp:.2f}s",
            (255, 255, 255)
        ),
        (
            f"Persons: {roi_result.person_count}"
            f" | Total Events: {event_count}",
            (255, 255, 255)
        )
    ]

    for index, (line, text_color) in enumerate(lines):

        cv2.putText(
            output,
            line,
            (25, 43 + index * 41),
            cv2.FONT_HERSHEY_SIMPLEX,
            0.85,
            text_color,
            2
        )

    # 7. Event notification
    if event_created:

        cv2.rectangle(
            output,
            (10, 325),
            (850, 385),
            (0, 0, 255),
            -1
        )

        cv2.putText(
            output,
            "EVENT: RESTRICTED_ENTRY",
            (25, 367),
            cv2.FONT_HERSHEY_SIMPLEX,
            1.1,
            (255, 255, 255),
            3
        )

    return output
