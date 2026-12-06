
import os
import time
from pathlib import Path

import cv2
import numpy as np
import torch
import mediapipe as mp

from models.common import DetectMultiBackend
from utils.augmentations import letterbox
from utils.general import non_max_suppression
from utils.torch_utils import select_device

from mediapipe.tasks import python as mp_python
from mediapipe.tasks.python import vision


# ==========================================
# 1. Test configuration
# ==========================================

ROOT = Path(__file__).resolve().parent

YOLO_WEIGHT = ROOT / "weights" / "yolov5s.pt"
POSE_WEIGHT = ROOT / "weights" / "pose_landmarker_full.task"

VIDEO_PATH = os.environ.get("TEST_VIDEO")

IMAGE_SIZE = 640
CONF_THRESHOLD = 0.25
IOU_THRESHOLD = 0.45

WARMUP_FRAMES = 10

if not VIDEO_PATH or not Path(VIDEO_PATH).is_file():
    raise FileNotFoundError("Check TEST_VIDEO environment variable")


# ==========================================
# 2. YOLOv5 inference
# ==========================================

@torch.inference_mode()
def detect_person(model, frame, device):

    # Resize while preserving aspect ratio
    image = letterbox(
        frame,
        IMAGE_SIZE,
        stride=int(model.stride),
        auto=True
    )[0]

    # BGR -> RGB, HWC -> CHW
    image = image.transpose((2, 0, 1))[::-1]
    image = np.ascontiguousarray(image)

    tensor = torch.from_numpy(image).to(device)
    tensor = tensor.float() / 255.0

    if tensor.ndim == 3:
        tensor = tensor.unsqueeze(0)

    # Model inference
    predictions = model(tensor)

    # Keep person class only
    detections = non_max_suppression(
        predictions,
        conf_thres=CONF_THRESHOLD,
        iou_thres=IOU_THRESHOLD,
        classes=[0],
        max_det=100
    )

    return len(detections[0])


# ==========================================
# 3. MediaPipe inference
# ==========================================

def detect_pose(landmarker, frame, timestamp_ms):

    rgb = cv2.cvtColor(frame, cv2.COLOR_BGR2RGB)

    mp_image = mp.Image(
        image_format=mp.ImageFormat.SRGB,
        data=rgb
    )

    result = landmarker.detect_for_video(
        mp_image,
        timestamp_ms
    )

    if result.pose_landmarks:
        return len(result.pose_landmarks[0])

    return 0


# ==========================================
# 4. Performance statistics
# ==========================================

def print_stats(name, values):

    if not values:
        print(f"{name}: No measured samples")
        return

    values = np.asarray(values, dtype=np.float64)

    print(
        f"{name}: "
        f"mean={np.mean(values):.2f} ms, "
        f"median={np.median(values):.2f} ms, "
        f"P95={np.percentile(values, 95):.2f} ms, "
        f"max={np.max(values):.2f} ms"
    )


# ==========================================
# 5. Main benchmark
# ==========================================

def main():

    device = select_device("cpu")

    model = DetectMultiBackend(
        weights=str(YOLO_WEIGHT),
        device=device,
        fp16=False
    )

    options = vision.PoseLandmarkerOptions(
        base_options=mp_python.BaseOptions(
            model_asset_path=str(POSE_WEIGHT)
        ),
        running_mode=vision.RunningMode.VIDEO,
        num_poses=1,
        min_pose_detection_confidence=0.5,
        min_pose_presence_confidence=0.5,
        min_tracking_confidence=0.5
    )

    cap = cv2.VideoCapture(VIDEO_PATH)

    if not cap.isOpened():
        raise RuntimeError("Failed to open test video")

    source_fps = cap.get(cv2.CAP_PROP_FPS)
    expected_frames = int(
        cap.get(cv2.CAP_PROP_FRAME_COUNT)
    )

    if not np.isfinite(source_fps) or source_fps <= 0:
        cap.release()
        raise RuntimeError("Invalid source FPS")

    print("\n===== Benchmark Configuration =====")
    print("Video:", VIDEO_PATH)
    print("Source FPS:", source_fps)
    print("Expected frames:", expected_frames)
    print("YOLO image size:", IMAGE_SIZE)
    print("Warmup frames:", WARMUP_FRAMES)
    print("Torch CPU threads:", torch.get_num_threads())

    frame_count = 0
    person_frames = 0
    pose_frames = 0
    valid_landmark_frames = 0

    yolo_times = []
    pose_times = []
    total_times = []
    frame_gaps = []

    previous_start = None
    last_timestamp_ms = -1

    try:
        with vision.PoseLandmarker.create_from_options(
            options
        ) as landmarker:

            while True:

                frame_start = time.perf_counter()

                ret, frame = cap.read()

                if not ret:
                    break

                frame_count += 1

                # Video timeline, not CPU processing time
                timestamp_ms = int(
                    (frame_count - 1) * 1000 / source_fps
                )

                timestamp_ms = max(
                    timestamp_ms,
                    last_timestamp_ms + 1
                )

                last_timestamp_ms = timestamp_ms

                # ------------------------------
                # YOLOv5
                # ------------------------------
                yolo_start = time.perf_counter()

                person_count = detect_person(
                    model,
                    frame,
                    device
                )

                yolo_end = time.perf_counter()

                # ------------------------------
                # MediaPipe
                # ------------------------------
                landmark_count = detect_pose(
                    landmarker,
                    frame,
                    timestamp_ms
                )

                pose_end = time.perf_counter()

                # Detection statistics
                if person_count > 0:
                    person_frames += 1

                if landmark_count > 0:
                    pose_frames += 1

                if landmark_count == 33:
                    valid_landmark_frames += 1

                # Exclude initial warmup frames
                if frame_count > WARMUP_FRAMES:

                    yolo_times.append(
                        (yolo_end - yolo_start) * 1000
                    )

                    pose_times.append(
                        (pose_end - yolo_end) * 1000
                    )

                    total_times.append(
                        (pose_end - frame_start) * 1000
                    )

                    if previous_start is not None:
                        frame_gaps.append(
                            (frame_start - previous_start)
                            * 1000
                        )

                    previous_start = frame_start

                if frame_count % 100 == 0:
                    print(
                        f"Processed: {frame_count}/"
                        f"{expected_frames} | "
                        f"person={person_count} | "
                        f"landmarks={landmark_count}"
                    )

    finally:
        cap.release()

    if frame_count == 0 or not total_times:
        raise RuntimeError("Not enough processed frames")

    mean_total = float(np.mean(total_times))
    estimated_fps = 1000.0 / mean_total

    actual_fps = (
        1000.0 / np.mean(frame_gaps)
        if frame_gaps else 0.0
    )

    slow_frames = sum(
        value > 500 for value in total_times
    )

    slow_gaps = sum(
        value > 500 for value in frame_gaps
    )

    print("\n===== Detection Results =====")
    print("Expected frames:", expected_frames)
    print("Processed frames:", frame_count)
    print("Measured frames:", len(total_times))
    print("Person detected frames:", person_frames)
    print("Pose detected frames:", pose_frames)
    print("33-landmark frames:", valid_landmark_frames)

    print(
        f"Person detection rate: "
        f"{person_frames / frame_count * 100:.2f}%"
    )

    print(
        f"Pose detection rate: "
        f"{pose_frames / frame_count * 100:.2f}%"
    )

    print("\n===== Performance Results =====")

    print_stats("YOLOv5", yolo_times)
    print_stats("MediaPipe", pose_times)
    print_stats("Total processing", total_times)
    print_stats("Frame gap", frame_gaps)

    print(f"Processing FPS: {estimated_fps:.2f}")
    print(f"Loop FPS: {actual_fps:.2f}")

    print("Frames over 500 ms:", slow_frames)
    print("Frame gaps over 500 ms:", slow_gaps)

    print("\nBenchmark completed")


if __name__ == "__main__":
    main()
