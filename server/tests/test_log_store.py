#!/usr/bin/env python3
"""Unit tests for validation, storage, tokens and rate limiting."""
from __future__ import annotations

import contextlib
import copy
import io
import json
import os
import stat
import sys
import tempfile
import unittest
import uuid

SERVER_DIR = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
if SERVER_DIR not in sys.path:
    sys.path.insert(0, SERVER_DIR)

import log_store  # noqa: E402
import mint_config  # noqa: E402

INGEST_TOKEN = "ingest-token-0123456789abcdef"
VIEW_TOKEN = "view-token-0123456789abcdef"


def make_session_id():
    return str(uuid.uuid4())


def make_event(session_id=None, seq=1, *, kind="snapshot"):
    session_id = session_id or make_session_id()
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
                    "detail": "主题 / 配置 / 通知渠道",
                },
                {
                    "id": "page.load",
                    "label": "发起页面加载",
                    "background": False,
                    "status": "RUNNING",
                    "startedAtMs": 124,
                    "endedAtMs": 0,
                    "detail": "",
                },
            ],
        },
    }


class FakeClock:
    def __init__(self, now=1767000000000):
        self.now = now

    def ms(self):
        return int(self.now)

    def mono(self):
        return float(self.now) / 1000.0

    def advance(self, amount):
        self.now += amount


class ValidationTests(unittest.TestCase):
    def test_valid_event_passes_unchanged(self):
        event = make_event()
        self.assertIs(log_store.validate_event(event), event)

    def test_rejects_unknown_and_missing_fields(self):
        event = make_event()
        event["extra"] = 1
        with self.assertRaises(log_store.LogValidationError):
            log_store.validate_event(event)
        event = make_event()
        del event["trace"]
        with self.assertRaises(log_store.LogValidationError):
            log_store.validate_event(event)
        event = make_event()
        event["trace"]["steps"][0]["extra"] = True
        with self.assertRaises(log_store.LogValidationError):
            log_store.validate_event(event)

    def test_rejects_bool_for_int_and_float_for_int(self):
        event = make_event()
        event["seq"] = True
        with self.assertRaises(log_store.LogValidationError):
            log_store.validate_event(event)
        event = make_event()
        event["schemaVersion"] = 1.0
        with self.assertRaises(log_store.LogValidationError):
            log_store.validate_event(event)
        event = make_event()
        event["trace"]["steps"][0]["background"] = 1
        with self.assertRaises(log_store.LogValidationError):
            log_store.validate_event(event)

    def test_rejects_bad_enums_uuid_and_lengths(self):
        cases = []
        event = make_event()
        event["sessionId"] = str(uuid.uuid4()).upper()
        cases.append(event)
        event = make_event()
        event["kind"] = "created"
        cases.append(event)
        event = make_event()
        event["reason"] = "unknown"
        cases.append(event)
        event = make_event()
        event["trace"]["steps"][0]["status"] = "OK"
        cases.append(event)
        event = make_event()
        event["trace"]["steps"][0]["label"] = "x" * 161
        cases.append(event)
        event = make_event()
        event["trace"]["steps"][0]["detail"] = "x" * 257
        cases.append(event)
        event = make_event()
        event["trace"]["steps"] = [copy.deepcopy(event["trace"]["steps"][0]) for _ in range(65)]
        cases.append(event)
        event = make_event()
        event["device"]["model"] = "x" * 65
        cases.append(event)
        for broken in cases:
            with self.assertRaises(log_store.LogValidationError):
                log_store.validate_event(broken)

    def test_rejects_control_characters_and_surrogates(self):
        event = make_event()
        event["trace"]["steps"][0]["detail"] = "line\nbreak"
        with self.assertRaises(log_store.LogValidationError):
            log_store.validate_event(event)
        event = make_event()
        event["trace"]["steps"][0]["label"] = "bad\ud800label"
        with self.assertRaises(log_store.LogValidationError):
            log_store.validate_event(event)

    def test_step_id_pattern_and_empty_text(self):
        event = make_event()
        event["trace"]["steps"][0]["id"] = "script:my script"
        with self.assertRaises(log_store.LogValidationError):
            log_store.validate_event(event)
        event = make_event()
        event["trace"]["steps"][0]["label"] = "   "
        with self.assertRaises(log_store.LogValidationError):
            log_store.validate_event(event)

    def test_strict_json_parser(self):
        self.assertEqual(log_store.parse_json_bytes(b'{"a":1}'), {"a": 1})
        for raw in (
            b'{"a":1,"a":2}',
            b'{"a":NaN}',
            b'{"a":Infinity}',
            b"\xff\xfe",
            b"{not json}",
        ):
            with self.assertRaises(log_store.LogValidationError):
                log_store.parse_json_bytes(raw)


class TokenTests(unittest.TestCase):
    def write_config(self, directory, payload, mode=0o600):
        path = os.path.join(directory, "config.json")
        with open(path, "w", encoding="utf-8") as handle:
            json.dump(payload, handle)
        os.chmod(path, mode)
        return path

    def test_load_tokens_and_compare(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = self.write_config(
                tmp, {"ingestToken": INGEST_TOKEN, "viewToken": VIEW_TOKEN}
            )
            self.assertEqual(
                log_store.load_tokens(path),
                {"ingestToken": INGEST_TOKEN, "viewToken": VIEW_TOKEN},
            )
        self.assertTrue(log_store.token_matches(INGEST_TOKEN, INGEST_TOKEN))
        self.assertFalse(log_store.token_matches(INGEST_TOKEN, VIEW_TOKEN))
        self.assertFalse(log_store.token_matches(INGEST_TOKEN, None))
        self.assertFalse(log_store.token_matches(INGEST_TOKEN, ""))

    def test_invalid_config_does_not_echo_tokens(self):
        with tempfile.TemporaryDirectory() as tmp:
            secret = "short-secret"
            path = self.write_config(
                tmp, {"ingestToken": secret, "viewToken": VIEW_TOKEN}
            )
            with self.assertRaises(log_store.LogConfigError) as caught:
                log_store.load_tokens(path)
            self.assertNotIn(secret, str(caught.exception))
            self.assertNotIn(VIEW_TOKEN, str(caught.exception))
        with self.assertRaises(log_store.LogConfigError):
            log_store.load_tokens("/nonexistent/mwi-log-config.json")

    def test_symlink_config_is_rejected(self):
        with tempfile.TemporaryDirectory() as tmp:
            real = self.write_config(
                tmp, {"ingestToken": INGEST_TOKEN, "viewToken": VIEW_TOKEN}
            )
            link = os.path.join(tmp, "link.json")
            os.symlink(real, link)
            with self.assertRaises(log_store.LogConfigError):
                log_store.load_tokens(link)

    def test_mint_config_is_idempotent_and_quiet(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = os.path.join(tmp, "nested", "mwi-log-config.json")
            out = io.StringIO()
            with contextlib.redirect_stdout(out):
                self.assertEqual(mint_config.main(["mint_config.py", path]), 0)
            self.assertNotIn("Token", out.getvalue())
            self.assertEqual(stat.S_IMODE(os.stat(path).st_mode), 0o600)
            tokens = log_store.load_tokens(path)
            self.assertGreaterEqual(len(tokens["ingestToken"]), 32)
            self.assertNotEqual(tokens["ingestToken"], tokens["viewToken"])
            self.assertNotIn(tokens["ingestToken"], out.getvalue())
            self.assertNotIn(tokens["viewToken"], out.getvalue())
            with open(path, "rb") as handle:
                before = handle.read()
            with contextlib.redirect_stdout(io.StringIO()):
                self.assertEqual(mint_config.main(["mint_config.py", path]), 0)
            with open(path, "rb") as handle:
                self.assertEqual(handle.read(), before)


class RateLimiterTests(unittest.TestCase):
    def test_burst_refill_and_limit(self):
        clock = FakeClock(1000)
        limiter = log_store.RateLimiter(
            per_minute=60, burst=2, clock=clock.mono, idle_seconds=600
        )
        self.assertTrue(limiter.allow("1.2.3.4"))
        self.assertTrue(limiter.allow("1.2.3.4"))
        self.assertFalse(limiter.allow("1.2.3.4"))
        clock.advance(1000)
        self.assertTrue(limiter.allow("1.2.3.4"))
        self.assertFalse(limiter.allow("1.2.3.4"))
        self.assertTrue(limiter.allow("5.6.7.8"))
        clock.advance(100000)
        self.assertTrue(limiter.allow("1.2.3.4"))

    def test_bucket_table_is_bounded(self):
        clock = FakeClock(1000)
        limiter = log_store.RateLimiter(
            per_minute=60,
            burst=1,
            clock=clock.mono,
            idle_seconds=10,
            max_buckets=2,
        )
        self.assertTrue(limiter.allow("a"))
        self.assertTrue(limiter.allow("b"))
        clock.advance(11000)
        self.assertTrue(limiter.allow("c"))


class SessionStoreTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.sessions_dir = os.path.join(self.tmp.name, "logs", "sessions")
        self.clock = FakeClock()
        self.logs = []
        self.store = self.new_store(logger=self.logs.append)

    def new_store(self, *, limits=None, logger=None):
        return log_store.SessionStore(
            self.sessions_dir,
            limits=limits,
            clock_ms=self.clock.ms,
            logger=logger,
        )

    def append(self, store, event):
        return store.append(event["sessionId"], event)

    def test_append_dedup_gap_and_modes(self):
        sid = make_session_id()
        first = make_event(sid, 1, kind="session")
        duplicate, received = self.append(self.store, first)
        self.assertFalse(duplicate)
        self.assertEqual(received, self.clock.ms())

        path = os.path.join(self.store.dir, sid + ".ndjson")
        self.assertEqual(stat.S_IMODE(os.stat(path).st_mode), 0o600)
        self.assertEqual(stat.S_IMODE(os.stat(self.store.dir).st_mode), 0o700)
        with open(path, "r", encoding="utf-8") as handle:
            lines = handle.readlines()
        self.assertEqual(len(lines), 1)
        record = json.loads(lines[0])
        self.assertEqual(record["receivedAtEpochMs"], self.clock.ms())
        self.assertEqual(record["event"], first)

        duplicate, received = self.append(self.store, first)
        self.assertTrue(duplicate)
        self.assertIsNone(received)
        self.clock.advance(1000)
        third = make_event(sid, 3)
        duplicate, _ = self.append(self.store, third)
        self.assertFalse(duplicate)
        with open(path, "r", encoding="utf-8") as handle:
            self.assertEqual(len(handle.readlines()), 2)

        detail = self.store.get_detail(sid)
        self.assertEqual(detail["session"]["eventCount"], 2)
        self.assertEqual(detail["session"]["lastSeq"], 3)
        self.assertEqual(detail["latest"]["event"], third)
        self.assertEqual(detail["serverNowEpochMs"], self.clock.ms())

        # A lower seq is also a duplicate and must not overwrite the latest state.
        duplicate, _ = self.append(self.store, first)
        self.assertTrue(duplicate)
        self.assertEqual(self.store.get_detail(sid)["latest"]["event"], third)

    def test_rejects_session_id_mismatch(self):
        event = make_event(make_session_id(), 1)
        with self.assertRaises(log_store.LogValidationError):
            self.store.append(make_session_id(), event)
        with self.assertRaises(log_store.LogValidationError):
            self.store.append("not-a-uuid", event)

    def test_reload_restores_sessions_and_truncates_corrupt_tail(self):
        sid = make_session_id()
        for seq in (1, 3, 5):
            event = make_event(sid, seq)
            self.append(self.store, event)
        path = os.path.join(self.store.dir, sid + ".ndjson")
        with open(path, "ab") as handle:
            handle.write(b'{"receivedAtEpochMs":')

        reloaded = self.new_store(logger=self.logs.append)
        detail = reloaded.get_detail(sid)
        self.assertEqual(detail["session"]["eventCount"], 3)
        self.assertEqual(detail["session"]["lastSeq"], 5)
        self.assertIn("truncated", "\n".join(self.logs))
        # The truncated file is writable again and old seqs still dedupe.
        self.assertTrue(self.append(reloaded, make_event(sid, 5))[0])
        self.assertFalse(self.append(reloaded, make_event(sid, 6))[0])
        again = self.new_store(logger=self.logs.append)
        self.assertEqual(again.get_detail(sid)["session"]["eventCount"], 4)

    def test_empty_corrupt_file_is_removed(self):
        sid = make_session_id()
        os.makedirs(self.store.dir, exist_ok=True)
        path = os.path.join(self.store.dir, sid + ".ndjson")
        with open(path, "w", encoding="utf-8") as handle:
            handle.write("garbage\n")
        reloaded = self.new_store()
        self.assertIsNone(reloaded.get_detail(sid))
        self.assertFalse(os.path.exists(path))

    def test_event_limit_and_duplicate_precedence(self):
        limits = log_store.Limits(
            max_events_per_session=2,
            max_sessions=10,
            max_total_bytes=10 ** 6,
            retention_ms=10 ** 9,
        )
        store = self.new_store(limits=limits)
        sid = make_session_id()
        self.append(store, make_event(sid, 1))
        self.append(store, make_event(sid, 2))
        self.assertTrue(self.append(store, make_event(sid, 1))[0])
        with self.assertRaises(log_store.LogCapacityError) as caught:
            self.append(store, make_event(sid, 3))
        self.assertEqual(caught.exception.scope, "session")
        self.assertEqual(store.get_detail(sid)["session"]["eventCount"], 2)

    def test_retention_prunes_old_sessions(self):
        limits = log_store.Limits(
            max_events_per_session=10,
            max_sessions=10,
            max_total_bytes=10 ** 6,
            retention_ms=1000,
        )
        store = self.new_store(limits=limits)
        old_sid = make_session_id()
        self.append(store, make_event(old_sid, 1))
        self.clock.advance(2000)
        new_sid = make_session_id()
        self.append(store, make_event(new_sid, 1))
        self.assertIsNone(store.get_detail(old_sid))
        self.assertIsNotNone(store.get_detail(new_sid))
        self.assertFalse(
            os.path.exists(os.path.join(store.dir, old_sid + ".ndjson"))
        )

    def test_session_limit_evicts_oldest(self):
        limits = log_store.Limits(
            max_events_per_session=10,
            max_sessions=2,
            max_total_bytes=10 ** 6,
            retention_ms=10 ** 9,
        )
        store = self.new_store(limits=limits)
        ids = []
        for _ in range(3):
            sid = make_session_id()
            ids.append(sid)
            self.clock.advance(10)
            self.append(store, make_event(sid, 1))
        self.assertIsNone(store.get_detail(ids[0]))
        self.assertIsNotNone(store.get_detail(ids[1]))
        self.assertIsNotNone(store.get_detail(ids[2]))
        self.assertEqual(len(store.list_summaries()), 2)
        # list is newest first
        self.assertEqual(store.list_summaries()[0]["sessionId"], ids[2])

    def test_total_byte_limit_evicts_oldest_other_session(self):
        event = make_event(make_session_id(), 1)
        event["trace"]["steps"][0]["detail"] = "x" * 256
        record = {"receivedAtEpochMs": self.clock.ms(), "event": event}
        size = len(
            json.dumps(record, ensure_ascii=False, separators=(",", ":")).encode(
                "utf-8"
            )
        ) + 1
        limits = log_store.Limits(
            max_events_per_session=10,
            max_sessions=10,
            max_total_bytes=size + 10,
            retention_ms=10 ** 9,
        )
        store = self.new_store(limits=limits)
        sid_a = event["sessionId"]
        self.append(store, event)
        event_b = make_event(make_session_id(), 1)
        event_b["trace"]["steps"][0]["detail"] = "x" * 256
        self.clock.advance(10)
        self.append(store, event_b)
        self.assertIsNone(store.get_detail(sid_a))
        self.assertIsNotNone(store.get_detail(event_b["sessionId"]))

    def test_detail_summary_for_complete_trace(self):
        sid = make_session_id()
        event = make_event(sid, 1, kind="session")
        self.append(self.store, event)
        event = make_event(sid, 2, kind="complete")
        event["trace"]["completed"] = True
        event["trace"]["finishedAtMs"] = 350
        event["trace"]["totalMs"] = 250
        event["trace"]["steps"][0]["status"] = "FAILED"
        event["trace"]["steps"][1]["status"] = "DONE"
        event["trace"]["steps"][1]["endedAtMs"] = 200
        self.append(self.store, event)
        summaries = self.store.list_summaries()
        self.assertEqual(len(summaries), 1)
        summary = summaries[0]
        self.assertTrue(summary["completed"])
        self.assertEqual(summary["failedStepCount"], 1)
        self.assertEqual(summary["runningStepCount"], 0)
        self.assertEqual(summary["lastSeq"], 2)
        self.assertEqual(summary["eventCount"], 2)
        self.assertEqual(summary["totalMs"], 250)


if __name__ == "__main__":
    unittest.main()
