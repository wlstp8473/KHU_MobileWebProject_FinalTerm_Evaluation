
import math
from pathlib import Path

import cv2
import mediapipe as mp

from mediapipe.tasks import python as mp_python
from mediapipe.tasks.python import vision


class PoseDetector:
    """
    MediaPipe Pose Landmarker in VIDEO mode.
    """

    def __init__(self, weights):

        weights = Path(weights)

        if not weights.is_file():

            raise FileNotFoundError(
                f"Pose model not found: {weights}"
            )

        options = vision.PoseLandmarkerOptions(

            base_options=mp_python.BaseOptions(
                model_asset_path=str(weights)
            ),

            running_mode=vision.RunningMode.VIDEO,

            num_poses=1,

            min_pose_detection_confidence=0.5,

            min_pose_presence_confidence=0.5,

            min_tracking_confidence=0.5
        )

        self.landmarker = (
            vision.PoseLandmarker.create_from_options(
                options
            )
        )

        self.last_timestamp_ms = -1
        self.last_time = None

    def detect(self, frame, timestamp):

        if self.landmarker is None:
            raise RuntimeError("PoseDetector is closed")

        timestamp = float(timestamp)

        if not math.isfinite(timestamp) or timestamp < 0:
            raise ValueError("Invalid timestamp")

        if (
            self.last_time is not None
            and timestamp <= self.last_time
        ):

            raise ValueError(
                "Timestamp must be strictly increasing"
            )

        # Convert seconds to milliseconds
        timestamp_ms = max(
            self.last_timestamp_ms + 1,
            int(timestamp * 1000)
        )

        # BGR -> RGB
        rgb = cv2.cvtColor(
            frame,
            cv2.COLOR_BGR2RGB
        )

        mp_image = mp.Image(
            image_format=mp.ImageFormat.SRGB,
            data=rgb
        )

        result = self.landmarker.detect_for_video(
            mp_image,
            timestamp_ms
        )

        self.last_timestamp_ms = timestamp_ms
        self.last_time = timestamp

        return result

    def close(self):

        if self.landmarker is not None:

            self.landmarker.close()
            self.landmarker = None

    def __enter__(self):

        return self

    def __exit__(
        self,
        exc_type,
        exc_value,
        traceback
    ):

        self.close()
