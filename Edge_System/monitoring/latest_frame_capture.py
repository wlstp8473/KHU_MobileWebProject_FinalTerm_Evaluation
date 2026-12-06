
import threading
import time
from dataclasses import dataclass

import cv2
import numpy as np


@dataclass(frozen=True)
class CapturedFrame:

    sequence: int
    timestamp: float
    frame: np.ndarray


class LatestFrameCapture:

    def __init__(
        self,
        camera_index=0,
        width=1920,
        height=1080,
        backend=cv2.CAP_DSHOW
    ):

        self.width = width
        self.height = height

        self.condition = threading.Condition()
        self.stop_event = threading.Event()

        self.latest_frame = None
        self.sequence = 0
        self.error = None
        self.thread = None
        self.closed = False

        self.cap = cv2.VideoCapture(
            camera_index,
            backend
        )

        try:

            if not self.cap.isOpened():
                raise RuntimeError(
                    "Cannot open camera"
                )

            self.cap.set(
                cv2.CAP_PROP_FRAME_WIDTH,
                width
            )

            self.cap.set(
                cv2.CAP_PROP_FRAME_HEIGHT,
                height
            )

        except BaseException:

            self.cap.release()
            raise

    def start(self):

        if self.closed:
            raise RuntimeError("Capture is closed")

        if self.thread is not None:
            raise RuntimeError("Capture already started")

        self.thread = threading.Thread(
            target=self._capture_loop,
            name="LatestFrameCapture",
            daemon=True
        )

        self.thread.start()

        return self

    def _capture_loop(self):

        try:

            while not self.stop_event.is_set():

                ret, frame = self.cap.read()

                timestamp = time.monotonic()

                if self.stop_event.is_set():
                    break

                if not ret:
                    raise RuntimeError(
                        "Camera read failed"
                    )

                height, width = frame.shape[:2]

                if (
                    width != self.width
                    or height != self.height
                ):

                    raise RuntimeError(
                        "Camera resolution mismatch: "
                        f"{width}x{height}"
                    )

                with self.condition:

                    self.sequence += 1

                    self.latest_frame = CapturedFrame(
                        sequence=self.sequence,
                        timestamp=timestamp,
                        frame=frame
                    )

                    self.condition.notify_all()

        except Exception as exc:

            with self.condition:

                self.error = exc
                self.condition.notify_all()

        finally:

            self.cap.release()

            with self.condition:

                self.stop_event.set()
                self.condition.notify_all()

    def read_latest(
        self,
        after_sequence=0,
        timeout=2.0
    ):

        if self.thread is None:
            raise RuntimeError(
                "Capture has not been started"
            )

        with self.condition:

            ready = self.condition.wait_for(
                lambda: (
                    self.error is not None
                    or self.stop_event.is_set()
                    or (
                        self.latest_frame is not None
                        and self.latest_frame.sequence
                        > after_sequence
                    )
                ),
                timeout=timeout
            )

            if self.error is not None:

                raise RuntimeError(
                    "Camera capture failed"
                ) from self.error

            if self.stop_event.is_set():
                return None

            if not ready:
                return None

            return self.latest_frame

    @property
    def captured_count(self):

        with self.condition:

            return self.sequence

    def close(self):

        if self.closed:
            return

        self.stop_event.set()

        with self.condition:

            self.condition.notify_all()

        if self.thread is not None:

            self.thread.join(timeout=3.0)

            if self.thread.is_alive():

                raise RuntimeError(
                    "Camera capture thread did not stop"
                )

        else:

            self.cap.release()

        self.closed = True

    def __enter__(self):

        return self.start()

    def __exit__(
        self,
        exc_type,
        exc_value,
        traceback
    ):

        self.close()
