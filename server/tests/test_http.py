#!/usr/bin/env python3
"""HTTP contract tests: update channel regression, log API, viewer, limits."""
from __future__ import annotations

import http.client
import json
import os
import socket
import sys
import tempfile
import threading
import unittest
import uuid

SERVER_DIR = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
if SERVER_DIR not in sys.path:
    sys.path.insert(0, SERVER_DIR)

import log_store  # noqa: E402
import mwi_http  # noqa: E402

INGEST = "test-ingest-token-0123456789"
VIEW = "test-view-token-0123456789"
UNKNOWN_UUID = "00000000-0000-4000-8000-000000000000"
MANIFEST = b'{"versionCode":17,"versionName":"1.5.0"}'
APK_BYTES = b"PK\x03\x04fake-apk-for-tests"


def make_event(session_id=None, seq=1, kind="snapshot"):
    session_id = session_id or str(uuid.uuid4())
    return {
        "schemaVersion": 1,
        "sessionId": session_id,
        "seq": seq,
        "kind": kind,
        "sentAtEpochMs": 1767000000100,
        "reason": "cold_start",
        "app": {"versionName": "1.5.0", "versionCode": 17},
        "device": {
            "manufacturer": "Google",
            "model": "sdk_gphone64_x86_64",
            "androidRelease": "15",
            "sdkInt": 35,
        },
        "trace": {
            "startedAtEpochMs": 1767000000000,
            "startedAtMs": 100,
            "finishedAtMs": 0,
            "completed": False,
            "totalMs": 50,
            "steps": [
                {
                    "id": "app.init",
                    "label": "应用初始化",
                    "background": False,
                    "status": "DONE",
                    "startedAtMs": 100,
                    "endedAtMs": 123,
                    "detail": "主题 / 配置 / 通知通道",
                }
            ],
        },
    }


class Harness:
    def __init__(
        self,
        *,
        config=True,
        limits=None,
        rate_limiter=None,
    ):
        self.tmp = tempfile.TemporaryDirectory()
        self.root = self.tmp.name
        self.update_dir = os.path.join(self.root, "mwi")
        os.makedirs(self.update_dir)
        with open(os.path.join(self.update_dir, "update.json"), "wb") as handle:
            handle.write(MANIFEST)
        with open(
            os.path.join(self.update_dir, "mwi-shell-1.5.0.apk"), "wb"
        ) as handle:
            handle.write(APK_BYTES)
        self.config_path = os.path.join(self.root, "mwi-log-config.json")
        if config:
            with open(self.config_path, "w", encoding="utf-8") as handle:
                json.dump({"ingestToken": INGEST, "viewToken": VIEW}, handle)
            os.chmod(self.config_path, 0o600)
        self.logs = []
        self.original_log = mwi_http.log
        mwi_http.log = self.logs.append
        self.server = mwi_http.UpdateHTTPServer(
            ("127.0.0.1", 0),
            mwi_http.UpdateHandler,
            update_dir=self.update_dir,
            sessions_dir=os.path.join(self.root, "logs", "sessions"),
            config_path=self.config_path,
            viewer_dir=os.path.join(SERVER_DIR, "viewer"),
            limits=limits,
            rate_limiter=rate_limiter,
        )
        self.port = self.server.server_address[1]
        self.thread = threading.Thread(
            target=self.server.serve_forever,
            kwargs={"poll_interval": 0.05},
            daemon=True,
        )
        self.thread.start()

    def close(self):
        self.server.shutdown()
        self.server.server_close()
        self.thread.join(timeout=5)
        mwi_http.log = self.original_log
        self.tmp.cleanup()

    def request(self, method, path, *, headers=None, body=None):
        conn = http.client.HTTPConnection("127.0.0.1", self.port, timeout=5)
        try:
            conn.request(method, path, body=body, headers=headers or {})
            response = conn.getresponse()
            data = response.read()
            return response.status, dict(response.getheaders()), data
        finally:
            conn.close()

    def raw(self, payload):
        with socket.create_connection(("127.0.0.1", self.port), timeout=5) as sock:
            sock.sendall(payload)
            sock.shutdown(socket.SHUT_WR)
            chunks = []
            while True:
                chunk = sock.recv(65536)
                if not chunk:
                    break
                chunks.append(chunk)
        raw = b"".join(chunks)
        head, _, body = raw.partition(b"\r\n\r\n")
        lines = head.split(b"\r\n")
        status = int(lines[0].split(b" ", 2)[1])
        headers = {}
        for line in lines[1:]:
            key, _, value = line.partition(b":")
            headers[key.decode("latin-1").strip().lower()] = value.decode(
                "latin-1"
            ).strip()
        return status, headers, body

    def post_event(self, event, *, token=INGEST, extra_headers=None):
        payload = json.dumps(event, ensure_ascii=False).encode("utf-8")
        headers = {
            "Authorization": "Bearer " + token,
            "Content-Type": "application/json; charset=utf-8",
            "Accept": "application/json",
        }
        headers.update(extra_headers or {})
        return self.request(
            "POST",
            "/logs/api/sessions/" + event["sessionId"] + "/events",
            headers=headers,
            body=payload,
        )

    def post_raw_body(self, session_id, body, extra_headers=None):
        headers = {
            "Authorization": "Bearer " + INGEST,
            "Content-Type": "application/json",
        }
        headers.update(extra_headers or {})
        return self.request(
            "POST",
            "/logs/api/sessions/" + session_id + "/events",
            headers=headers,
            body=body,
        )

    def view_headers(self):
        return {"Authorization": "Bearer " + VIEW, "Accept": "application/json"}

    def ingest_headers(self):
        return {"Authorization": "Bearer " + INGEST, "Accept": "application/json"}


class HttpTestCase(unittest.TestCase):
    harness_kwargs = {}

    def setUp(self):
        self.harness = Harness(**self.harness_kwargs)
        self.addCleanup(self.harness.close)

    def get(self, path, *, method="GET", headers=None, body=None):
        return self.harness.request(
            method, path, headers=headers, body=body
        )


class UpdateChannelTests(HttpTestCase):
    def test_manifest_get_and_head(self):
        status, headers, body = self.get("/mwi/update.json")
        self.assertEqual(status, 200)
        self.assertEqual(body, MANIFEST)
        self.assertEqual(headers["Content-Type"], "application/json; charset=utf-8")
        self.assertEqual(headers["Content-Length"], str(len(MANIFEST)))
        self.assertEqual(headers["Cache-Control"], "no-store")
        self.assertEqual(headers["X-Content-Type-Options"], "nosniff")

        status, headers, body = self.get("/mwi/update.json", method="HEAD")
        self.assertEqual(status, 200)
        self.assertEqual(body, b"")
        self.assertEqual(headers["Content-Length"], str(len(MANIFEST)))

    def test_apk_get(self):
        status, headers, body = self.get("/mwi/mwi-shell-1.5.0.apk")
        self.assertEqual(status, 200)
        self.assertEqual(body, APK_BYTES)
        self.assertEqual(
            headers["Content-Type"], "application/vnd.android.package-archive"
        )

    def test_update_contract_regressions(self):
        self.assertEqual(self.get("/mwi/")[0], 404)
        self.assertEqual(self.get("/mwi/readme.txt")[0], 404)
        self.assertEqual(self.get("/")[0], 404)
        self.assertEqual(self.get("/mwi/../.ssh")[0], 403)
        self.assertEqual(self.get("/mwi/%2e%2e/%2e%2e/.ssh")[0], 403)
        self.assertEqual(self.get("/mwi/..%2f.ssh")[0], 403)

        status, headers, _ = self.get("/mwi/update.json", method="POST")
        self.assertEqual(status, 405)
        self.assertEqual(headers["Allow"], "GET, HEAD")

    def test_update_path_cannot_read_logs(self):
        sid = str(uuid.uuid4())
        event = make_event(sid, 1)
        self.assertEqual(self.harness.post_event(event)[0], 202)
        self.assertIn(self.get("/mwi/../../logs/sessions/" + sid + ".ndjson")[0], (403, 404))
        self.assertEqual(self.get("/mwi/../mwi-log-config.json")[0], 403)


class ViewerTests(HttpTestCase):
    def test_public_viewer_assets_and_redirect(self):
        status, headers, _ = self.get("/logs")
        self.assertEqual(status, 302)
        self.assertEqual(headers["Location"], "/logs/")

        status, headers, body = self.get("/logs/")
        self.assertEqual(status, 200)
        self.assertEqual(headers["Content-Type"], "text/html; charset=utf-8")
        self.assertIn("default-src 'self'", headers["Content-Security-Policy"])
        self.assertEqual(headers["X-Frame-Options"], "DENY")
        self.assertIn("MWI 启动日志".encode("utf-8"), body)
        self.assertNotIn(INGEST.encode(), body)
        self.assertNotIn(VIEW.encode(), body)

        status, headers, _ = self.get("/logs/app.js")
        self.assertEqual(status, 200)
        self.assertEqual(headers["Content-Type"], "text/javascript; charset=utf-8")
        status, headers, _ = self.get("/logs/style.css")
        self.assertEqual(status, 200)
        self.assertEqual(headers["Content-Type"], "text/css; charset=utf-8")

    def test_viewer_rejects_bad_paths_and_methods(self):
        self.assertEqual(self.get("/logs/nope")[0], 404)
        self.assertEqual(self.get("/logs/../mwi/update.json")[0], 403)
        self.assertEqual(self.get("/logs/%2e%2e/%2e%2e/.ssh")[0], 403)
        status, headers, _ = self.get("/logs/", method="POST")
        self.assertEqual(status, 405)
        self.assertEqual(headers["Allow"], "GET, HEAD")
        status, headers, _ = self.get("/logs/", method="PUT")
        self.assertEqual(status, 405)
        self.assertEqual(headers["Allow"], "GET, HEAD")

    def test_log_api_requires_tokens(self):
        status, headers, body = self.get("/logs/api/sessions")
        self.assertEqual(status, 401)
        self.assertIn("Bearer", headers["WWW-Authenticate"])
        self.assertFalse(json.loads(body)["ok"])

        status, _, _ = self.get(
            "/logs/api/sessions", headers={"Authorization": "Bearer wrong-token"}
        )
        self.assertEqual(status, 401)
        status, _, _ = self.get(
            "/logs/api/sessions", headers={"Authorization": "Basic dXNlcjpwYXNz"}
        )
        self.assertEqual(status, 401)
        status, _, _ = self.get("/logs/api/sessions", headers=self.harness.ingest_headers())
        self.assertEqual(status, 401)
        status, _, _ = self.get(
            "/logs/api/sessions/" + UNKNOWN_UUID, headers=self.harness.view_headers()
        )
        self.assertEqual(status, 404)

    def test_head_list_has_length_and_no_body(self):
        status, headers, body = self.get(
            "/logs/api/sessions", method="HEAD", headers=self.harness.view_headers()
        )
        self.assertEqual(status, 200)
        self.assertEqual(body, b"")
        self.assertGreater(int(headers["Content-Length"]), 0)


class LogIngestTests(HttpTestCase):
    def test_ingest_query_and_detail(self):
        sid = str(uuid.uuid4())
        event = make_event(sid, 1, kind="session")
        status, headers, body = self.harness.post_event(event)
        self.assertEqual(status, 202)
        payload = json.loads(body)
        self.assertTrue(payload["ok"])
        self.assertFalse(payload["duplicate"])
        self.assertEqual(headers["Cache-Control"], "no-store")

        path = os.path.join(
            self.harness.root, "logs", "sessions", sid + ".ndjson"
        )
        with open(path, "r", encoding="utf-8") as handle:
            lines = handle.readlines()
        self.assertEqual(len(lines), 1)
        stored = json.loads(lines[0])
        self.assertEqual(stored["event"], event)
        self.assertIn("receivedAtEpochMs", stored)

        status, _, body = self.harness.post_event(event)
        self.assertEqual(status, 200)
        self.assertTrue(json.loads(body)["duplicate"])
        with open(path, "r", encoding="utf-8") as handle:
            self.assertEqual(len(handle.readlines()), 1)

        second = make_event(sid, 2)
        second["trace"]["completed"] = True
        second["trace"]["finishedAtMs"] = 220
        second["trace"]["totalMs"] = 120
        self.assertEqual(self.harness.post_event(second, extra_headers={})[0], 202)

        status, headers, body = self.get(
            "/logs/api/sessions", headers=self.harness.view_headers()
        )
        self.assertEqual(status, 200)
        listing = json.loads(body)
        self.assertTrue(listing["ok"])
        self.assertEqual(len(listing["sessions"]), 1)
        summary = listing["sessions"][0]
        self.assertEqual(summary["sessionId"], sid)
        self.assertEqual(summary["eventCount"], 2)
        self.assertEqual(summary["lastSeq"], 2)
        self.assertTrue(summary["completed"])
        self.assertEqual(summary["totalMs"], 120)
        self.assertIn("serverNowEpochMs", listing)

        status, _, body = self.get(
            "/logs/api/sessions/" + sid, headers=self.harness.view_headers()
        )
        self.assertEqual(status, 200)
        detail = json.loads(body)
        self.assertTrue(detail["ok"])
        self.assertEqual(detail["session"]["sessionId"], sid)
        self.assertEqual(detail["latest"]["event"]["seq"], 2)
        self.assertTrue(detail["latest"]["event"]["trace"]["completed"])
        self.assertIn("serverNowEpochMs", detail)

    def test_ingest_auth(self):
        sid = str(uuid.uuid4())
        event = make_event(sid, 1)
        status, _, _ = self.harness.post_event(event, token="wrong-token")
        self.assertEqual(status, 401)
        status, _, _ = self.harness.post_event(event, token=VIEW)
        self.assertEqual(status, 401)
        status, _, _ = self.harness.request(
            "POST",
            "/logs/api/sessions/" + sid + "/events",
            headers={
                "Content-Type": "application/json",
                "Authorization": "Bearer " + INGEST,
            },
            body=json.dumps(event).encode(),
        )
        self.assertEqual(status, 202)

    def test_ingest_path_mismatch_and_invalid_events(self):
        sid = str(uuid.uuid4())
        other = make_event(str(uuid.uuid4()), 1)
        status, _, body = self.harness.post_event(other)
        # The request goes to other's path, so it is valid. Now force a mismatch.
        self.assertEqual(status, 202)
        mismatched = make_event(str(uuid.uuid4()), 1)
        status, _, body = self.harness.request(
            "POST",
            "/logs/api/sessions/" + sid + "/events",
            headers={
                "Authorization": "Bearer " + INGEST,
                "Content-Type": "application/json",
            },
            body=json.dumps(mismatched).encode(),
        )
        self.assertEqual(status, 400)
        self.assertEqual(json.loads(body)["error"], "invalid_payload")

        bad = make_event(sid, 1)
        bad["extra"] = True
        status, _, _ = self.harness.post_raw_body(sid, json.dumps(bad).encode())
        self.assertEqual(status, 400)

        bad = make_event(sid, True)
        status, _, _ = self.harness.post_raw_body(sid, json.dumps(bad).encode())
        self.assertEqual(status, 400)

        status, _, _ = self.harness.post_raw_body(sid, b"{not json")
        self.assertEqual(status, 400)

        status, _, _ = self.get(
            "/logs/api/sessions/not-a-uuid", headers=self.harness.view_headers()
        )
        self.assertEqual(status, 404)
        status, _, _ = self.get(
            "/logs/api/sessions/" + UNKNOWN_UUID,
            headers=self.harness.view_headers(),
        )
        self.assertEqual(status, 404)

    def test_ingest_framing_and_content_type(self):
        sid = str(uuid.uuid4())
        event = make_event(sid, 1)
        body = json.dumps(event).encode()

        status, _, _ = self.harness.post_raw_body(
            sid, body, {"Content-Type": "text/plain"}
        )
        self.assertEqual(status, 415)

        status, _, body = self.harness.post_raw_body(
            sid, body, {"Content-Type": "application/json; charset=utf-8"}
        )
        self.assertEqual(status, 202)

        path = "/logs/api/sessions/" + sid + "/events"
        auth = "Authorization: Bearer " + INGEST + "\r\n"

        # Missing Content-Length.
        payload = (
            "POST " + path + " HTTP/1.1\r\nHost: test\r\n" + auth
            + "Content-Type: application/json\r\nConnection: close\r\n\r\n"
        ).encode("ascii")
        self.assertEqual(self.harness.raw(payload)[0], 411)

        # Transfer-Encoding is rejected (no chunked bodies).
        payload = (
            "POST " + path + " HTTP/1.1\r\nHost: test\r\n" + auth
            + "Content-Type: application/json\r\nTransfer-Encoding: chunked\r\n"
            + "Connection: close\r\n\r\n0\r\n\r\n"
        ).encode("ascii")
        self.assertEqual(self.harness.raw(payload)[0], 411)

        # Oversized Content-Length is rejected before the body is read.
        payload = (
            "POST " + path + " HTTP/1.1\r\nHost: test\r\n" + auth
            + "Content-Type: application/json\r\nContent-Length: 65537\r\n"
            + "Connection: close\r\n\r\n"
        ).encode("ascii")
        self.assertEqual(self.harness.raw(payload)[0], 413)

        payload = (
            "POST " + path + " HTTP/1.1\r\nHost: test\r\n" + auth
            + "Content-Type: application/json\r\nContent-Length: 2\r\n"
            + "Content-Length: 2\r\nConnection: close\r\n\r\n{}"
        ).encode("ascii")
        self.assertEqual(self.harness.raw(payload)[0], 400)

        payload = (
            "POST " + path + " HTTP/1.1\r\nHost: test\r\n" + auth
            + "Content-Type: application/json\r\nContent-Length: nope\r\n"
            + "Connection: close\r\n\r\n"
        ).encode("ascii")
        self.assertEqual(self.harness.raw(payload)[0], 400)

    def test_ingest_methods(self):
        sid = str(uuid.uuid4())
        path = "/logs/api/sessions/" + sid + "/events"
        status, headers, _ = self.get(path, headers=self.harness.ingest_headers())
        self.assertEqual(status, 405)
        self.assertEqual(headers["Allow"], "POST")
        status, headers, _ = self.get("/logs/api/sessions", method="POST")
        self.assertEqual(status, 405)
        self.assertEqual(headers["Allow"], "GET, HEAD")
        status, headers, _ = self.get(path, method="PUT")
        self.assertEqual(status, 405)
        self.assertEqual(headers["Allow"], "POST")

    def test_tokens_never_appear_in_access_logs(self):
        sid = str(uuid.uuid4())
        event = make_event(sid, 1)
        self.assertEqual(self.harness.post_event(event)[0], 202)
        query_secret = "query-secret-0123456789"
        self.assertEqual(
            self.get(
                "/logs/api/sessions?token=" + query_secret + "&x=1",
                headers=self.harness.view_headers(),
            )[0],
            200,
        )
        self.assertEqual(
            self.get(
                "/logs/api/sessions/" + sid, headers=self.harness.view_headers()
            )[0],
            200,
        )
        joined = "\n".join(self.harness.logs)
        self.assertIn("ACCESS", joined)
        for secret in (INGEST, VIEW, query_secret):
            self.assertNotIn(secret, joined)
        self.assertNotIn("Authorization", joined)
        self.assertIn('path="/logs/api/sessions"', joined)


class LogLimitTests(unittest.TestCase):
    def test_session_event_limit_http(self):
        limits = log_store.Limits(
            max_events_per_session=1,
            max_sessions=10,
            max_total_bytes=10 ** 6,
            retention_ms=10 ** 9,
        )
        harness = Harness(limits=limits)
        self.addCleanup(harness.close)
        sid = str(uuid.uuid4())
        self.assertEqual(harness.post_event(make_event(sid, 1))[0], 202)
        self.assertEqual(harness.post_event(make_event(sid, 1))[0], 200)
        status, _, body = harness.post_event(make_event(sid, 2))
        self.assertEqual(status, 409)
        self.assertEqual(json.loads(body)["error"], "session_limit_reached")

    def test_rate_limit_http(self):
        limiter = log_store.RateLimiter(per_minute=60, burst=2)
        harness = Harness(rate_limiter=limiter)
        self.addCleanup(harness.close)
        sid = str(uuid.uuid4())
        self.assertEqual(harness.post_event(make_event(sid, 1))[0], 202)
        self.assertEqual(harness.post_event(make_event(sid, 2))[0], 202)
        status, _, body = harness.post_event(make_event(sid, 3))
        self.assertEqual(status, 429)
        self.assertEqual(json.loads(body)["error"], "rate_limited")

    def test_missing_config_keeps_update_channel_alive(self):
        harness = Harness(config=False)
        self.addCleanup(harness.close)
        self.assertEqual(
            harness.request("GET", "/mwi/update.json")[0],
            200,
        )
        self.assertEqual(harness.request("GET", "/logs/")[0], 200)
        status, _, body = harness.request("GET", "/logs/api/sessions")
        self.assertEqual(status, 503)
        self.assertEqual(json.loads(body)["error"], "log_service_unavailable")
        sid = str(uuid.uuid4())
        self.assertEqual(harness.post_event(make_event(sid, 1))[0], 503)
        self.assertTrue(any("ERROR log-config" in line for line in harness.logs))


if __name__ == "__main__":
    unittest.main()
