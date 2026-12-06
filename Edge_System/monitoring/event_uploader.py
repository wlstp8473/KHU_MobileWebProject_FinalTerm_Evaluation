import csv
import queue
import threading
import time
from collections import Counter
from pathlib import Path
from urllib.parse import urlsplit

import requests


class EventUploader:
    FIELDS = ("event_id", "event_type", "occurred_at", "description")
    LOG_FIELDS = ("event_id", "event_type", "image", "result",
                  "attempts", "http_status", "server_id", "reason")

    def __init__(self, url, token, log_path, max_queue=100,
                 retry_delays=(1, 2)):
        parsed = urlsplit(url)
        if not token or not parsed.hostname or (
            parsed.scheme != "https" and not (
                parsed.scheme == "http" and
                parsed.hostname in ("127.0.0.1", "localhost", "::1")
            )
        ) or parsed.username or parsed.password:
            raise ValueError("Upload requires a token and HTTPS (HTTP only for localhost)")
        if max_queue < 1:
            raise ValueError("Queue size must be positive")
        self.url = url
        self.token = token
        self.retry_delays = tuple(retry_delays)
        self.queue = queue.Queue(maxsize=max_queue)
        self.lock = threading.Lock()
        self.stats = Counter(submitted=0, succeeded=0, failed=0)
        self.closed = False
        self.log = Path(log_path).open("w", newline="", encoding="utf-8")
        self.writer = csv.DictWriter(self.log, fieldnames=self.LOG_FIELDS)
        self.writer.writeheader()
        self.log.flush()
        self.thread = threading.Thread(target=self._run, name="EventUploader")
        self.thread.start()

    def submit(self, event, image_path):
        if self.closed:
            raise RuntimeError("Uploader is closed")
        data = {key: event[key] for key in self.FIELDS}
        path = Path(image_path).resolve()
        with self.lock:
            self.stats["submitted"] += 1
        try:
            self.queue.put_nowait((data, path))
            return True
        except queue.Full:
            self._record(data, path, False, 0, "", "", "QUEUE_FULL")
            return False

    def _record(self, data, path, success, attempts, code, server_id, reason):
        with self.lock:
            self.stats["succeeded" if success else "failed"] += 1
            self.writer.writerow({
                "event_id": data["event_id"], "event_type": data["event_type"],
                "image": str(path), "result": "SUCCESS" if success else "FAILED",
                "attempts": attempts, "http_status": code,
                "server_id": server_id, "reason": reason
            })
            self.log.flush()
        print(f"[UPLOAD] {data['event_id']} | "
              f"{'SUCCESS' if success else 'FAILED'} | {reason}", flush=True)

    def _send(self, session, data, path):
        code = ""
        reason = ""
        for attempt in range(1, len(self.retry_delays) + 2):
            retry = False
            code = ""
            try:
                with path.open("rb") as image:
                    response = session.post(
                        self.url, data=data,
                        files={"image": (path.name, image, "image/jpeg")},
                        headers={"Authorization": f"Token {self.token}"},
                        timeout=(3, 10), allow_redirects=False
                    )
                with response:
                    code = response.status_code
                    if code in (200, 201):
                        try:
                            body = response.json()
                            valid = (
                                isinstance(body, dict)
                                and body.get("event_id") == data["event_id"]
                                and type(body.get("id")) is int
                                and body["id"] > 0
                                and body.get("created") is (code == 201)
                            )
                        except ValueError:
                            valid = False
                        if valid:
                            return True, attempt, code, body["id"], "CREATED" if code == 201 else "DUPLICATE"
                        reason = "INVALID_RESPONSE"
                    else:
                        reason = f"HTTP_{code}"
                        retry = code == 429 or 500 <= code < 600
            except (requests.Timeout, requests.ConnectionError) as exc:
                reason = type(exc).__name__
                retry = True
            except (requests.RequestException, OSError) as exc:
                reason = type(exc).__name__
            if not retry or attempt > len(self.retry_delays):
                return False, attempt, code, "", reason
            time.sleep(self.retry_delays[attempt - 1])

    def _run(self):
        with requests.Session() as session:
            while True:
                item = self.queue.get()
                try:
                    if item is None:
                        return
                    data, path = item
                    try:
                        result = self._send(session, data, path)
                    except Exception as exc:
                        result = (False, 0, "", "", type(exc).__name__)
                    self._record(data, path, *result)
                finally:
                    self.queue.task_done()

    def close(self):
        # Called by the producer after all submissions have finished.
        if self.closed:
            return
        self.closed = True
        self.queue.put(None)
        self.thread.join()
        self.log.close()
