FALL_DURATION = 3.0


UNKNOWN_TOLERANCE = 0.5


RECOVERY_DURATION = 1.0


class FallStateTracker:

    def __init__(self):

        self.candidate_duration = 0.0
        self.recovery_duration = 0.0

        self.unknown_start = None

        self.previous_time = None
        self.previous_pose = None

        # 동일 상황에서 이벤트 중복 생성 방지
        self.event_latched = False
        self.event_count = 0

    def update(self, pose_state, current_time):

        event_created = False

        # 이전 프레임과의 시간 차이 계산
        if self.previous_time is None:
            delta_time = 0.0
        else:
            delta_time = max(
                0.0,
                current_time - self.previous_time
            )

        # 프레임 간 간격이 너무 큰 경우
        # 확인되지 않은 시간은 누적하지 않음
        if delta_time > UNKNOWN_TOLERANCE:
            delta_time = 0.0
            self.candidate_duration = 0.0
            self.recovery_duration = 0.0

        # ----------------------------------
        # UNKNOWN: 자세 정보 부족
        # ----------------------------------

        if pose_state == "UNKNOWN":

            if self.unknown_start is None:

                self.unknown_start = current_time

            unknown_duration = (
                current_time - self.unknown_start
            )

            if unknown_duration > UNKNOWN_TOLERANCE:

                self.candidate_duration = 0.0

            # UNKNOWN 시간은 회복 시간에도 포함하지 않음
            self.recovery_duration = 0.0

            display_state = "UNKNOWN"

        else:

            # UNKNOWN 상태에서 벗어날 때
            if self.unknown_start is not None:

                unknown_duration = (
                    current_time - self.unknown_start
                )

                if unknown_duration > UNKNOWN_TOLERANCE:

                    self.candidate_duration = 0.0

                self.unknown_start = None

            # ------------------------------
            # NORMAL: 정상 자세 후보
            # ------------------------------

            if pose_state == "NORMAL":

                self.candidate_duration = 0.0

                if self.previous_pose == "NORMAL":

                    self.recovery_duration += delta_time

                else:

                    self.recovery_duration = 0.0

                # 일정 시간 정상 자세 확인 시
                # 다음 이벤트 발생 가능하도록 초기화
                if (
                    self.recovery_duration
                    >= RECOVERY_DURATION
                ):

                    self.event_latched = False

                display_state = "NORMAL"

            # ------------------------------
            # FALL_CANDIDATE: 눕기 자세 후보
            # ------------------------------

            else:

                self.recovery_duration = 0.0

                # 연속해서 후보가 확인된 구간만 누적
                # UNKNOWN 구간은 누적하지 않음
                if (
                    self.previous_pose
                    == "FALL_CANDIDATE"
                ):

                    self.candidate_duration += delta_time

                # 3초 이상 유효 자세 확인
                if (
                    self.candidate_duration
                    >= FALL_DURATION
                    and not self.event_latched
                ):

                    self.event_latched = True
                    self.event_count += 1
                    event_created = True

                if self.event_latched:

                    display_state = "FALL_SUSPECTED"

                else:

                    display_state = "FALL_CANDIDATE"

        self.previous_time = current_time
        self.previous_pose = pose_state

        return display_state, event_created
