
import unittest

from monitoring.roi_event_tracker import ROIEventTracker


class TestROIEventTracker(unittest.TestCase):

    def run_states(self, states, step=0.1):

        tracker = ROIEventTracker()

        event_count = 0

        for index, state in enumerate(states):

            timestamp = index * step

            event_count += tracker.update(
                state,
                timestamp
            )

        return event_count, tracker

    def count_events(self, states):

        count, _ = self.run_states(states)

        return count

    # ==========================================
    # Existing scenario regression tests
    # ==========================================

    def test_normal_movement(self):

        self.assertEqual(
            self.count_events(["OUTSIDE"] * 100),
            0
        )

    def test_restricted_entry(self):

        states = (
            ["OUTSIDE"] * 10
            + ["INSIDE"] * 10
        )

        self.assertEqual(
            self.count_events(states),
            1
        )

    def test_no_duplicate_during_stay(self):

        states = (
            ["OUTSIDE"] * 10
            + ["INSIDE"] * 398
        )

        self.assertEqual(
            self.count_events(states),
            1
        )

    def test_exit(self):

        states = (
            ["OUTSIDE"] * 10
            + ["INSIDE"] * 10
            + ["OUTSIDE"] * 10
        )

        count, tracker = self.run_states(states)

        self.assertEqual(count, 1)

        self.assertEqual(
            tracker.last_valid_state,
            "OUTSIDE"
        )

    def test_reentry(self):

        states = (
            ["OUTSIDE"] * 10
            + ["INSIDE"] * 10
            + ["OUTSIDE"] * 10
            + ["INSIDE"] * 10
        )

        self.assertEqual(
            self.count_events(states),
            2
        )

    def test_blind_spot(self):

        states = (
            ["OUTSIDE"] * 10
            + ["INSIDE"] * 10
            + ["UNKNOWN"] * 10
            + ["INSIDE"] * 10
        )

        self.assertEqual(
            self.count_events(states),
            1
        )

    def test_unknown_before_entry(self):

        states = (
            ["OUTSIDE"] * 10
            + ["UNKNOWN"] * 10
            + ["INSIDE"] * 10
        )

        self.assertEqual(
            self.count_events(states),
            1
        )

    def test_empty_room(self):

        self.assertEqual(
            self.count_events(["UNKNOWN"] * 100),
            0
        )

    def test_initial_inside(self):

        states = (
            ["INSIDE"] * 10
            + ["UNKNOWN"] * 10
        )

        count, tracker = self.run_states(states)

        self.assertEqual(count, 0)

        self.assertEqual(
            tracker.last_valid_state,
            "INSIDE"
        )

    # ==========================================
    # New debounce tests
    # ==========================================

    def test_short_inside_ignored(self):

        states = (
            ["OUTSIDE"] * 10
            + ["INSIDE"] * 3
            + ["OUTSIDE"] * 10
        )

        count, tracker = self.run_states(states)

        self.assertEqual(count, 0)

        self.assertEqual(
            tracker.last_valid_state,
            "OUTSIDE"
        )

    def test_short_outside_no_reentry(self):

        states = (
            ["OUTSIDE"] * 10
            + ["INSIDE"] * 10
            + ["OUTSIDE"] * 3
            + ["INSIDE"] * 10
        )

        self.assertEqual(
            self.count_events(states),
            1
        )

    def test_boundary_jitter(self):

        states = (
            ["OUTSIDE"] * 10
            + ["INSIDE", "OUTSIDE"] * 20
        )

        self.assertEqual(
            self.count_events(states),
            0
        )

    def test_exact_enter_duration(self):

        tracker = ROIEventTracker()

        for index in range(6):

            tracker.update(
                "OUTSIDE",
                index * 0.1
            )

        self.assertEqual(
            tracker.last_valid_state,
            "OUTSIDE"
        )

        for index in range(5):

            event = tracker.update(
                "INSIDE",
                1.0 + index * 0.1
            )

            self.assertFalse(event)

        self.assertTrue(
            tracker.update("INSIDE", 1.5)
        )

    def test_unknown_resets_candidate(self):

        states = (
            ["OUTSIDE"] * 10
            + ["INSIDE"] * 4
            + ["UNKNOWN"]
            + ["INSIDE"] * 4
        )

        count, tracker = self.run_states(states)

        self.assertEqual(count, 0)

        self.assertEqual(
            tracker.last_valid_state,
            "OUTSIDE"
        )

    def test_large_frame_gap_resets_candidate(self):

        tracker = ROIEventTracker()

        for index in range(6):

            tracker.update(
                "OUTSIDE",
                index * 0.1
            )

        self.assertFalse(
            tracker.update("INSIDE", 0.6)
        )

        self.assertFalse(
            tracker.update("INSIDE", 0.8)
        )

        # Observation gap exceeds 0.5 seconds
        self.assertFalse(
            tracker.update("INSIDE", 1.5)
        )

        self.assertAlmostEqual(
            tracker.candidate_since,
            1.5
        )

        self.assertFalse(
            tracker.update("INSIDE", 1.8)
        )

        self.assertTrue(
            tracker.update("INSIDE", 2.0)
        )

    def test_timestamp_regression(self):

        tracker = ROIEventTracker()

        tracker.update("OUTSIDE", 1.0)

        with self.assertRaises(ValueError):

            tracker.update("INSIDE", 0.5)

    def test_duplicate_timestamp(self):

        tracker = ROIEventTracker()

        tracker.update("OUTSIDE", 1.0)

        with self.assertRaises(ValueError):

            tracker.update("INSIDE", 1.0)

    def test_invalid_state(self):

        tracker = ROIEventTracker()

        with self.assertRaises(ValueError):

            tracker.update("INVALID", 0.0)

    def test_invalid_timing_threshold(self):

        with self.assertRaises(ValueError):

            ROIEventTracker(enter_duration=0)


if __name__ == "__main__":
    unittest.main(verbosity=2)
