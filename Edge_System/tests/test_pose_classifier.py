
import unittest

from monitoring.pose_classifier import PoseClassifier


class TestPoseClassifier(unittest.TestCase):

    def setUp(self):

        self.classifier = PoseClassifier()


    def features(
        self,
        torso=48.0,
        hip=170.0,
        ratio=0.8
    ):

        return {
            "torso_3d": torso,
            "aspect_ratio": ratio,
            "left_hip": hip,
            "right_hip": hip
        }


    def unknown_features(self):

        return self.features(
            torso=float("nan"),
            hip=float("nan"),
            ratio=float("nan")
        )


    # HT-01. 진입 기준 미충족
    def test_01_below_entry_threshold(self):

        state, _ = self.classifier.classify(
            self.features(torso=44.0),
            0.0
        )

        self.assertEqual(state, "NORMAL")

        self.assertFalse(
            self.classifier.front_active
        )


    # HT-02. 조건 A 진입
    def test_02_enter_candidate(self):

        state, _ = self.classifier.classify(
            self.features(torso=45.0),
            0.0
        )

        self.assertEqual(
            state, "FALL_CANDIDATE"
        )

        self.assertTrue(
            self.classifier.front_active
        )


    # HT-03. Hysteresis 후보 유지
    def test_03_hysteresis_maintains_candidate(self):

        self.classifier.classify(
            self.features(torso=48.0),
            0.0
        )

        state, reason = self.classifier.classify(
            self.features(torso=42.0),
            0.1
        )

        self.assertEqual(
            state, "FALL_CANDIDATE"
        )

        self.assertIn("Hysteresis", reason)

        self.assertTrue(
            self.classifier.front_active
        )


    # HT-04. 유지 기준 미충족
    def test_04_exit_candidate(self):

        self.classifier.classify(
            self.features(torso=48.0),
            0.0
        )

        state, _ = self.classifier.classify(
            self.features(torso=39.0),
            0.1
        )

        self.assertEqual(state, "NORMAL")

        self.assertFalse(
            self.classifier.front_active
        )

        # 해제 후에는 다시 진입 기준 적용
        state, _ = self.classifier.classify(
            self.features(torso=42.0),
            0.2
        )

        self.assertEqual(state, "NORMAL")


    # HT-05. 골반 각도 조건 유지 여부
    def test_05_hip_condition(self):

        self.classifier.classify(
            self.features(torso=48.0),
            0.0
        )

        state, _ = self.classifier.classify(
            self.features(
                torso=48.0,
                hip=140.0
            ),
            0.1
        )

        self.assertEqual(state, "NORMAL")

        self.assertFalse(
            self.classifier.front_active
        )


    # HT-06. 짧은 UNKNOWN
    def test_06_short_unknown(self):

        self.classifier.classify(
            self.features(torso=48.0),
            0.0
        )

        state, _ = self.classifier.classify(
            self.unknown_features(),
            0.1
        )

        self.assertEqual(state, "UNKNOWN")

        self.classifier.classify(
            self.unknown_features(),
            0.2
        )

        self.assertTrue(
            self.classifier.front_active
        )

        state, _ = self.classifier.classify(
            self.features(torso=42.0),
            0.4
        )

        self.assertEqual(
            state, "FALL_CANDIDATE"
        )


    # HT-07. 긴 UNKNOWN
    def test_07_long_unknown(self):

        self.classifier.classify(
            self.features(torso=48.0),
            0.0
        )

        for i in range(1, 8):

            self.classifier.classify(
                self.unknown_features(),
                i / 10
            )

        self.assertFalse(
            self.classifier.front_active
        )

        state, _ = self.classifier.classify(
            self.features(torso=42.0),
            0.8
        )

        self.assertEqual(state, "NORMAL")


    # HT-08. 조건 B 독립성
    def test_08_condition_b_independence(self):

        state, _ = self.classifier.classify(
            self.features(
                torso=35.0,
                hip=120.0,
                ratio=1.2
            ),
            0.0
        )

        self.assertEqual(
            state, "FALL_CANDIDATE"
        )

        self.assertFalse(
            self.classifier.front_active
        )

        state, _ = self.classifier.classify(
            self.features(torso=42.0),
            0.1
        )

        self.assertEqual(state, "NORMAL")


    # HT-09. 비정상적인 프레임 간격
    def test_09_large_frame_gap(self):

        self.classifier.classify(
            self.features(torso=48.0),
            0.0
        )

        state, _ = self.classifier.classify(
            self.features(torso=42.0),
            1.0
        )

        self.assertEqual(state, "NORMAL")

        self.assertFalse(
            self.classifier.front_active
        )


if __name__ == "__main__":

    unittest.main(verbosity=2)
