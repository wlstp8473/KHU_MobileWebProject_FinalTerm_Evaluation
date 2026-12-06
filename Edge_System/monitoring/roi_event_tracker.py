
import math


class ROIEventTracker:
    """
    Time-based ROI state tracker.

    An event is generated only when the confirmed
    state changes from OUTSIDE to INSIDE.
    """

    VALID_STATES = (
        "OUTSIDE",
        "INSIDE",
        "UNKNOWN"
    )

    def __init__(
        self,
        enter_duration=0.5,
        exit_duration=0.5,
        max_frame_gap=0.5
    ):

        self.enter_duration = float(enter_duration)
        self.exit_duration = float(exit_duration)
        self.max_frame_gap = float(max_frame_gap)

        for value in (
            self.enter_duration,
            self.exit_duration,
            self.max_frame_gap
        ):
            if not math.isfinite(value) or value <= 0:
                raise ValueError("Invalid timing threshold")

        # Last confirmed ROI state
        self.last_valid_state = "UNKNOWN"

        # Pending state
        self.candidate_state = None
        self.candidate_since = None

        # Previous observation timestamp
        self.last_timestamp = None

    def reset_candidate(self):

        self.candidate_state = None
        self.candidate_since = None

    def update(self, current_state, timestamp):

        # 1. Validate input state
        if current_state not in self.VALID_STATES:

            raise ValueError(
                f"Invalid state: {current_state}"
            )

        timestamp = float(timestamp)

        if not math.isfinite(timestamp) or timestamp < 0:

            raise ValueError("Invalid timestamp")

        # 2. Validate observation interval
        if self.last_timestamp is not None:

            gap = timestamp - self.last_timestamp

            if gap <= 0:

                raise ValueError(
                    "Timestamp must be strictly increasing"
                )

            if gap > self.max_frame_gap + 1e-9:

                self.reset_candidate()

        self.last_timestamp = timestamp

        # 3. UNKNOWN is not treated as an exit
        if current_state == "UNKNOWN":

            self.reset_candidate()

            return False

        # 4. Current state matches confirmed state
        if current_state == self.last_valid_state:

            self.reset_candidate()

            return False

        # 5. Start a new candidate
        if current_state != self.candidate_state:

            self.candidate_state = current_state
            self.candidate_since = timestamp

            return False

        # 6. Determine required confirmation duration
        required_duration = (
            self.enter_duration
            if current_state == "INSIDE"
            else self.exit_duration
        )

        elapsed = timestamp - self.candidate_since

        # 7. Candidate duration is insufficient
        if elapsed + 1e-9 < required_duration:

            return False

        # 8. Confirm state transition
        event_created = (
            self.last_valid_state == "OUTSIDE"
            and current_state == "INSIDE"
        )

        self.last_valid_state = current_state

        self.reset_candidate()

        return event_created
