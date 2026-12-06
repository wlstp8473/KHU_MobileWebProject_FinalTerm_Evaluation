import csv
import tempfile
import threading
import unittest
from pathlib import Path
from unittest.mock import patch, MagicMock

import requests

from monitoring.event_manager import EventManager
from monitoring.event_uploader import EventUploader


class TestEventUploader(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.path = Path(self.temp.name)
        self.image = self.path / "test.jpg"
        self.image.write_bytes(b"mock jpeg")
        self.event = EventManager().create_event("RESTRICTED_ENTRY", 1, 0, "test")
        self.session = MagicMock()
        self.patch = patch("monitoring.event_uploader.requests.Session")
        self.patch.start().return_value.__enter__.return_value = self.session
        self.addCleanup(self.patch.stop)

    def response(self, code):
        response = MagicMock()
        response.status_code = code
        response.json.return_value = {
            "id": 1, "event_id": self.event["event_id"], "created": code == 201
        }
        return response

    def uploader(self, max_queue=100):
        worker = EventUploader("http://127.0.0.1:8000/api/events/",
                               "test-token", self.path / "uploads.csv",
                               max_queue=max_queue, retry_delays=(0, 0))
        self.addCleanup(worker.close)
        return worker

    def rows(self):
        with (self.path / "uploads.csv").open(newline="", encoding="utf-8") as f:
            return list(csv.DictReader(f))

    def test_created(self):
        self.session.post.return_value = self.response(201)
        w = self.uploader()
        self.assertTrue(w.submit(self.event, self.image))
        w.close()
        self.assertEqual(w.stats["succeeded"], 1)
        self.assertEqual(self.rows()[0]["http_status"], "201")
        kwargs = self.session.post.call_args.kwargs
        self.assertEqual(kwargs["headers"]["Authorization"], "Token test-token")
        self.assertEqual(kwargs["data"]["event_id"], self.event["event_id"])
        self.assertEqual(kwargs["timeout"], (3, 10))

    def test_duplicate(self):
        self.session.post.return_value = self.response(200)
        w = self.uploader()
        w.submit(self.event, self.image)
        w.close()
        self.assertEqual(self.rows()[0]["reason"], "DUPLICATE")

    def test_retry_same_uuid(self):
        self.session.post.side_effect = [requests.Timeout(), self.response(503), self.response(201)]
        w = self.uploader()
        w.submit(self.event, self.image)
        w.close()
        self.assertEqual(self.rows()[0]["attempts"], "3")
        self.assertEqual(w.stats["succeeded"], 1)
        for call in self.session.post.call_args_list:
            self.assertEqual(call.kwargs["data"]["event_id"], self.event["event_id"])

    def test_no_retry_for_403(self):
        self.session.post.return_value = self.response(403)
        w = self.uploader()
        w.submit(self.event, self.image)
        w.close()
        self.assertEqual(self.session.post.call_count, 1)
        self.assertEqual(w.stats["failed"], 1)

    def test_retry_exhausted(self):
        self.session.post.side_effect = requests.ConnectionError()
        w = self.uploader()
        w.submit(self.event, self.image)
        w.close()
        self.assertEqual(self.session.post.call_count, 3)
        self.assertEqual(w.stats["failed"], 1)
        self.assertTrue(self.image.exists())

    def test_queue_full_and_drain(self):
        entered = threading.Event()
        release = threading.Event()
        def slow(*args, **kwargs):
            entered.set()
            if not release.wait(5):
                raise RuntimeError("test timeout")
            return self.response(201)
        self.session.post.side_effect = slow
        w = self.uploader(max_queue=1)
        try:
            self.assertTrue(w.submit(self.event, self.image))
            self.assertTrue(entered.wait(5))
            self.assertTrue(w.submit(self.event, self.image))
            self.assertFalse(w.submit(self.event, self.image))
        finally:
            release.set()
            w.close()
        self.assertEqual(w.stats["submitted"], 3)
        self.assertEqual(w.stats["succeeded"], 2)
        self.assertEqual(w.stats["failed"], 1)
        self.assertIn("QUEUE_FULL", [r["reason"] for r in self.rows()])

    def test_invalid_success_response(self):
        response = self.response(201)
        response.json.return_value = {}
        self.session.post.return_value = response
        w = self.uploader()
        w.submit(self.event, self.image)
        w.close()
        self.assertEqual(self.rows()[0]["reason"], "INVALID_RESPONSE")

    def test_missing_file(self):
        w = self.uploader()
        w.submit(self.event, self.path / "missing.jpg")
        w.close()
        self.assertEqual(w.stats["failed"], 1)
        self.session.post.assert_not_called()
