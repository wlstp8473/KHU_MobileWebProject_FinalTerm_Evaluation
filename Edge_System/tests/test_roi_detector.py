
import unittest
from pathlib import Path
from types import SimpleNamespace

from monitoring.roi_detector import ROIDetector


ROOT = Path(__file__).resolve().parents[1]


class TestROIDetector(unittest.TestCase):

    @classmethod
    def setUpClass(cls):

        cls.detector = ROIDetector(
            ROOT / "config" / "roi_config.json"
        )

        cls.width = 1920
        cls.height = 1080

    def create_person(
        self,
        bottom_x,
        bottom_y,
        confidence=0.9
    ):

        x = bottom_x * self.width
        y = bottom_y * self.height

        return SimpleNamespace(
            bbox=(
                x - 30,
                y - 100,
                x + 30,
                y
            ),
            confidence=confidence
        )

    def evaluate(self, detections):

        return self.detector.evaluate(
            detections,
            self.width,
            self.height
        )

    def test_outside(self):

        person = self.create_person(
            0.429475514,
            0.748314582
        )

        result = self.evaluate([person])

        self.assertEqual(result.state, "OUTSIDE")

    def test_inside(self):

        person = self.create_person(
            0.350366513,
            0.906281704
        )

        result = self.evaluate([person])

        self.assertEqual(result.state, "INSIDE")

    def test_boundary(self):

        x, y = self.detector.polygon_normalized[0]

        person = self.create_person(
            float(x),
            float(y)
        )

        result = self.evaluate([person])

        self.assertEqual(result.state, "INSIDE")

    def test_no_person(self):

        result = self.evaluate([])

        self.assertEqual(result.state, "UNKNOWN")
        self.assertEqual(result.person_count, 0)
        self.assertIsNone(result.bbox)
        self.assertIsNone(result.bottom_point)

    def test_highest_confidence_selection(self):

        outside = self.create_person(
            0.429475514,
            0.748314582,
            confidence=0.8
        )

        inside = self.create_person(
            0.350366513,
            0.906281704,
            confidence=0.95
        )

        result = self.evaluate(
            [outside, inside]
        )

        self.assertEqual(result.state, "INSIDE")
        self.assertEqual(result.person_count, 2)
        self.assertAlmostEqual(
            result.confidence, 0.95
        )

    def test_bottom_center_normalization(self):

        person = self.create_person(
            0.35,
            0.90
        )

        result = self.evaluate([person])

        self.assertAlmostEqual(
            result.bottom_normalized[0],
            0.35
        )

        self.assertAlmostEqual(
            result.bottom_normalized[1],
            0.90
        )

    def test_resolution_mismatch(self):

        with self.assertRaises(ValueError):

            self.detector.evaluate(
                [],
                1280,
                720
            )

    def test_invalid_bbox(self):

        person = SimpleNamespace(
            bbox=(200, 300, 100, 400),
            confidence=0.9
        )

        with self.assertRaises(ValueError):
            self.evaluate([person])


    def test_polygon_pixels(self):

        polygon = self.detector.get_polygon_pixels(
            self.width,
            self.height
        )

        self.assertEqual(polygon.shape, (5, 2))

        expected = [
            [227, 897],
            [579, 751],
            [921, 1029],
            [837, 1077],
            [381, 1075]
        ]

        self.assertEqual(
            polygon.tolist(),
            expected
        )


if __name__ == "__main__":
    unittest.main(verbosity=2)
