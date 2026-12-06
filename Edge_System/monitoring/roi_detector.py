
import json
from dataclasses import dataclass
from pathlib import Path
from typing import TYPE_CHECKING

import cv2
import numpy as np

if TYPE_CHECKING:
    from monitoring.person_detector import PersonDetection


@dataclass(frozen=True)
class ROIResult:

    state: str
    person_count: int

    bbox: tuple[float, float, float, float] | None = None
    confidence: float | None = None

    bottom_point: tuple[float, float] | None = None
    bottom_normalized: tuple[float, float] | None = None

    aspect_ratio: float | None = None
    reason: str = ""


class ROIDetector:

    def __init__(
        self,
        config_path,
        max_aspect_ratio=1.0
    ):

        config_path = Path(config_path)

        if not config_path.is_file():
            raise FileNotFoundError(
                f"ROI config not found: {config_path}"
            )

        with config_path.open(
            "r", encoding="utf-8-sig"
        ) as f:
            config = json.load(f)

        self.roi_name = config["roi_name"]

        self.image_width = int(config["image_width"])
        self.image_height = int(config["image_height"])

        if self.image_width <= 0 or self.image_height <= 0:
            raise ValueError("Invalid ROI image size")

        self.max_aspect_ratio = float(max_aspect_ratio)

        if (
            not np.isfinite(self.max_aspect_ratio)
            or self.max_aspect_ratio <= 0
        ):
            raise ValueError("Invalid aspect ratio threshold")

        self.polygon_normalized = np.array(
            config["polygon_normalized"],
            dtype=np.float32
        )

        polygon = self.polygon_normalized

        if (
            polygon.ndim != 2
            or polygon.shape[1] != 2
            or len(polygon) < 3
        ):
            raise ValueError("Invalid ROI polygon shape")

        if not np.isfinite(polygon).all():
            raise ValueError("Invalid ROI polygon values")

        if np.any(polygon < 0) or np.any(polygon > 1):
            raise ValueError(
                "ROI coordinates must be normalized"
            )

        if cv2.contourArea(polygon) <= 0:
            raise ValueError("ROI polygon has no area")

    def validate_frame_size(self, width, height):

        if width <= 0 or height <= 0:
            raise ValueError("Invalid frame size")

        if (
            width != self.image_width
            or height != self.image_height
        ):
            raise ValueError(
                "ROI and frame resolution mismatch: "
                f"expected {self.image_width}x"
                f"{self.image_height}, "
                f"received {width}x{height}"
            )

    def get_polygon_pixels(self, width, height):

        self.validate_frame_size(width, height)

        polygon = np.round(
            self.polygon_normalized * [width, height]
        ).astype(np.int32)

        polygon[:, 0] = np.clip(
            polygon[:, 0], 0, width - 1
        )

        polygon[:, 1] = np.clip(
            polygon[:, 1], 0, height - 1
        )

        return polygon

    def evaluate(
        self,
        detections: list["PersonDetection"],
        width: int,
        height: int
    ) -> ROIResult:

        self.validate_frame_size(width, height)

        # 1. No person detected
        if not detections:

            return ROIResult(
                state="UNKNOWN",
                person_count=0,
                reason="NO_PERSON"
            )

        # 2. Select highest-confidence person
        person = max(
            detections,
            key=lambda item: item.confidence
        )

        x1, y1, x2, y2 = person.bbox

        if not (
            0 <= x1 < x2 <= width
            and 0 <= y1 < y2 <= height
        ):
            raise ValueError("Invalid person bounding box")

        # 3. Calculate bounding box aspect ratio
        bbox_width = x2 - x1
        bbox_height = y2 - y1

        aspect_ratio = bbox_width / bbox_height

        # 4. Reject unreliable bottom-center position
        if aspect_ratio >= self.max_aspect_ratio:

            return ROIResult(
                state="UNKNOWN",
                person_count=len(detections),
                bbox=person.bbox,
                confidence=person.confidence,
                aspect_ratio=aspect_ratio,
                reason="WIDE_BBOX"
            )

        # 5. Calculate bottom-center point
        bottom_x = (x1 + x2) / 2
        bottom_y = y2

        normalized_x = bottom_x / width
        normalized_y = bottom_y / height

        # 6. Classify ROI state
        result = cv2.pointPolygonTest(
            self.polygon_normalized,
            (
                float(normalized_x),
                float(normalized_y)
            ),
            False
        )

        state = (
            "INSIDE" if result >= 0
            else "OUTSIDE"
        )

        return ROIResult(
            state=state,
            person_count=len(detections),
            bbox=person.bbox,
            confidence=person.confidence,
            bottom_point=(bottom_x, bottom_y),
            bottom_normalized=(
                normalized_x,
                normalized_y
            ),
            aspect_ratio=aspect_ratio,
            reason="VALID_POSITION"
        )
