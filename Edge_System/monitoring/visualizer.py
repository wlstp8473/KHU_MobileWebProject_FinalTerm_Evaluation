import cv2
import numpy as np

STATUS_PANEL_ALPHA = 0.2

def draw_status_panel(frame, x1, y1, x2, y2):
    """Draw a semi-transparent black status panel."""

    height, width = frame.shape[:2]

    x1 = max(0, x1)
    y1 = max(0, y1)
    x2 = min(width, x2 + 1)
    y2 = min(height, y2 + 1)

    if x1 >= x2 or y1 >= y2:
        return

    region = frame[y1:y2, x1:x2]

    black_panel = np.zeros_like(region)

    cv2.addWeighted(
        black_panel,
        STATUS_PANEL_ALPHA,
        region,
        1.0 - STATUS_PANEL_ALPHA,
        0,
        dst=region
    )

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
    draw_status_panel(
        output,
        10,
        10,
        850,
        310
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
            f"Frame: {frame_index}/{total_frames if total_frames is not None else 'LIVE'}"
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

#시각화 기능 추가
FALL_STATE_COLORS = {
    "NORMAL": (0, 255, 0),
    "FALL_CANDIDATE": (0, 255, 255),
    "UNKNOWN": (180, 180, 180),
    "FALL_SUSPECTED": (0, 0, 255)
}

POSE_CONNECTIONS = [
    (11, 12),
    (11, 13), (13, 15),
    (12, 14), (14, 16),
    (11, 23), (12, 24),
    (23, 24),
    (23, 25), (25, 27),
    (24, 26), (26, 28)
]


def draw_fall_monitoring_frame(
    frame,
    pose_result,
    features,
    fall_state,
    reason,
    candidate_duration,
    event_count,
    event_created
):

    import math

    height, width = frame.shape[:2]

    color = FALL_STATE_COLORS[fall_state]

    # 1. Draw pose skeleton
    if pose_result.pose_landmarks:

        landmarks = pose_result.pose_landmarks[0]

        points = []

        for p in landmarks:

            visible = (
                p.visibility is not None
                and p.visibility >= 0.5
                and math.isfinite(p.x)
                and math.isfinite(p.y)
            )

            points.append(
                (
                    int(p.x * width),
                    int(p.y * height)
                )
                if visible else None
            )

        for a, b in POSE_CONNECTIONS:

            if (
                points[a] is not None
                and points[b] is not None
            ):

                cv2.line(
                    frame,
                    points[a],
                    points[b],
                    (255, 255, 0),
                    3
                )

        for point in points:

            if point is not None:

                cv2.circle(
                    frame,
                    point,
                    5,
                    (0, 0, 255),
                    -1
                )

    # 2. F2 status panel
    panel_x = width - 850

    draw_status_panel(
        frame,
        panel_x,
        10,
        width - 10,
        310
    )

    lines = [
        (
            "5604 | F2 Fall Monitoring",
            (255, 255, 255)
        ),
        (
            f"Fall State: {fall_state}",
            color
        ),
        (
            f"Reason: {reason}",
            color
        ),
        (
            f"Torso 3D: {features['torso_3d']:.2f} deg"
            f" | Ratio: {features['aspect_ratio']:.3f}",
            (255, 255, 255)
        ),
        (
            f"Hip L/R: {features['left_hip']:.1f}"
            f" / {features['right_hip']:.1f}",
            (255, 255, 255)
        ),
        (
            f"Knee L/R: {features['left_knee']:.1f}"
            f" / {features['right_knee']:.1f}",
            (255, 255, 255)
        ),
        (
            f"Duration: {candidate_duration:.2f}s"
            f" | Events: {event_count}",
            (255, 255, 255)
        )
    ]

    for index, (line, text_color) in enumerate(lines):

        cv2.putText(
            frame,
            line,
            (panel_x + 15, 43 + index * 41),
            cv2.FONT_HERSHEY_SIMPLEX,
            0.8,
            text_color,
            2
        )

    # 3. Fall suspected warning border
    if fall_state == "FALL_SUSPECTED":

        cv2.rectangle(
            frame,
            (0, 0),
            (width - 1, height - 1),
            (0, 0, 255),
            5
        )

    # 4. New event notification
    if event_created:

        cv2.rectangle(
            frame,
            (panel_x, 325),
            (width - 10, 385),
            (0, 0, 255),
            -1
        )

        cv2.putText(
            frame,
            "EVENT: FALL_SUSPECTED",
            (panel_x + 15, 367),
            cv2.FONT_HERSHEY_SIMPLEX,
            1.1,
            (255, 255, 255),
            3
        )

    return frame
