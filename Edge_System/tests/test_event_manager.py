import unittest
from uuid import UUID
from datetime import datetime, timezone

from monitoring.event_manager import EventManager


class TestEventManager(unittest.TestCase):

    def setUp(self):

        self.manager = EventManager()

    def test_restricted_entry_event(self):

        event = self.manager.create_event(
            "RESTRICTED_ENTRY",
            314,
            10.4333,
            "Restricted area entry"
        )

        self.assertEqual(
            event["event_type"],
            "RESTRICTED_ENTRY"
        )

        UUID(event["event_id"])

        self.assertEqual(
            self.manager.get_count("RESTRICTED_ENTRY"),
            1
        )

    def test_fall_event(self):

        event = self.manager.create_event(
            "FALL_SUSPECTED",
            339,
            11.2667,
            "Suspected fall"
        )

        self.assertEqual(
            event["event_type"],
            "FALL_SUSPECTED"
        )

        self.assertEqual(
            self.manager.get_count("FALL_SUSPECTED"),
            1
        )

    def test_simultaneous_events(self):

        first = self.manager.create_event(
            "RESTRICTED_ENTRY",
            100,
            3.3,
            "Entry"
        )

        second = self.manager.create_event(
            "FALL_SUSPECTED",
            100,
            3.3,
            "Fall"
        )

        self.assertNotEqual(
            first["event_id"],
            second["event_id"]
        )

        self.assertEqual(
            self.manager.total_events,
            2
        )

    def test_occurred_at_is_aware_utc(self):
        before = datetime.now(timezone.utc)
        event = self.manager.create_event("FALL_SUSPECTED", 1, 0, "test")
        after = datetime.now(timezone.utc)
        occurred = datetime.fromisoformat(event["occurred_at"])
        self.assertEqual(occurred.utcoffset(), timezone.utc.utcoffset(None))
        self.assertTrue(before <= occurred <= after)

    def test_invalid_event_type(self):

        with self.assertRaises(ValueError):

            self.manager.create_event(
                "INVALID",
                100,
                3.3,
                "Invalid"
            )

        self.assertEqual(
            self.manager.total_events,
            0
        )


if __name__ == "__main__":
    unittest.main(verbosity=2)
