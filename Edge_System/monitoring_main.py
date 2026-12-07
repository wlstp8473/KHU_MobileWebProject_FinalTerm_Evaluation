import argparse
import csv
import os
import time
from collections import Counter
from contextlib import ExitStack
from pathlib import Path
from uuid import uuid4

import cv2
import numpy as np
import torch

from monitoring.person_detector import PersonDetector
from monitoring.roi_detector import ROIDetector
from monitoring.roi_event_tracker import ROIEventTracker
from monitoring.visualizer import (
    draw_monitoring_frame,
    draw_fall_monitoring_frame
)
from monitoring.pose_detector import PoseDetector
from monitoring.pose_features import extract_features
from monitoring.pose_classifier import PoseClassifier
from monitoring.fall_state_tracker import FallStateTracker
from monitoring.event_manager import EventManager
from monitoring.event_uploader import EventUploader
from monitoring.latest_frame_capture import LatestFrameCapture


ROOT = Path(__file__).resolve().parent


def parse_args():

    parser = argparse.ArgumentParser(
        description="F1 + F2 Monitoring"
    )

    inputs = parser.add_mutually_exclusive_group(required=True)
    inputs.add_argument("--source", help="Input video path")
    inputs.add_argument("--camera", type=int, help="Camera index")

    parser.add_argument(
        "--weights",
        default=str(
            ROOT / "weights" / "yolov5s.pt"
        )
    )

    parser.add_argument(
        "--roi-config",
        default=str(
            ROOT / "config" / "roi_config.json"
        )
    )

    parser.add_argument(
        "--output",
        default=str(
            ROOT / "results" / "monitoring_dual"
        )
    )

    parser.add_argument(
        "--device",
        default="cpu"
    )

    parser.add_argument(
        "--threads",
        type=int,
        default=4
    )

    parser.add_argument(
        "--show",
        action="store_true"
    )

    parser.add_argument(
        "--pose-weights",
        default=str(
            ROOT / "weights" / "pose_landmarker_full.task"
        )
    )

    parser.add_argument("--upload", action="store_true",
                        help="Enable HTTP event upload")
    args = parser.parse_args()
    if args.camera is not None and args.camera < 0:
        parser.error("--camera must be non-negative")
    return args


def main():
    window_name = "5604 FinalTerm Monitoring"
    window_initialized = False
    
    args = parse_args()

    if args.upload and not (
        os.getenv("MONITORING_API_URL") and os.getenv("MONITORING_API_TOKEN")
    ):
        raise RuntimeError("Upload requires MONITORING_API_URL and MONITORING_API_TOKEN")

    torch.set_num_threads(args.threads)

    live = args.camera is not None
    source = Path(args.source) if not live else None
    if live:
        args.show = True

    if not live and not source.is_file():
        raise FileNotFoundError(
            f"Video not found: {source}"
        )

    # 1. Initialize monitoring modules
    person_detector = PersonDetector(
        weights=args.weights,
        device=args.device
    )

    roi_detector = ROIDetector(
        config_path=args.roi_config
    )

    tracker = ROIEventTracker()

    pose_classifier = PoseClassifier()
    fall_tracker = FallStateTracker()
    event_manager = EventManager()

    # 2. Create result directory
    result_dir = (
        Path(args.output) / (f"camera_{args.camera}" if live else source.stem)
    )

    result_dir.mkdir(
        parents=True,
        exist_ok=True
    )

    run_dir = result_dir / (
        time.strftime("%Y%m%d_%H%M%S")
        + "_"
        + uuid4().hex[:8]
    )

    run_dir.mkdir()

    image_dir = run_dir / "event_images"

    image_dir.mkdir()

    output_video = run_dir / "monitoring.mp4"
    frames_csv = run_dir / "frames.csv"
    events_csv = run_dir / "events.csv"
    summary_file = run_dir / "summary.txt"

    # 3. Open source video
    cap = None
    capture = None
    resources = ExitStack()
    last_sequence = 0
    first_sequence = None
    first_timestamp = None
    last_timestamp = None
    skipped_frames = 0
    captured_frames = 0
    frame_ages = []
    frame_gaps = []

    writer = None
    pose_detector = None

    frame_index = 0
    event_count = 0
    stopped_by_user = False

    state_counts = Counter()
    reason_counts = Counter()
    confirmed_state_counts = Counter()

    inference_times = []
    pose_inference_times = []
    fall_state_counts = Counter()
    pose_detected_frames = 0
    processing_times = []

    WARMUP_FRAMES = 10

    frame_fields = [
        "frame",
        "time_sec",
        "person_count",
        "confidence",
        "bottom_x",
        "bottom_y",
        "roi_state",
        "confirmed_state",
        "candidate_state",
        "candidate_elapsed_sec",
        "aspect_ratio",
        "roi_reason",
        "event_created",
        "total_events",
        "inference_ms",
        "processing_ms",
        "pose_detected",
        "pose_state",
        "fall_state",
        "fall_reason",
        "fall_duration",
        "fall_event_created",
        "fall_event_count",
        "combined_event_count",
        "pose_inference_ms",
        "torso_2d",
        "torso_3d",
        "pose_aspect_ratio",
        "left_hip",
        "right_hip",
        "left_knee",
        "right_knee",
        "visibility",
        "valid_joint_rate",
        "capture_sequence",
        "frame_age_ms",
        "frame_gap_ms",
        "skipped_frames"
    ]

    event_fields = [
        "event_id",
        "occurred_at",
        "event_type",
        "frame",
        "time_sec",
        "confidence",
        "bottom_x",
        "bottom_y",
        "aspect_ratio",
        "confirmed_state",
        "image",
        "description",
        "fall_reason",
        "fall_duration",
        "torso_3d",
        "pose_aspect_ratio",
        "capture_sequence",
        "capture_to_event_ms"
    ]

    uploader = None
    try:
        if args.upload:
            uploader = EventUploader(
                os.environ["MONITORING_API_URL"],
                os.environ["MONITORING_API_TOKEN"],
                run_dir / "uploads.csv"
            )
            resources.callback(uploader.close)

        pose_detector = PoseDetector(args.pose_weights)
        resources.callback(pose_detector.close)

        if live:
            width = roi_detector.image_width
            height = roi_detector.image_height
            fps = None
            total_frames = None
        else:
            cap = cv2.VideoCapture(str(source))
            resources.callback(cap.release)
            if not cap.isOpened():
                raise RuntimeError("Failed to open video")
            width = int(cap.get(cv2.CAP_PROP_FRAME_WIDTH))
            height = int(cap.get(cv2.CAP_PROP_FRAME_HEIGHT))
            fps = cap.get(cv2.CAP_PROP_FPS)
            total_frames = int(cap.get(cv2.CAP_PROP_FRAME_COUNT))
            if not np.isfinite(fps) or fps <= 0:
                raise RuntimeError("Invalid video FPS")

        polygon_pixels = roi_detector.get_polygon_pixels(width, height)

        if not live:
            writer = cv2.VideoWriter(
                str(output_video),
                cv2.VideoWriter_fourcc(*"mp4v"),
                fps,
                (width, height)
            )
            resources.callback(writer.release)
            if not writer.isOpened():
                raise RuntimeError("Failed to initialize VideoWriter")

        print("\n===== F1 + F2 Monitoring Start =====")
        print("Pose model:", args.pose_weights)
        print("Test ID: 5604")
        print("Mode:", "CAMERA" if live else "VIDEO")
        print("Source:", f"camera_{args.camera}" if live else source)
        print("Resolution:", width, height)
        print("Source FPS:", fps if not live else "N/A (measured at runtime)")
        print("Total frames:", total_frames if not live else "LIVE")
        print("ROI:", roi_detector.roi_name)
        print("Max aspect ratio:", roi_detector.max_aspect_ratio)
        print("Enter duration:", tracker.enter_duration)
        print("Exit duration:", tracker.exit_duration)
        print("Max frame gap:", tracker.max_frame_gap)
        print("Output:", run_dir)
        print("Torch threads:", torch.get_num_threads())

        if args.show:
            resources.callback(cv2.destroyAllWindows)

        if live:
            capture = LatestFrameCapture(
                camera_index=args.camera, width=width, height=height
            )
            resources.callback(capture.close)
            capture.start()
            print("Press Q to stop")

        run_start = time.perf_counter()

        with (
            frames_csv.open(
                "w",
                newline="",
                encoding="utf-8"
            ) as frame_file,
            events_csv.open(
                "w",
                newline="",
                encoding="utf-8"
            ) as event_file
        ):

            frame_writer = csv.DictWriter(
                frame_file,
                fieldnames=frame_fields
            )

            event_writer = csv.DictWriter(
                event_file,
                fieldnames=event_fields
            )

            frame_writer.writeheader()
            event_writer.writeheader()

            while True:

                processing_start = time.perf_counter()

                capture_sequence = ""
                frame_age_ms = ""
                frame_gap_ms = ""
                if live:
                    packet = capture.read_latest(
                        after_sequence=last_sequence, timeout=5.0
                    )
                    if packet is None:
                        raise RuntimeError("Camera frame timeout or capture stopped")
                    if packet.sequence <= last_sequence:
                        raise RuntimeError("Duplicate camera sequence")
                    if first_timestamp is None:
                        first_timestamp = packet.timestamp
                        first_sequence = packet.sequence
                    else:
                        if packet.timestamp <= last_timestamp:
                            raise RuntimeError("Camera timestamp regression")
                        frame_gap_ms = (packet.timestamp - last_timestamp) * 1000
                        frame_gaps.append(frame_gap_ms)
                        skipped_frames += packet.sequence - last_sequence - 1
                    last_sequence = packet.sequence
                    last_timestamp = packet.timestamp
                    capture_sequence = packet.sequence
                    timestamp = packet.timestamp - first_timestamp
                    frame = packet.frame
                    frame_age_ms = (time.monotonic() - packet.timestamp) * 1000
                    frame_ages.append(frame_age_ms)
                else:
                    ret, frame = cap.read()
                    if not ret:
                        break
                    timestamp = frame_index / fps

                frame_index += 1

                # 5. Person detection
                inference_start = time.perf_counter()

                detections = person_detector.detect(
                    frame
                )

                inference_ms = (
                    time.perf_counter()
                    - inference_start
                ) * 1000

                # 6. ROI classification
                frame_height, frame_width = (
                    frame.shape[:2]
                )

                result = roi_detector.evaluate(
                    detections,
                    frame_width,
                    frame_height
                )

                state_counts[result.state] += 1
                reason_counts[result.reason] += 1

                # 7. Event tracking
                event_created = tracker.update(
                    result.state,
                    timestamp
                )

                confirmed_state = tracker.last_valid_state
                candidate_state = tracker.candidate_state

                confirmed_state_counts[confirmed_state] += 1

                candidate_elapsed = (
                    timestamp - tracker.candidate_since
                    if tracker.candidate_since is not None
                    else 0.0
                )

                f1_event = None
                f1_latency = ""

                if event_created:

                    f1_event = event_manager.create_event(
                        "RESTRICTED_ENTRY",
                        frame_index,
                        timestamp,
                        "Restricted area entry detected"
                    )

                    if live:
                        f1_latency = (time.monotonic() - packet.timestamp) * 1000

                    event_count = event_manager.get_count(
                        "RESTRICTED_ENTRY"
                    )

                # F2: Pose estimation
                pose_start = time.perf_counter()

                pose_result = pose_detector.detect(
                    frame,
                    timestamp
                )

                pose_inference_ms = (
                    time.perf_counter() - pose_start
                ) * 1000

                pose_detected = bool(
                    pose_result.pose_landmarks
                )

                if pose_detected:
                    pose_detected_frames += 1

                features = extract_features(
                    pose_result,
                    frame_width,
                    frame_height
                )

                pose_state, fall_reason = (
                    pose_classifier.classify(
                        features,
                        timestamp
                    )
                )

                fall_state, fall_event_created = (
                    fall_tracker.update(
                        pose_state,
                        timestamp
                    )
                )

                fall_state_counts[fall_state] += 1

                f2_event = None
                f2_latency = ""

                if fall_event_created:

                    f2_event = event_manager.create_event(
                        "FALL_SUSPECTED",
                        frame_index,
                        timestamp,
                        "Suspected fall: " + fall_reason
                    )

                    if live:
                        f2_latency = (time.monotonic() - packet.timestamp) * 1000

                # 8. Visualization
                annotated = draw_monitoring_frame(
                    frame=frame,
                    polygon_pixels=polygon_pixels,
                    roi_result=result,
                    frame_index=frame_index,
                    total_frames=total_frames,
                    timestamp=timestamp,
                    event_count=event_count,
                    event_created=event_created,
                    confirmed_state=confirmed_state,
                    candidate_state=candidate_state,
                    candidate_elapsed=candidate_elapsed
                )

                annotated = draw_fall_monitoring_frame(
                    frame=annotated,
                    pose_result=pose_result,
                    features=features,
                    fall_state=fall_state,
                    reason=fall_reason,
                    candidate_duration=fall_tracker.candidate_duration,
                    event_count=fall_tracker.event_count,
                    event_created=fall_event_created
                )

                # 9. Extract normalized bottom point
                if result.bottom_normalized is None:

                    bottom_x = ""
                    bottom_y = ""

                else:

                    bottom_x, bottom_y = (
                        result.bottom_normalized
                    )

                # 10. Save event evidence
                if event_created:

                    image_name = (
                        f"5604_event_{event_count:03d}"
                        f"_frame_{frame_index:06d}.jpg"
                    )

                    image_path = (
                        image_dir / image_name
                    )

                    if not cv2.imwrite(
                        str(image_path),
                        annotated
                    ):
                        raise RuntimeError(
                            "Failed to save event image"
                        )

                    event_writer.writerow({
                        "event_id": f1_event["event_id"],
                        "occurred_at": f1_event["occurred_at"],
                        "capture_sequence": capture_sequence,
                        "capture_to_event_ms": f1_latency,
                        "description": f1_event["description"],
                        "event_type": "RESTRICTED_ENTRY",
                        "frame": frame_index,
                        "time_sec": round(timestamp, 4),
                        "confidence": result.confidence,
                        "bottom_x": bottom_x,
                        "bottom_y": bottom_y,
                        "aspect_ratio": result.aspect_ratio,
                        "confirmed_state": confirmed_state,
                        "image": image_path.relative_to(
                            run_dir
                        ).as_posix()
                    })

                    event_file.flush()
                    if uploader is not None:
                        uploader.submit(f1_event, image_path)

                    print(
                        "[EVENT] RESTRICTED_ENTRY"
                        f" | ID: {f1_event['event_id']}"
                        f" | Frame: {frame_index}"
                        f" | Time: {timestamp:.2f}s"
                        f" | Total: {event_count}"
                    )

                # F2 event evidence
                if f2_event is not None:

                    image_name = (
                        f"5604_fall_{fall_tracker.event_count:03d}"
                        f"_frame_{frame_index:06d}.jpg"
                    )

                    image_path = image_dir / image_name

                    if not cv2.imwrite(
                        str(image_path),
                        annotated
                    ):
                        raise RuntimeError(
                            "Failed to save fall event image"
                        )

                    event_writer.writerow({
                        **f2_event,
                        "capture_sequence": capture_sequence,
                        "capture_to_event_ms": f2_latency,
                        "fall_reason": fall_reason,
                        "fall_duration":
                            fall_tracker.candidate_duration,
                        "torso_3d": features["torso_3d"],
                        "pose_aspect_ratio":
                            features["aspect_ratio"],
                        "image": image_path.relative_to(
                            run_dir
                        ).as_posix()
                    })

                    event_file.flush()
                    if uploader is not None:
                        uploader.submit(f2_event, image_path)

                    print(
                        "[EVENT] FALL_SUSPECTED"
                        f" | ID: {f2_event['event_id']}"
                        f" | Frame: {frame_index}"
                        f" | Time: {timestamp:.4f}s"
                        f" | Duration: "
                        f"{fall_tracker.candidate_duration:.4f}s"
                        f" | Reason: {fall_reason}"
                    )

                # 11. Save annotated video
                if writer is not None:
                    writer.write(annotated)

                # 12. Display monitoring frame
                key = -1

                if args.show:

                    if not window_initialized:
                        cv2.namedWindow(
                            window_name,
                            cv2.WINDOW_NORMAL | cv2.WINDOW_KEEPRATIO
                        )

                        cv2.resizeWindow(
                            window_name,
                            960,
                            540
                        )

                        window_initialized = True

                    display_width = min(width, 1280)

                    display_height = int(
                        height * display_width / width
                    )

                    preview = cv2.resize(
                        annotated,
                        (
                            display_width,
                            display_height
                        )
                    )

                    cv2.imshow(
                        window_name,
                        preview
                    )

                    key = cv2.waitKey(1) & 0xFF

                processing_ms = (
                    time.perf_counter()
                    - processing_start
                ) * 1000

                if frame_index > WARMUP_FRAMES:

                    inference_times.append(
                        inference_ms
                    )

                    processing_times.append(
                        processing_ms
                    )

                    pose_inference_times.append(
                        pose_inference_ms
                    )

                # 13. Save frame-level result
                frame_writer.writerow({
                    "frame": frame_index,
                    "time_sec": round(timestamp, 4),
                    "person_count": result.person_count,
                    "confidence": result.confidence,
                    "bottom_x": bottom_x,
                    "bottom_y": bottom_y,
                    "roi_state": result.state,
                    "confirmed_state": confirmed_state,
                    "candidate_state": candidate_state or "",
                    "candidate_elapsed_sec": round(
                        candidate_elapsed, 4
                    ),
                    "aspect_ratio": result.aspect_ratio,
                    "roi_reason": result.reason,
                    "event_created": event_created,
                    "total_events": event_count,
                    "inference_ms": round(inference_ms, 4),
                    "processing_ms": round(processing_ms, 4),
                    "pose_detected": pose_detected,
                    "pose_state": pose_state,
                    "fall_state": fall_state,
                    "fall_reason": fall_reason,
                    "fall_duration": fall_tracker.candidate_duration,
                    "fall_event_created": fall_event_created,
                    "fall_event_count": fall_tracker.event_count,
                    "combined_event_count": event_manager.total_events,
                    "pose_inference_ms": round(pose_inference_ms, 4),
                    "torso_2d": features["torso_2d"],
                    "torso_3d": features["torso_3d"],
                    "pose_aspect_ratio": features["aspect_ratio"],
                    "left_hip": features["left_hip"],
                    "right_hip": features["right_hip"],
                    "left_knee": features["left_knee"],
                    "right_knee": features["right_knee"],
                    "visibility": features["visibility"],
                    "valid_joint_rate": features["valid_joint_rate"],
                    "capture_sequence": capture_sequence,
                    "frame_age_ms": frame_age_ms,
                    "frame_gap_ms": frame_gap_ms,
                    "skipped_frames": skipped_frames if live else ""
                })

                if frame_index % 100 == 0:

                    frame_file.flush()

                    print(
                        f"[PROGRESS] "
                        f"{frame_index}/{total_frames if not live else 'LIVE'}"
                        f" | Raw: {result.state}"
                        f" | Confirmed: {confirmed_state}"
                        f" | Filtered: {reason_counts['WIDE_BBOX']}"
                        f" | F1 Events: {event_count}"
                        f" | F2 State: {fall_state}"
                        f" | F2 Events: {fall_tracker.event_count}"
                    )

                if key == ord("q"):

                    stopped_by_user = True

                    break

        elapsed = time.perf_counter() - run_start
        if live:
            captured_frames = capture.captured_count

    finally:
        resources.close()

    # 14. Generate experiment summary
    completed = (
        stopped_by_user and frame_index > 0
        if live else (
            total_frames > 0
            and frame_index == total_frames
            and not stopped_by_user
        )
    )

    summary = [
        "===== F1 + F2 Monitoring Result =====",
        "Test ID: 5604",
        f"Mode: {'CAMERA' if live else 'VIDEO'}",
        f"Source: {f'camera_{args.camera}' if live else source.name}",
        f"Resolution: {width}x{height}",
        f"Source FPS: {fps:.2f}" if not live else "Source FPS: N/A",
        f"Total frames: {total_frames if not live else 'LIVE'}",
        f"Processed frames: {frame_index}",
        f"Completed: {completed}",
        f"Stopped by user: {stopped_by_user}",
        f"OUTSIDE: {state_counts['OUTSIDE']}",
        f"INSIDE: {state_counts['INSIDE']}",
        f"UNKNOWN: {state_counts['UNKNOWN']}",
        f"NO_PERSON: {reason_counts['NO_PERSON']}",
        f"WIDE_BBOX: {reason_counts['WIDE_BBOX']}",
        f"VALID_POSITION: {reason_counts['VALID_POSITION']}",
        f"Confirmed OUTSIDE: {confirmed_state_counts['OUTSIDE']}",
        f"Confirmed INSIDE: {confirmed_state_counts['INSIDE']}",
        f"Confirmed UNKNOWN: {confirmed_state_counts['UNKNOWN']}",
        f"Max aspect ratio: {roi_detector.max_aspect_ratio}",
        f"Enter duration: {tracker.enter_duration}s",
        f"Exit duration: {tracker.exit_duration}s",
        f"Max frame gap: {tracker.max_frame_gap}s",
        f"F1 events: {event_count}",
        f"F2 events: {fall_tracker.event_count}",
        f"Total events: {event_manager.total_events}",
        f"Pose detected frames: {pose_detected_frames}",
        f"F2 NORMAL: {fall_state_counts['NORMAL']}",
        f"F2 FALL_CANDIDATE: {fall_state_counts['FALL_CANDIDATE']}",
        f"F2 FALL_SUSPECTED: {fall_state_counts['FALL_SUSPECTED']}",
        f"F2 UNKNOWN: {fall_state_counts['UNKNOWN']}",
        f"Last valid state: {tracker.last_valid_state}",
        f"Elapsed time: {elapsed:.2f}s",
        f"Warmup excluded: {min(frame_index, WARMUP_FRAMES)}",
        f"Measured frames: {len(processing_times)}"
    ]

    if inference_times:

        summary.extend([
            f"Mean inference: {np.mean(inference_times):.2f}ms",
            f"P95 inference: {np.percentile(inference_times, 95):.2f}ms",
            f"Mean processing: {np.mean(processing_times):.2f}ms",
            f"P95 processing: {np.percentile(processing_times, 95):.2f}ms",
            f"Max processing: {np.max(processing_times):.2f}ms",
            f"Mean processing FPS: {1000 / np.mean(processing_times):.2f}"
        ])

    if pose_inference_times:

        summary.extend([
            f"Mean pose inference: {np.mean(pose_inference_times):.2f}ms",
            f"P95 pose inference: {np.percentile(pose_inference_times, 95):.2f}ms"
        ])

    if elapsed > 0:

        summary.append(
            f"Overall FPS: {frame_index / elapsed:.2f}"
        )

    if live:
        # Counts cover the first processed packet through the shutdown snapshot.
        captured = captured_frames - first_sequence + 1
        tail = captured_frames - last_sequence
        summary.extend([
            f"Captured frames: {captured}",
            f"Skipped frames: {skipped_frames}",
            f"Unprocessed tail frames: {tail}",
            f"Frame accounting matched: {captured == frame_index + skipped_frames + tail}",
            f"Capture FPS: {captured / elapsed:.2f}",
            f"Frame gaps over 500ms: {sum(g > 500 for g in frame_gaps)}",
        ])
        for label, values in (("frame age", frame_ages), ("frame gap", frame_gaps)):
            if values:
                summary.extend([
                    f"Mean {label}: {np.mean(values):.2f}ms",
                    f"P95 {label}: {np.percentile(values, 95):.2f}ms",
                    f"Max {label}: {np.max(values):.2f}ms",
                ])

    summary.extend([
        f"Saved video: {output_video}" if not live else "Saved video: disabled (camera)",
        f"Saved frame CSV: {frames_csv}",
        f"Saved event CSV: {events_csv}",
        f"Saved summary: {summary_file}"
    ])

    summary.append(f"Upload enabled: {args.upload}")
    if uploader is not None:
        stats = uploader.stats
        summary.extend([
            f"Upload submitted: {stats['submitted']}",
            f"Upload succeeded: {stats['succeeded']}",
            f"Upload failed: {stats['failed']}",
            f"Upload accounting matched: {stats['submitted'] == stats['succeeded'] + stats['failed']}",
            f"Saved upload CSV: {run_dir / 'uploads.csv'}"
        ])

    text = "\n".join(summary)

    summary_file.write_text(
        text,
        encoding="utf-8"
    )

    print()
    print(text)

    if not completed and not stopped_by_user:

        raise RuntimeError(
            "Monitoring incomplete"
        )


if __name__ == "__main__":

    main()
