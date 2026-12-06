from collections import Counter
from datetime import datetime, timezone
from uuid import uuid4


class EventManager:

    VALID_EVENT_TYPES = (
        "RESTRICTED_ENTRY",
        "FALL_SUSPECTED"
    )

    def __init__(self):

        self.event_counts = Counter()

    @property
    def total_events(self):

        return sum(self.event_counts.values())

    def create_event(
        self,
        event_type,
        frame_index,
        timestamp,
        description
    ):

        if event_type not in self.VALID_EVENT_TYPES:

            raise ValueError(
                f"Invalid event type: {event_type}"
            )

        self.event_counts[event_type] += 1

        return {
            "event_id": str(uuid4()),
            "event_type": event_type,
            "frame": frame_index,
            "time_sec": round(timestamp, 4),
            "occurred_at": datetime.now(timezone.utc).isoformat(),
            "description": description
        }

    def get_count(self, event_type):

        return self.event_counts[event_type]
