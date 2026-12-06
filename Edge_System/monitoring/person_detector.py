
from dataclasses import dataclass
from pathlib import Path

import numpy as np
import torch

from models.common import DetectMultiBackend
from utils.augmentations import letterbox
from utils.general import non_max_suppression, scale_boxes
from utils.torch_utils import select_device


@dataclass(frozen=True)
class PersonDetection:
    """
    Detection result in original image coordinates.

    bbox: (x1, y1, x2, y2)
    confidence: Detection confidence
    """

    bbox: tuple[float, float, float, float]
    confidence: float


class PersonDetector:

    def __init__(
        self,
        weights,
        image_size=640,
        conf_threshold=0.25,
        iou_threshold=0.45,
        device="cpu"
    ):
        weights = Path(weights)

        if not weights.is_file():
            raise FileNotFoundError(
                f"YOLOv5 weights not found: {weights}"
            )

        self.device = select_device(device)

        self.model = DetectMultiBackend(
            weights=str(weights),
            device=self.device,
            fp16=False
        )

        self.image_size = image_size
        self.conf_threshold = conf_threshold
        self.iou_threshold = iou_threshold

        self.stride = int(self.model.stride)

    @torch.inference_mode()
    def detect(self, frame):

        # 1. Resize while preserving aspect ratio
        image = letterbox(
            frame,
            self.image_size,
            stride=self.stride,
            auto=True
        )[0]

        # 2. BGR -> RGB, HWC -> CHW
        image = image.transpose((2, 0, 1))[::-1]
        image = np.ascontiguousarray(image)

        # 3. Convert image to tensor
        tensor = torch.from_numpy(image).to(
            self.device
        )

        tensor = tensor.float() / 255.0

        if tensor.ndim == 3:
            tensor = tensor.unsqueeze(0)

        # 4. YOLOv5 inference
        predictions = self.model(tensor)

        # 5. Filter person class
        detections = non_max_suppression(
            predictions,
            conf_thres=self.conf_threshold,
            iou_thres=self.iou_threshold,
            classes=[0],
            max_det=100
        )

        det = detections[0]

        if len(det) == 0:
            return []

        # 6. Restore original image coordinates
        det[:, :4] = scale_boxes(
            tensor.shape[2:],
            det[:, :4],
            frame.shape
        )

        # 7. Convert detection results
        results = []

        for row in det.cpu().tolist():

            x1, y1, x2, y2, confidence, class_id = row

            results.append(
                PersonDetection(
                    bbox=(x1, y1, x2, y2),
                    confidence=confidence
                )
            )

        return results
