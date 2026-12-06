
import unittest

from monitoring.pose_classifier import PoseClassifier


class TestCrouchingFilter(unittest.TestCase):

    def setUp(self):

        self.classifier = PoseClassifier()


    # 테스트용 특징값 생성
    def features(self, **kwargs):

        features = {
            "torso_3d": 60.0,
            "aspect_ratio": 1.2,
            "left_hip": 170.0,
            "right_hip": 170.0,
            "left_knee": 160.0,
            "right_knee": 160.0
        }

        features.update(kwargs)

        return features


    # CT-01. 왼쪽 쪼그려 앉기
    def test_01_left_crouching(self):

        state, reason = self.classifier.classify(
            self.features(
                left_knee=45.0,
                left_hip=75.0
            ),
            0.0
        )

        self.assertEqual(state, "NORMAL")
        self.assertIn("Crouching", reason)


    # CT-02. 오른쪽 쪼그려 앉기
    def test_02_right_crouching(self):

        state, reason = self.classifier.classify(
            self.features(
                right_knee=45.0,
                right_hip=75.0
            ),
            0.0
        )

        self.assertEqual(state, "NORMAL")
        self.assertIn("Crouching", reason)


    # CT-03. 무릎 조건만 충족
    def test_03_knee_only(self):

        state, reason = self.classifier.classify(
            self.features(
                left_knee=45.0,
                left_hip=130.0
            ),
            0.0
        )

        self.assertEqual(
            state, "FALL_CANDIDATE"
        )

        self.assertNotIn("Crouching", reason)


    # CT-04. 골반 조건만 충족
    def test_04_hip_only(self):

        state, reason = self.classifier.classify(
            self.features(
                left_knee=120.0,
                left_hip=75.0
            ),
            0.0
        )

        self.assertEqual(
            state, "FALL_CANDIDATE"
        )

        self.assertNotIn("Crouching", reason)


    # CT-05. 조건 C 우선 적용
    def test_05_crouching_priority(self):

        state, reason = self.classifier.classify(
            self.features(
                torso_3d=60.0,
                aspect_ratio=1.2,
                left_knee=45.0,
                left_hip=75.0,
                right_hip=170.0
            ),
            0.0
        )

        self.assertEqual(state, "NORMAL")
        self.assertIn("Crouching", reason)

        self.assertFalse(
            self.classifier.front_active
        )


    # CT-06. 관절 정보 부족
    def test_06_missing_knee(self):

        state, reason = self.classifier.classify(
            self.features(
                left_knee=float("nan"),
                right_knee=float("nan"),
                left_hip=75.0
            ),
            0.0
        )

        self.assertEqual(
            state, "FALL_CANDIDATE"
        )

        self.assertNotIn("Crouching", reason)


    # CT-07. 서로 다른 측면의 각도
    def test_07_cross_side_conditions(self):

        state, reason = self.classifier.classify(
            self.features(
                left_knee=45.0,
                left_hip=130.0,
                right_knee=120.0,
                right_hip=75.0
            ),
            0.0
        )

        self.assertEqual(
            state, "FALL_CANDIDATE"
        )

        self.assertNotIn("Crouching", reason)


    # CT-08. Hysteresis 활성 상태 초기화
    def test_08_reset_hysteresis(self):

        # 조건 A 활성화
        self.classifier.classify(
            self.features(
                torso_3d=48.0,
                aspect_ratio=0.8
            ),
            0.0
        )

        self.assertTrue(
            self.classifier.front_active
        )

        # 쪼그려 앉기 조건 충족
        state, _ = self.classifier.classify(
            self.features(
                left_knee=45.0,
                left_hip=75.0
            ),
            0.1
        )

        self.assertEqual(state, "NORMAL")

        self.assertFalse(
            self.classifier.front_active
        )

        # 조건 A 해제 이후 다시 진입 기준 적용
        state, _ = self.classifier.classify(
            self.features(
                torso_3d=42.0,
                aspect_ratio=0.8
            ),
            0.2
        )

        self.assertEqual(state, "NORMAL")


if __name__ == "__main__":

    unittest.main(verbosity=2)
