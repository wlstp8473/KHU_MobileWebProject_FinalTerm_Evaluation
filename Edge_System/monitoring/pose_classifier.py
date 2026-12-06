import numpy as np


FRONT_TORSO_THRESHOLD = 45.0


FRONT_TORSO_EXIT_THRESHOLD = 40.0


FRONT_HIP_THRESHOLD = 150.0


SIDE_RATIO_THRESHOLD = 1.0


SIDE_TORSO_THRESHOLD = 25.0


CROUCH_KNEE_THRESHOLD = 60.0


CROUCH_HIP_THRESHOLD = 90.0


UNKNOWN_TOLERANCE = 0.5


class PoseClassifier:

    def __init__(self):

        # 조건 A 활성 상태
        self.front_active = False

        # 미검출 시작 시각
        self.unknown_start = None

        # 이전 프레임 시각
        self.previous_time = None

    def is_crouching(self, features):

        # 무릎 및 골반 각도 추출
        left_knee = features.get(
            "left_knee", float("nan")
        )

        right_knee = features.get(
            "right_knee", float("nan")
        )

        left_hip = features.get(
            "left_hip", float("nan")
        )

        right_hip = features.get(
            "right_hip", float("nan")
        )

        # 왼쪽 신체 기준
        left_crouching = (
            np.isfinite(left_knee)
            and np.isfinite(left_hip)
            and left_knee < CROUCH_KNEE_THRESHOLD
            and left_hip < CROUCH_HIP_THRESHOLD
        )

        # 오른쪽 신체 기준
        right_crouching = (
            np.isfinite(right_knee)
            and np.isfinite(right_hip)
            and right_knee < CROUCH_KNEE_THRESHOLD
            and right_hip < CROUCH_HIP_THRESHOLD
        )

        return left_crouching or right_crouching

    def classify(self, features, current_time):

        # 비정상적으로 긴 프레임 간격 처리
        if self.previous_time is not None:

            delta_time = (
                current_time - self.previous_time
            )

            if delta_time > UNKNOWN_TOLERANCE:

                self.front_active = False
                self.unknown_start = None

        self.previous_time = current_time

        torso_3d = features["torso_3d"]
        ratio = features["aspect_ratio"]

        hip_angles = [
            value for value in [
                features["left_hip"],
                features["right_hip"]
            ]
            if np.isfinite(value)
        ]

        # ----------------------------------
        # 1. 관절 정보 유효성 확인
        # ----------------------------------

        if (
            not np.isfinite(torso_3d)
            or not np.isfinite(ratio)
            or not hip_angles
        ):

            if self.unknown_start is None:

                self.unknown_start = current_time

            unknown_duration = (
                current_time - self.unknown_start
            )

            # 장시간 미검출 시 활성 상태 초기화
            if unknown_duration > UNKNOWN_TOLERANCE:

                self.front_active = False

            return "UNKNOWN", "Insufficient landmarks"

        # UNKNOWN 상태에서 벗어나는 경우
        if self.unknown_start is not None:

            unknown_duration = (
                current_time - self.unknown_start
            )

            if unknown_duration > UNKNOWN_TOLERANCE:

                self.front_active = False

            self.unknown_start = None

        # ----------------------------------
        # 조건 C: 쪼그려 앉기 제외
        # ----------------------------------

        if self.is_crouching(features):

            # 기존 조건 A 활성 상태 초기화
            self.front_active = False

            return "NORMAL", "Condition C (Crouching)"

        max_hip = max(hip_angles)

        # ----------------------------------
        # 2. 조건 A: Hysteresis 적용
        # ----------------------------------

        was_active = self.front_active

        if was_active:

            torso_threshold = (
                FRONT_TORSO_EXIT_THRESHOLD
            )

        else:

            torso_threshold = (
                FRONT_TORSO_THRESHOLD
            )

        condition_a = (
            torso_3d >= torso_threshold
            and max_hip >= FRONT_HIP_THRESHOLD
        )

        # 조건 A 활성 상태 갱신
        self.front_active = condition_a

        # ----------------------------------
        # 3. 조건 B: 기존 판정 유지
        # ----------------------------------

        condition_b = (
            ratio >= SIDE_RATIO_THRESHOLD
            and torso_3d >= SIDE_TORSO_THRESHOLD
        )

        # ----------------------------------
        # 4. 최종 자세 판정
        # ----------------------------------

        if condition_a and condition_b:

            return "FALL_CANDIDATE", "Condition A + B"

        if condition_a:

            if (
                was_active
                and torso_3d < FRONT_TORSO_THRESHOLD
            ):

                return (
                    "FALL_CANDIDATE",
                    "Condition A (Hysteresis)"
                )

            return "FALL_CANDIDATE", "Condition A"

        if condition_b:

            return "FALL_CANDIDATE", "Condition B"

        return "NORMAL", "Conditions not met"
