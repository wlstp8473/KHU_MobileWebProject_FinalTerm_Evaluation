
import unittest
from pathlib import Path
from types import SimpleNamespace

from monitoring.roi_detector import ROIDetector


ROOT = Path(__file__).resolve().parents[1]


class TestROIAspectRatio(unittest.TestCase):

    def setUp(self):

        self.detector = ROIDetector(
            ROOT / "config" / "roi_config.json",
            max_aspect_ratio=1.0
        )

        self.width = 1920
        self.height = 1080

    def evaluate(self, bbox):

        person = SimpleNamespace(
            bbox=bbox,
            confidence=0.9
        )

        return self.detector.evaluate(
            [person],
            self.width,
            self.height
        )

    def test_upright_person_inside(self):

        result = self.evaluate(
            (550, 200, 800, 980)
        )

        self.assertEqual(result.state, "INSIDE")
        self.assertEqual(
            result.reason,
            "VALID_POSITION"
        )

        self.assertLess(result.aspect_ratio, 1.0)

    def test_wide_bbox_inside(self):

        result = self.evaluate(
            (350, 580, 990, 980)
        )

        self.assertEqual(result.state, "UNKNOWN")
        self.assertEqual(result.reason, "WIDE_BBOX")
        self.assertEqual(result.person_count, 1)

        self.assertIsNotNone(result.bbox)
        self.assertIsNone(result.bottom_point)
        self.assertIsNone(result.bottom_normalized)

    def test_threshold_boundary(self):

        result = self.evaluate(
            (500, 500, 900, 900)
        )

        self.assertAlmostEqual(
            result.aspect_ratio, 1.0
        )

        self.assertEqual(result.state, "UNKNOWN")
        self.assertEqual(result.reason, "WIDE_BBOX")

    def test_wide_bbox_outside(self):

        result = self.evaluate(
            (1000, 300, 1700, 700)
        )

        self.assertEqual(result.state, "UNKNOWN")
        self.assertEqual(result.reason, "WIDE_BBOX")

    def test_no_person_reason(self):

        result = self.detector.evaluate(
            [],
            self.width,
            self.height
        )

        self.assertEqual(result.state, "UNKNOWN")
        self.assertEqual(result.reason, "NO_PERSON")
        self.assertIsNone(result.aspect_ratio)

    def test_invalid_threshold(self):

        with self.assertRaises(ValueError):

            ROIDetector(
                ROOT / "config" / "roi_config.json",
                max_aspect_ratio=0
            )


if __name__ == "__main__":
    unittest.main(verbosity=2)
