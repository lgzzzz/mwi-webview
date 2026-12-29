#!/usr/bin/env python3
"""Validation, bounded storage and access helpers for MWI startup logs.

Only the Python standard library is used so the server runs on the stock
interpreter of the remote host.  Event semantics live in the schema below; the
HTTP layer in :mod:`mwi_http` is responsible for routing, authentication and
HTTP status codes.

Stored format (one JSON object per line, append-only)::

    {"receivedAtEpochMs": 1730000000000, "event": { ...validated event... }}
"""
from __future__ import annotations

import errno
import hmac
import json
import os
import re
import stat
import threading
import time
from dataclasses import dataclass
from typing import Any, Callable, Dict, List, Optional, Tuple

MAX_EVENT_BYTES = 64 * 1024
MAX_STEPS = 64
MAX_EVENTS_PER_SESSION = 200
MAX_SESSIONS = 200
MAX_TOTAL_BYTES = 64 * 1024 * 1024
RETENTION_MS = 14 * 24 * 60 * 60 * 1000

MAX_STEP_ID_LEN = 64
MAX_LABEL_LEN = 160
MAX_DETAIL_LEN = 256
MAX_META_LEN = 64
MAX_TOKEN_LEN = 256
MIN_TOKEN_LEN = 16
MAX_EPOCH_MS = 4102444800000  # 2100-01-01T00:00:00Z
MAX_ELAPSED_MS = 1000000000000
MAX_SEQ = 2147483647

UUID_V4_RE = re.compile(
    r"^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$"
)
STEP_ID_RE = re.compile(r"^[A-Za-z0-9_.:-]+$")
TOKEN_RE = re.compile(r"^[A-Za-z0-9._~-]+$")
SESSION_FILE_RE = re.compile(
    r"^([0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12})\.ndjson$"
)

KINDS = ("session", "snapshot", "complete")
STEP_STATUSES = ("PENDING", "RUNNING", "DONE", "FAILED", "SKIPPED")
REASONS = (
    "cold_start",
    "activity_recreated",
    "reload",
    "renderer_rebuild",
    "restart",
)

_EVENT_KEYS = (
    "schemaVersion",
    "sessionId",
    "seq",
    "kind",
    "sentAtEpochMs",
    "reason",
    "app",
    "device",
    "trace",
)
_APP_KEYS = ("versionName", "versionCode")
_DEVICE_KEYS = ("manufacturer", "model", "androidRelease", "sdkInt")
_TRACE_KEYS = (
    "startedAtEpochMs",
    "startedAtMs",
    "finishedAtMs",
    "completed",
    "totalMs",
    "steps",
)
_STEP_KEYS = (
    "id",
    "label",
    "background",
    "status",
    "startedAtMs",
    "endedAtMs",
    "detail",
)
_RECORD_KEYS = ("receivedAtEpochMs", "event")
_CONFIG_KEYS = ("ingestToken", "viewToken")


class LogValidationError(ValueError):
    """The uploaded event (or JSON request) does not match the schema."""


class LogCapacityError(Exception):
    """A per-session or global storage limit would be exceeded."""

    def __init__(self, message: str, *, scope: str = "storage") -> None:
        super().__init__(message)
        self.scope = scope


class LogStorageError(Exception):
    """The log file could not be read or written."""


class LogConfigError(Exception):
    """The token configuration file is missing or invalid."""


def _fail(where: str, message: str) -> None:
    raise LogValidationError(f"{where}: {message}")


def _exact_dict(value: Any, where: str, keys: Tuple[str, ...]) -> Dict[str, Any]:
    if type(value) is not dict:
        _fail(where, "must be an object")
    expected = set(keys)
    actual = set(value.keys())
    if actual != expected:
        missing = sorted(expected - actual)
        extra = sorted(actual - expected)
        parts = []
        if missing:
            parts.append("missing " + ",".join(missing))
        if extra:
            parts.append("unknown " + ",".join(extra))
        _fail(where, "; ".join(parts))
    return value


def _integer(value: Any, where: str, minimum: int, maximum: int) -> int:
    if type(value) is not int:
        _fail(where, "must be an integer")
    if value < minimum or value > maximum:
        _fail(where, f"must be between {minimum} and {maximum}")
    return value


def _boolean(value: Any, where: str) -> bool:
    if type(value) is not bool:
        _fail(where, "must be a boolean")
    return value


def _text(
    value: Any,
    where: str,
    limit: int,
    *,
    allow_empty: bool = False,
    pattern: Optional[re.Pattern] = None,
) -> str:
    if type(value) is not str:
        _fail(where, "must be a string")
    if len(value) > limit:
        _fail(where, f"must be at most {limit} characters")
    if not allow_empty and not value.strip():
        _fail(where, "must not be empty")
    for char in value:
        code = ord(char)
        if code < 0x20 or code == 0x7F or 0xD800 <= code <= 0xDFFF:
            _fail(where, "contains a control character")
    if pattern is not None and pattern.fullmatch(value) is None:
        _fail(where, "has an invalid format")
    return value


def _enum(value: Any, where: str, allowed: Tuple[str, ...]) -> str:
    if type(value) is not str or value not in allowed:
        _fail(where, "has an unsupported value")
    return value


def _epoch_ms(value: Any, where: str) -> int:
    return _integer(value, where, 1, MAX_EPOCH_MS)


def validate_event(event: Any) -> Dict[str, Any]:
    """Validate one upload event and return it unchanged.

    The validation is intentionally strict: unknown fields, wrong JSON types
    (including bool for int and floats for ints), control characters and
    oversized strings are all rejected.  Duplicate JSON keys are rejected by
    :func:`parse_json_bytes` before this function runs.
    """
    obj = _exact_dict(event, "event", _EVENT_KEYS)
    if type(obj["schemaVersion"]) is not int or obj["schemaVersion"] != 1:
        _fail("event.schemaVersion", "must be 1")
    session_id = obj["sessionId"]
    if type(session_id) is not str or UUID_V4_RE.fullmatch(session_id) is None:
        _fail("event.sessionId", "must be a lowercase UUID v4")
    _integer(obj["seq"], "event.seq", 1, MAX_SEQ)
    _enum(obj["kind"], "event.kind", KINDS)
    _epoch_ms(obj["sentAtEpochMs"], "event.sentAtEpochMs")
    _enum(obj["reason"], "event.reason", REASONS)

    app = _exact_dict(obj["app"], "event.app", _APP_KEYS)
    _text(app["versionName"], "event.app.versionName", MAX_META_LEN)
    _integer(app["versionCode"], "event.app.versionCode", 1, 2147483647)

    device = _exact_dict(obj["device"], "event.device", _DEVICE_KEYS)
    _text(device["manufacturer"], "event.device.manufacturer", MAX_META_LEN)
    _text(device["model"], "event.device.model", MAX_META_LEN)
    _text(device["androidRelease"], "event.device.androidRelease", MAX_META_LEN)
    _integer(device["sdkInt"], "event.device.sdkInt", 1, 1000)

    trace = _exact_dict(obj["trace"], "event.trace", _TRACE_KEYS)
    _epoch_ms(trace["startedAtEpochMs"], "event.trace.startedAtEpochMs")
    _integer(trace["startedAtMs"], "event.trace.startedAtMs", 0, MAX_ELAPSED_MS)
    _integer(trace["finishedAtMs"], "event.trace.finishedAtMs", 0, MAX_ELAPSED_MS)
    _boolean(trace["completed"], "event.trace.completed")
    _integer(trace["totalMs"], "event.trace.totalMs", 0, MAX_ELAPSED_MS)
    steps = trace["steps"]
    if type(steps) is not list:
        _fail("event.trace.steps", "must be an array")
    if len(steps) > MAX_STEPS:
        _fail("event.trace.steps", f"must contain at most {MAX_STEPS} items")
    for index, step in enumerate(steps):
        where = f"event.trace.steps[{index}]"
        item = _exact_dict(step, where, _STEP_KEYS)
        _text(
            item["id"],
            where + ".id",
            MAX_STEP_ID_LEN,
            pattern=STEP_ID_RE,
        )
        _text(item["label"], where + ".label", MAX_LABEL_LEN)
        _boolean(item["background"], where + ".background")
        _enum(item["status"], where + ".status", STEP_STATUSES)
        _integer(item["startedAtMs"], where + ".startedAtMs", 0, MAX_ELAPSED_MS)
        _integer(item["endedAtMs"], where + ".endedAtMs", 0, MAX_ELAPSED_MS)
        _text(
            item["detail"],
            where + ".detail",
            MAX_DETAIL_LEN,
            allow_empty=True,
        )
    return obj


def validate_stored_record(record: Any, session_id: str) -> Tuple[int, Dict[str, Any]]:
    obj = _exact_dict(record, "record", _RECORD_KEYS)
    received_at = _epoch_ms(obj["receivedAtEpochMs"], "record.receivedAtEpochMs")
    event = validate_event(obj["event"])
    if event["sessionId"] != session_id:
        _fail("record.event.sessionId", "does not match its file name")
    return received_at, event


def _reject_constant(value: str) -> None:
    raise LogValidationError(f"invalid JSON constant: {value}")


def _no_duplicate_keys(pairs: List[Tuple[str, Any]]) -> Dict[str, Any]:
    result: Dict[str, Any] = {}
    for key, value in pairs:
        if key in result:
            raise LogValidationError("duplicate JSON key: " + key[:64])
        result[key] = value
    return result


def parse_json_bytes(data: bytes) -> Any:
    """Decode UTF-8 JSON strictly (no duplicate keys, NaN or Infinity)."""
    try:
        text = data.decode("utf-8")
    except UnicodeDecodeError:
        raise LogValidationError("body is not valid UTF-8")
    try:
        return json.loads(
            text,
            object_pairs_hook=_no_duplicate_keys,
            parse_constant=_reject_constant,
        )
    except LogValidationError:
        raise
    except (ValueError, RecursionError):
        raise LogValidationError("body is not valid JSON")


def load_tokens(path: str) -> Dict[str, str]:
    """Load the two API tokens; error messages never include file contents."""
    flags = os.O_RDONLY | getattr(os, "O_NOFOLLOW", 0) | getattr(os, "O_CLOEXEC", 0)
    try:
        fd = os.open(path, flags)
    except OSError as exc:
        raise LogConfigError(
            f"cannot open token config ({exc.strerror or exc.errno})"
        )
    try:
        with os.fdopen(fd, "rb") as handle:
            raw = handle.read(MAX_EVENT_BYTES + 1)
    except OSError as exc:
        raise LogConfigError(
            f"cannot read token config ({exc.strerror or exc.errno})"
        )
    if len(raw) > MAX_EVENT_BYTES:
        raise LogConfigError("token config is too large")
    try:
        parsed = parse_json_bytes(raw)
        data = _exact_dict(parsed, "config", _CONFIG_KEYS)
        tokens: Dict[str, str] = {}
        for key in _CONFIG_KEYS:
            value = data[key]
            if (
                type(value) is not str
                or len(value) < MIN_TOKEN_LEN
                or len(value) > MAX_TOKEN_LEN
                or TOKEN_RE.fullmatch(value) is None
            ):
                _fail("config." + key, "must be a 16-256 character token")
            tokens[key] = value
        return tokens
    except LogValidationError:
        # Never chain the underlying exception: its text may contain file data.
        raise LogConfigError("token config is invalid") from None


def token_matches(expected: str, presented: Optional[str]) -> bool:
    if not isinstance(presented, str) or not presented or not isinstance(expected, str):
        return False
    try:
        return hmac.compare_digest(expected.encode("utf-8"), presented.encode("utf-8"))
    except (UnicodeEncodeError, TypeError):
        return False


@dataclass(frozen=True)
class Limits:
    max_events_per_session: int = MAX_EVENTS_PER_SESSION
    max_sessions: int = MAX_SESSIONS
    max_total_bytes: int = MAX_TOTAL_BYTES
    retention_ms: int = RETENTION_MS

    def __post_init__(self) -> None:
        if (
            self.max_events_per_session < 1
            or self.max_sessions < 1
            or self.max_total_bytes < 1
            or self.retention_ms < 0
        ):
            raise ValueError("invalid log storage limits")


class RateLimiter:
    """Per-key token bucket, used to bound authenticated log uploads per IP."""

    def __init__(
        self,
        per_minute: float = 240.0,
        burst: int = 60,
        *,
        clock: Callable[[], float] = time.monotonic,
        idle_seconds: float = 600.0,
        max_buckets: int = 4096,
    ) -> None:
        if per_minute <= 0 or burst < 1 or idle_seconds <= 0 or max_buckets < 1:
            raise ValueError("invalid rate limiter settings")
        self._rate_per_second = per_minute / 60.0
        self._burst = burst
        self._clock = clock
        self._idle_seconds = idle_seconds
        self._max_buckets = max_buckets
        self._buckets: Dict[str, Tuple[float, float]] = {}
        self._last_sweep = clock()
        self._lock = threading.Lock()

    def allow(self, key: str) -> bool:
        now = self._clock()
        with self._lock:
            if now < self._last_sweep:
                # Defensive: a non-monotonic clock must not mint tokens.
                now = self._last_sweep
            if now - self._last_sweep >= self._idle_seconds:
                self._sweep_locked(now)
            bucket = self._buckets.get(key)
            if bucket is None:
                if len(self._buckets) >= self._max_buckets:
                    self._sweep_locked(now)
                if len(self._buckets) >= self._max_buckets:
                    return False
                tokens = float(self._burst)
                last = now
            else:
                last, tokens = bucket
                refill = max(0.0, now - last) * self._rate_per_second
                tokens = min(float(self._burst), tokens + refill)
                last = now
            if tokens < 1.0:
                self._buckets[key] = (last, tokens)
                return False
            self._buckets[key] = (last, tokens - 1.0)
            return True

    def _sweep_locked(self, now: float) -> None:
        cutoff = now - self._idle_seconds
        stale = [key for key, (last, _tokens) in self._buckets.items() if last <= cutoff]
        for key in stale:
            del self._buckets[key]
        self._last_sweep = now


class _SessionState:
    __slots__ = (
        "session_id",
        "path",
        "last_seq",
        "event_count",
        "size_bytes",
        "last_received_ms",
        "latest_record",
    )

    def __init__(self, session_id: str, path: str) -> None:
        self.session_id = session_id
        self.path = path
        self.last_seq = 0
        self.event_count = 0
        self.size_bytes = 0
        self.last_received_ms = 0
        self.latest_record: Optional[Dict[str, Any]] = None


def _fsync_directory(path: str) -> None:
    flags = os.O_RDONLY | getattr(os, "O_DIRECTORY", 0) | getattr(os, "O_CLOEXEC", 0)
    try:
        fd = os.open(path, flags)
    except OSError:
        return
    try:
        os.fsync(fd)
    except OSError:
        pass
    finally:
        os.close(fd)


class SessionStore:
    """Thread-safe append-only store with bounded retention."""

    def __init__(
        self,
        sessions_dir: str,
        *,
        limits: Optional[Limits] = None,
        clock_ms: Optional[Callable[[], int]] = None,
        logger: Optional[Callable[[str], None]] = None,
    ) -> None:
        self.dir = os.path.abspath(sessions_dir)
        self.limits = limits or Limits()
        self._clock_ms = clock_ms or (lambda: int(time.time() * 1000))
        self._log = logger or (lambda _event: None)
        self._lock = threading.RLock()
        self._sessions: Dict[str, _SessionState] = {}
        self._total_bytes = 0
        try:
            os.makedirs(self.dir, mode=0o700, exist_ok=True)
            try:
                os.chmod(self.dir, 0o700)
            except OSError:
                pass
            if not os.path.isdir(self.dir):
                raise OSError(errno.ENOTDIR, "not a directory")
        except OSError as exc:
            raise LogStorageError(
                f"cannot prepare log directory ({exc.strerror or exc.errno})"
            )
        self._load()
        with self._lock:
            self._prune_initial_locked()

    # --------------------------------------------------------------- load
    def _load(self) -> None:
        try:
            entries = list(os.scandir(self.dir))
        except OSError as exc:
            raise LogStorageError(
                f"cannot scan log directory ({exc.strerror or exc.errno})"
            )
        for entry in entries:
            match = SESSION_FILE_RE.fullmatch(entry.name)
            if match is None:
                continue
            try:
                if not entry.is_file(follow_symlinks=False):
                    continue
            except OSError:
                continue
            session_id = match.group(1)
            state = self._load_file(session_id, entry.path)
            if state is not None:
                self._sessions[session_id] = state
                self._total_bytes += state.size_bytes

    def _load_file(self, session_id: str, path: str) -> Optional[_SessionState]:
        flags = os.O_RDONLY | getattr(os, "O_NOFOLLOW", 0) | getattr(os, "O_CLOEXEC", 0)
        try:
            fd = os.open(path, flags)
        except OSError as exc:
            if exc.errno != errno.ENOENT:
                self._log(
                    f"ERROR log-store load session={session_id} "
                    f"error=open:{exc.strerror or exc.errno}"
                )
            return None
        try:
            st = os.fstat(fd)
            if not stat.S_ISREG(st.st_mode):
                return None
            with os.fdopen(fd, "rb") as handle:
                fd = -1
                raw = handle.read()
        except OSError as exc:
            self._log(
                f"ERROR log-store load session={session_id} "
                f"error=read:{exc.strerror or exc.errno}"
            )
            return None
        finally:
            if fd >= 0:
                try:
                    os.close(fd)
                except OSError:
                    pass

        state = _SessionState(session_id, path)
        offset = 0
        corrupt = False
        for line in raw.splitlines(keepends=True):
            if not line.endswith(b"\n"):
                corrupt = True
                break
            payload = line[:-1]
            try:
                record = parse_json_bytes(payload)
                received_at, event = validate_stored_record(record, session_id)
                seq = event["seq"]
                if seq <= state.last_seq:
                    raise LogValidationError("event.seq is not increasing")
            except LogValidationError:
                corrupt = True
                break
            state.last_seq = seq
            state.event_count += 1
            state.size_bytes = offset + len(line)
            state.last_received_ms = received_at
            state.latest_record = record
            offset += len(line)

        if corrupt:
            self._log(
                f"WARN log-store truncated session={session_id} "
                f"offset={offset} bytes={len(raw)}"
            )
            try:
                os.truncate(path, offset)
                raw = raw[:offset]
            except OSError as exc:
                self._log(
                    f"ERROR log-store truncate session={session_id} "
                    f"error={exc.strerror or exc.errno}"
                )
                return None

        if state.event_count == 0:
            try:
                os.unlink(path)
            except OSError:
                pass
            return None
        try:
            os.chmod(path, 0o600)
        except OSError:
            pass
        return state

    # ------------------------------------------------------------- pruning
    def _remove_locked(self, session_id: str) -> bool:
        state = self._sessions.get(session_id)
        if state is None:
            return True
        try:
            os.unlink(state.path)
        except FileNotFoundError:
            pass
        except OSError as exc:
            self._log(
                f"ERROR log-store prune session={session_id} "
                f"error={exc.strerror or exc.errno}"
            )
            return False
        self._total_bytes = max(0, self._total_bytes - state.size_bytes)
        del self._sessions[session_id]
        return True

    def _evict_oldest_locked(self, protect: Optional[str]) -> bool:
        candidates = sorted(
            (state for sid, state in self._sessions.items() if sid != protect),
            key=lambda state: (state.last_received_ms, state.session_id),
        )
        for state in candidates:
            if self._remove_locked(state.session_id):
                return True
        return False

    def _prune_initial_locked(self) -> None:
        now = self._clock_ms()
        cutoff = now - self.limits.retention_ms
        expired = [
            session_id
            for session_id, state in self._sessions.items()
            if state.last_received_ms < cutoff
        ]
        for session_id in expired:
            self._remove_locked(session_id)
        while len(self._sessions) > self.limits.max_sessions:
            if not self._evict_oldest_locked(None):
                break
        while self._total_bytes > self.limits.max_total_bytes:
            if not self._evict_oldest_locked(None):
                break

    def _make_room_locked(
        self,
        *,
        now_ms: int,
        protect: Optional[str],
        is_new: bool,
        incoming_bytes: int,
    ) -> None:
        cutoff = now_ms - self.limits.retention_ms
        expired = [
            session_id
            for session_id, state in self._sessions.items()
            if session_id != protect and state.last_received_ms < cutoff
        ]
        for session_id in expired:
            self._remove_locked(session_id)

        if is_new:
            while len(self._sessions) >= self.limits.max_sessions:
                if not self._evict_oldest_locked(protect):
                    raise LogCapacityError(
                        "session limit reached", scope="session"
                    )

        while self._total_bytes + incoming_bytes > self.limits.max_total_bytes:
            if not self._evict_oldest_locked(protect):
                raise LogCapacityError("log storage limit reached")

    # --------------------------------------------------------------- write
    def append(
        self, session_id: str, event: Dict[str, Any]
    ) -> Tuple[bool, Optional[int]]:
        """Append an already validated event.

        Returns ``(duplicate, received_at_ms)``.  A duplicate ``seq`` (or any
        older seq) is acknowledged without being written.  Gaps in ``seq`` are
        accepted because the client may coalesce snapshots while offline.
        """
        if UUID_V4_RE.fullmatch(session_id) is None:
            raise LogValidationError("sessionId is not a UUID v4")
        if event.get("sessionId") != session_id:
            raise LogValidationError("event.sessionId does not match the path")
        seq = event["seq"]
        with self._lock:
            existing = self._sessions.get(session_id)
            if existing is not None and seq <= existing.last_seq:
                return True, None
            if existing is not None and (
                existing.event_count >= self.limits.max_events_per_session
            ):
                raise LogCapacityError(
                    "session event limit reached", scope="session"
                )

            now_ms = self._clock_ms()
            record = {"receivedAtEpochMs": now_ms, "event": event}
            try:
                data = (
                    json.dumps(record, ensure_ascii=False, separators=(",", ":"))
                    + "\n"
                ).encode("utf-8")
            except (TypeError, ValueError, UnicodeEncodeError):
                raise LogValidationError("event cannot be serialized")

            is_new = existing is None
            self._make_room_locked(
                now_ms=now_ms,
                protect=None if is_new else session_id,
                is_new=is_new,
                incoming_bytes=len(data),
            )

            path = os.path.join(self.dir, session_id + ".ndjson")
            old_size = 0 if is_new else existing.size_bytes
            flags = (
                os.O_WRONLY
                | os.O_CREAT
                | os.O_APPEND
                | getattr(os, "O_NOFOLLOW", 0)
                | getattr(os, "O_CLOEXEC", 0)
            )
            try:
                fd = os.open(path, flags, 0o600)
            except OSError as exc:
                raise LogStorageError(
                    f"cannot open session file ({exc.strerror or exc.errno})"
                )
            try:
                self._write_all(fd, data)
                os.fsync(fd)
            except OSError as exc:
                try:
                    os.ftruncate(fd, old_size)
                except OSError:
                    pass
                if is_new:
                    try:
                        os.unlink(path)
                    except OSError:
                        pass
                raise LogStorageError(
                    f"cannot write session file ({exc.strerror or exc.errno})"
                )
            finally:
                try:
                    os.close(fd)
                except OSError:
                    pass

            if is_new:
                state = _SessionState(session_id, path)
                self._sessions[session_id] = state
                _fsync_directory(self.dir)
            else:
                state = existing
            state.last_seq = seq
            state.event_count += 1
            state.size_bytes += len(data)
            state.last_received_ms = now_ms
            state.latest_record = record
            self._total_bytes += len(data)
            return False, now_ms

    @staticmethod
    def _write_all(fd: int, data: bytes) -> None:
        view = memoryview(data)
        written = 0
        while written < len(view):
            count = os.write(fd, view[written:])
            if count <= 0:
                raise OSError(errno.EIO, "short write")
            written += count

    # ---------------------------------------------------------------- read
    def _summary_locked(self, state: _SessionState) -> Optional[Dict[str, Any]]:
        record = state.latest_record
        if record is None:
            return None
        event = record["event"]
        trace = event["trace"]
        failed = 0
        running = 0
        for step in trace["steps"]:
            if step["status"] == "FAILED":
                failed += 1
            elif step["status"] == "RUNNING":
                running += 1
        return {
            "sessionId": state.session_id,
            "reason": event["reason"],
            "app": event["app"],
            "device": event["device"],
            "startedAtEpochMs": trace["startedAtEpochMs"],
            "startedAtMs": trace["startedAtMs"],
            "lastSentAtEpochMs": event["sentAtEpochMs"],
            "lastReceivedAtEpochMs": state.last_received_ms,
            "lastSeq": state.last_seq,
            "eventCount": state.event_count,
            "kind": event["kind"],
            "completed": trace["completed"],
            "totalMs": trace["totalMs"],
            "stepCount": len(trace["steps"]),
            "failedStepCount": failed,
            "runningStepCount": running,
        }

    def list_summaries(self) -> List[Dict[str, Any]]:
        with self._lock:
            summaries = []
            for state in self._sessions.values():
                summary = self._summary_locked(state)
                if summary is not None:
                    summaries.append(summary)
            summaries.sort(
                key=lambda item: (
                    item["lastReceivedAtEpochMs"],
                    item["startedAtEpochMs"],
                    item["sessionId"],
                ),
                reverse=True,
            )
            return summaries

    def now_ms(self) -> int:
        return self._clock_ms()

    def get_detail(self, session_id: str) -> Optional[Dict[str, Any]]:
        with self._lock:
            state = self._sessions.get(session_id)
            if state is None:
                return None
            summary = self._summary_locked(state)
            if summary is None or state.latest_record is None:
                return None
            return {
                "session": summary,
                "latest": state.latest_record,
                "serverNowEpochMs": self._clock_ms(),
            }
