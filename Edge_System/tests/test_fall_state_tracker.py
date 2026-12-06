
import unittest

from monitoring.fall_state_tracker import (
    FallStateTracker,
    FALL_DURATION,
    UNKNOWN_TOLERANCE,
    RECOVERY_DURATION
)


class TestFallStateTracker(unittest.TestCase):

    # ======================================
    # 1. 테스트 공통 설정
    # ======================================

    def setUp(self):

        # 각 테스트마다 새로운 상태 관리 객체 생성
        self.tracker = FallStateTracker()

        self.current_time = 0.0

        # 0.1초 간격의 가상 프레임 입력
        self.interval = 0.1

        self.state = None


    def feed(self, pose_state, duration):

        """
        지정된 자세 상태를 일정 시간 동안 입력한다.

        실제 영상이나 대기 시간 없이
        가상의 프레임 시각을 전달한다.
        """

        # 해당 상태의 시작 프레임
        self.state, _ = self.tracker.update(
            pose_state,
            self.current_time
        )

        steps = int(
            round(duration / self.interval)
        )

        for _ in range(steps):

            self.current_time = round(
                self.current_time + self.interval,
                6
            )

            self.state, _ = self.tracker.update(
                pose_state,
                self.current_time
            )

        return self.state


    # ======================================
    # UT-01. 후보 자세 3초 유지
    # ======================================

    def test_01_fall_duration(self):

        self.feed(
            "FALL_CANDIDATE",
            FALL_DURATION
        )

        self.assertEqual(
            self.tracker.event_count, 1
        )

        self.assertEqual(
            self.state,
            "FALL_SUSPECTED"
        )

        self.assertTrue(
            self.tracker.event_latched
        )


    # ======================================
    # UT-02. 3초 미만 후보 자세 유지
    # ======================================

    def test_02_short_candidate(self):

        self.feed(
            "FALL_CANDIDATE", 2.0
        )

        self.assertEqual(
            self.tracker.event_count, 0
        )

        self.assertEqual(
            self.state,
            "FALL_CANDIDATE"
        )

        self.feed("NORMAL", 1.0)

        self.assertEqual(
            self.tracker.candidate_duration,
            0.0
        )

        self.assertEqual(
            self.tracker.event_count, 0
        )


    # ======================================
    # UT-03. 장시간 눕기 및 중복 방지
    # ======================================

    def test_03_duplicate_event_prevention(self):

        self.feed(
            "FALL_CANDIDATE", 10.0
        )

        self.assertEqual(
            self.tracker.event_count, 1
        )

        self.assertTrue(
            self.tracker.event_latched
        )

        self.assertEqual(
            self.state,
            "FALL_SUSPECTED"
        )


    # ======================================
    # UT-04. 짧은 UNKNOWN 구간
    # ======================================

    def test_04_short_unknown_preserves_time(self):

        self.feed(
            "FALL_CANDIDATE", 2.0
        )

        before_unknown = (
            self.tracker.candidate_duration
        )

        self.feed("UNKNOWN", 0.3)

        self.assertAlmostEqual(
            self.tracker.candidate_duration,
            before_unknown,
            places=6
        )

        self.assertEqual(
            self.tracker.event_count, 0
        )

        self.feed(
            "FALL_CANDIDATE", 1.0
        )

        self.assertAlmostEqual(
            self.tracker.candidate_duration,
            3.0,
            places=6
        )

        self.assertEqual(
            self.tracker.event_count, 1
        )


    # ======================================
    # UT-05. 긴 UNKNOWN 구간
    # ======================================

    def test_05_long_unknown_resets_time(self):

        self.feed(
            "FALL_CANDIDATE", 2.0
        )

        self.feed("UNKNOWN", 0.7)

        self.assertEqual(
            self.tracker.candidate_duration,
            0.0
        )

        self.feed(
            "FALL_CANDIDATE", 1.0
        )

        self.assertAlmostEqual(
            self.tracker.candidate_duration,
            1.0,
            places=6
        )

        self.assertEqual(
            self.tracker.event_count, 0
        )


    # ======================================
    # UT-06. 정상 자세 회복
    # ======================================

    def test_06_normal_recovery(self):

        self.feed(
            "FALL_CANDIDATE",
            FALL_DURATION
        )

        self.assertTrue(
            self.tracker.event_latched
        )

        # 회복시간 1초를 충족하지 못한 경우
        self.feed("NORMAL", 0.5)

        self.assertTrue(
            self.tracker.event_latched
        )

        # 정상 자세 총 1초 유지
        self.feed("NORMAL", 0.5)

        self.assertFalse(
            self.tracker.event_latched
        )

        self.assertEqual(
            self.tracker.candidate_duration,
            0.0
        )

        self.assertEqual(
            self.tracker.event_count, 1
        )


    # ======================================
    # UT-07. 회복 후 다시 눕기
    # ======================================

    def test_07_second_event_after_recovery(self):

        self.feed(
            "FALL_CANDIDATE",
            FALL_DURATION
        )

        self.assertEqual(
            self.tracker.event_count, 1
        )

        self.feed(
            "NORMAL",
            RECOVERY_DURATION
        )

        self.assertFalse(
            self.tracker.event_latched
        )

        self.feed(
            "FALL_CANDIDATE",
            FALL_DURATION
        )

        self.assertEqual(
            self.tracker.event_count, 2
        )


    # ======================================
    # UT-08. UNKNOWN 상태 지속
    # ======================================

    def test_08_unknown_only(self):

        self.feed("UNKNOWN", 10.0)

        self.assertEqual(
            self.tracker.event_count, 0
        )

        self.assertEqual(
            self.tracker.candidate_duration,
            0.0
        )

        self.assertEqual(
            self.state, "UNKNOWN"
        )


    # ======================================
    # UT-09. 비정상적으로 긴 프레임 간격
    # ======================================

    def test_09_large_frame_gap(self):

        self.feed(
            "FALL_CANDIDATE", 2.0
        )

        # 정상적인 프레임 처리 간격보다
        # 긴 공백이 발생했다고 가정
        self.current_time = round(
            self.current_time
            + UNKNOWN_TOLERANCE
            + 0.5,
            6
        )

        state, event_created = (
            self.tracker.update(
                "FALL_CANDIDATE",
                self.current_time
            )
        )

        self.assertEqual(
            self.tracker.candidate_duration,
            0.0
        )

        self.assertEqual(
            self.tracker.event_count, 0
        )

        self.assertFalse(event_created)

        self.assertEqual(
            state,
            "FALL_CANDIDATE"
        )


if __name__ == "__main__":

    unittest.main(verbosity=2)
