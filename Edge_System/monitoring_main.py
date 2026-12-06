
import argparse
import csv
import time
from collections import Counter
from pathlib import Path
from uuid import uuid4

import cv2
import numpy as np
import torch

from monitoring.person_detector import PersonDetector
from monitoring.roi_detector import ROIDetector
from monitoring.roi_event_tracker import ROIEventTracker
from monitoring.visualizer import draw_monitoring_frame


ROOT = Path(__file__).resolve().parent


def parse_args():

    parser = argparse.ArgumentParser(
        description="F1 Restricted Entry Monitoring"
    )

    parser.add_argument(
        "--source",
        required=True,
        help="Input video path"
    )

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
            ROOT / "results" / "monitoring"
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

    return parser.parse_args()


def main():

    args = parse_args()

    torch.set_num_threads(args.threads)

    source = Path(args.source)

    if not source.is_file():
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

    # 2. Create result directory
    result_dir = (
        Path(args.output) / source.stem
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
    cap = cv2.VideoCapture(str(source))

    writer = None

    frame_index = 0
    event_count = 0
    stopped_by_user = False

    state_counts = Counter()
    reason_counts = Counter()
    confirmed_state_counts = Counter()

    inference_times = []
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
        "processing_ms"
    ]

    event_fields = [
        "event_id",
        "event_type",
        "frame",
        "time_sec",
        "confidence",
        "bottom_x",
        "bottom_y",
        "aspect_ratio",
        "confirmed_state",
        "image"
    ]

    try:

        if not cap.isOpened():
            raise RuntimeError(
                "Failed to open video"
            )

        width = int(
            cap.get(cv2.CAP_PROP_FRAME_WIDTH)
        )

        height = int(
            cap.get(cv2.CAP_PROP_FRAME_HEIGHT)
        )

        fps = cap.get(cv2.CAP_PROP_FPS)

        total_frames = int(
            cap.get(cv2.CAP_PROP_FRAME_COUNT)
        )

        if fps <= 0:
            raise RuntimeError(
                "Invalid video FPS"
            )

        polygon_pixels = (
            roi_detector.get_polygon_pixels(
                width,
                height
            )
        )

        # 4. Initialize result video
        writer = cv2.VideoWriter(
            str(output_video),
            cv2.VideoWriter_fourcc(*"mp4v"),
            fps,
            (width, height)
        )

        if not writer.isOpened():
            raise RuntimeError(
                "Failed to initialize VideoWriter"
            )

        print("\n===== F1 Monitoring Start =====")
        print("Test ID: 5604")
        print("Source:", source)
        print("Resolution:", width, height)
        print("Source FPS:", fps)
        print("Total frames:", total_frames)
        print("ROI:", roi_detector.roi_name)
        print("Max aspect ratio:", roi_detector.max_aspect_ratio)
        print("Enter duration:", tracker.enter_duration)
        print("Exit duration:", tracker.exit_duration)
        print("Max frame gap:", tracker.max_frame_gap)
        print("Output:", run_dir)
        print("Torch threads:", torch.get_num_threads())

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

                ret, frame = cap.read()

                if not ret:
                    break

                frame_index += 1

                timestamp = (
                    frame_index - 1
                ) / fps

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

                event_id = None

                if event_created:

                    event_count += 1

                    event_id = str(uuid4())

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
                        "event_id": event_id,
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

                    print(
                        "[EVENT] RESTRICTED_ENTRY"
                        f" | ID: {event_id}"
                        f" | Frame: {frame_index}"
                        f" | Time: {timestamp:.2f}s"
                        f" | Total: {event_count}"
                    )

                # 11. Save annotated video
                writer.write(annotated)

                # 12. Display monitoring frame
                key = -1

                if args.show:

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
                        "5604 FinalTerm Monitoring",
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
                    "processing_ms": round(processing_ms, 4)
                })

                if frame_index % 100 == 0:

                    frame_file.flush()

                    print(
                        f"[PROGRESS] "
                        f"{frame_index}/{total_frames}"
                        f" | Raw: {result.state}"
                        f" | Confirmed: {confirmed_state}"
                        f" | Filtered: {reason_counts['WIDE_BBOX']}"
                        f" | Events: {event_count}"
                    )

                if key == ord("q"):

                    stopped_by_user = True

                    break

        elapsed = (
            time.perf_counter() - run_start
        )

    finally:

        cap.release()

        if writer is not None:
            writer.release()

        if args.show:
            cv2.destroyAllWindows()

    # 14. Generate experiment summary
    completed = (
        total_frames > 0
        and frame_index == total_frames
        and not stopped_by_user
    )

    summary = [
        "===== F1 Monitoring Result =====",
        "Test ID: 5604",
        f"Source: {source.name}",
        f"Resolution: {width}x{height}",
        f"Source FPS: {fps:.2f}",
        f"Total frames: {total_frames}",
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
        f"Total events: {event_count}",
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

    if elapsed > 0:

        summary.append(
            f"Overall FPS: {frame_index / elapsed:.2f}"
        )

    summary.extend([
        f"Saved video: {output_video}",
        f"Saved frame CSV: {frames_csv}",
        f"Saved event CSV: {events_csv}",
        f"Saved summary: {summary_file}"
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
            "Video processing incomplete"
        )


if __name__ == "__main__":

    main()
