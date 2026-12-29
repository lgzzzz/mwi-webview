#!/usr/bin/env python3
"""HTTP server for the MWI app update channel and startup-log hosting.

The update channel is a strict read-only whitelist under ``MWI_UPDATE_DIR``:

    GET/HEAD /mwi/update.json
    GET/HEAD /mwi/<name>.apk     name: [A-Za-z0-9][A-Za-z0-9._-]*

The startup-log API lives under ``/logs`` and never exposes the update
directory:

    POST /logs/api/sessions/<uuid>/events   (ingest token)
    GET  /logs/api/sessions                 (view token)
    GET  /logs/api/sessions/<uuid>          (view token)
    GET  /logs/, /logs/app.js, /logs/style.css

Access and error lines go to stdout/stderr; the systemd user unit appends them
to /home/lgz/mwi-update/server.log.  Request bodies, Authorization headers and
tokens are never logged.
"""
from __future__ import annotations

import errno
import json
import os
import re
import signal
import stat
import sys
import threading
import time
from http import HTTPStatus
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from typing import Any, Dict, Optional, Tuple
from urllib.parse import unquote, urlsplit

from log_store import (
    Limits,
    LogCapacityError,
    LogConfigError,
    LogStorageError,
    LogValidationError,
    MAX_EVENT_BYTES,
    RateLimiter,
    SessionStore,
    load_tokens,
    parse_json_bytes,
    token_matches,
    validate_event,
)

HOST = os.environ.get("MWI_HTTP_HOST", "0.0.0.0")
PORT = int(os.environ.get("MWI_HTTP_PORT", "18080"))
BASE_DIR = os.environ.get("MWI_UPDATE_DIR", "/home/lgz/mwi-update/mwi")
BASE_REAL = os.path.realpath(BASE_DIR)
LOG_SESSIONS_DIR = os.environ.get(
    "MWI_LOG_SESSIONS_DIR", "/home/lgz/mwi-update/logs/sessions"
)
LOG_CONFIG_PATH = os.environ.get(
    "MWI_LOG_CONFIG", "/home/lgz/mwi-update/mwi-log-config.json"
)
DEFAULT_VIEWER_DIR = os.path.join(
    os.path.dirname(os.path.abspath(__file__)), "viewer"
)
VIEWER_DIR = os.environ.get("MWI_VIEWER_DIR", DEFAULT_VIEWER_DIR)

MANIFEST_PATH = "/mwi/update.json"
APK_PATH_RE = re.compile(r"^/mwi/[A-Za-z0-9][A-Za-z0-9._-]*\.apk$")
JSON_TYPE = "application/json; charset=utf-8"
APK_TYPE = "application/vnd.android.package-archive"
TEXT_TYPE = "text/plain; charset=utf-8"
HTML_TYPE = "text/html; charset=utf-8"
JS_TYPE = "text/javascript; charset=utf-8"
CSS_TYPE = "text/css; charset=utf-8"
CHUNK_SIZE = 64 * 1024
MAX_VIEWER_ASSET_BYTES = 1024 * 1024

UUID_PATH = (
    r"([0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12})"
)
LOG_LIST_PATH = "/logs/api/sessions"
LOG_EVENTS_RE = re.compile(r"^/logs/api/sessions/" + UUID_PATH + r"/events$")
LOG_DETAIL_RE = re.compile(r"^/logs/api/sessions/" + UUID_PATH + r"$")
CONTENT_LENGTH_RE = re.compile(r"^[0-9]+$")
VIEWER_ASSETS = {
    "/logs/": ("index.html", HTML_TYPE),
    "/logs/app.js": ("app.js", JS_TYPE),
    "/logs/style.css": ("style.css", CSS_TYPE),
}
VIEWER_CSP = (
    "default-src 'self'; script-src 'self'; style-src 'self'; "
    "img-src 'self' data:; connect-src 'self'; base-uri 'none'; "
    "form-action 'none'; frame-ancestors 'none'"
)

_log_lock = threading.Lock()


def log(event: str) -> None:
    stamp = time.strftime("%Y-%m-%dT%H:%M:%S%z", time.localtime())
    with _log_lock:
        try:
            print(f"{stamp} {event}", flush=True)
        except (BrokenPipeError, ValueError, OSError):
            pass


def sanitize(value: str, limit: int = 400) -> str:
    """Escape a client-supplied string so one request cannot forge log lines."""
    cleaned = value.replace("\\", "\\\\").replace('"', '\\"')
    cleaned = "".join(ch if 32 <= ord(ch) < 127 else f"\\x{ord(ch):02x}" for ch in cleaned)
    return cleaned[:limit]


class _LogHttpError(Exception):
    def __init__(
        self,
        status: int,
        error: str,
        message: Optional[str] = None,
        extra_headers: Optional[Dict[str, str]] = None,
    ) -> None:
        super().__init__(message or error)
        self.status = status
        self.error = error
        self.message = message
        self.extra_headers = extra_headers or {}


def _reject_reason(status: int) -> str:
    if status == 403:
        return "forbidden"
    if status == 404:
        return "not_found"
    if status == 400:
        return "bad_request"
    return "error"


class UpdateHandler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"
    server_version = "mwi-update-http/1.0"
    sys_version = ""
    timeout = 30

    # ------------------------------------------------------------------ log
    def _client_ip(self) -> str:
        try:
            return str(self.client_address[0])
        except Exception:
            return "-"

    def _target_for_log(self) -> str:
        raw = getattr(self, "path", "-") or "-"
        try:
            split = urlsplit(raw)
            path = split.path or "/"
            if path == "/logs" or path.startswith("/logs/"):
                # Never log query parameters for the log endpoints; tokens
                # belong in the Authorization header, not in URLs.
                raw = path
        except ValueError:
            pass
        return sanitize(raw)

    def _log_access(self, status: int, sent: int) -> None:
        method = sanitize(getattr(self, "command", "-") or "-", 32)
        log(
            f'ACCESS client={self._client_ip()} method={method} '
            f'path="{self._target_for_log()}" status={status} bytes={sent}'
        )

    def log_message(self, fmt, *args):  # noqa: A003 - silence default stderr log
        return

    def log_request(self, code="-", size="-"):
        # Access logging is done explicitly once the response is complete.
        return

    # -------------------------------------------------------------- helpers
    def _write_common_headers(self, content_type: str, length: int) -> None:
        self.send_header("Content-Type", content_type)
        self.send_header("Content-Length", str(length))
        self.send_header("Cache-Control", "no-store")
        self.send_header("Pragma", "no-cache")
        self.send_header("X-Content-Type-Options", "nosniff")
        self.send_header("Connection", "close")
        self.close_connection = True

    def _respond_bytes(
        self,
        status: int,
        content_type: str,
        body: bytes,
        extra_headers: Optional[Dict[str, str]] = None,
    ) -> int:
        """Send a complete response body; return body bytes actually sent."""
        send_body = getattr(self, "command", None) != "HEAD"
        self.close_connection = True
        try:
            self.send_response(status)
            self._write_common_headers(content_type, len(body))
            for key, value in (extra_headers or {}).items():
                self.send_header(key, value)
            self.end_headers()
            if send_body and body:
                self.wfile.write(body)
                return len(body)
            return 0
        except (BrokenPipeError, ConnectionResetError, TimeoutError, OSError):
            return 0

    def _respond_text(
        self,
        status: int,
        text: str,
        extra_headers: Optional[Dict[str, str]] = None,
    ) -> int:
        """Send a small plain-text response; return number of body bytes sent."""
        return self._respond_bytes(
            status, TEXT_TYPE, text.encode("utf-8"), extra_headers
        )

    def _send_json(
        self,
        status: int,
        payload: Dict[str, Any],
        extra_headers: Optional[Dict[str, str]] = None,
    ) -> int:
        body = json.dumps(
            payload, ensure_ascii=False, separators=(",", ":")
        ).encode("utf-8")
        sent = self._respond_bytes(status, JSON_TYPE, body, extra_headers)
        self._log_access(status, sent)
        return sent

    def _send_logs_error(
        self,
        status: int,
        error: str,
        message: Optional[str] = None,
        extra_headers: Optional[Dict[str, str]] = None,
    ) -> None:
        payload: Dict[str, Any] = {"ok": False, "error": error}
        if message:
            cleaned = " ".join(str(message).split())[:200]
            if cleaned:
                payload["message"] = cleaned
        self._send_json(status, payload, extra_headers)

    def send_error(self, code, message=None, explain=None):
        """Replace the default HTML error page with a plain-text response."""
        try:
            status = int(code)
        except (TypeError, ValueError):
            status = 500
        try:
            phrase = HTTPStatus(status).phrase
        except ValueError:
            phrase = "Error"
        if getattr(self, "request_version", "HTTP/0.9") == "HTTP/0.9":
            # Parser-level failures default to HTTP/0.9, which would suppress
            # the status line; force a normal response for diagnostics.
            self.request_version = "HTTP/1.1"
        sent = self._respond_text(status, f"{status} {phrase}\n")
        self._log_access(status, sent)

    def _send_error_response(
        self,
        status: int,
        extra_headers: Optional[Dict[str, str]] = None,
    ) -> None:
        try:
            phrase = HTTPStatus(status).phrase
        except ValueError:
            phrase = "Error"
        sent = self._respond_text(status, f"{status} {phrase}\n", extra_headers)
        self._log_access(status, sent)

    # --------------------------------------------------------------- auth
    def _bearer_token(self) -> Optional[str]:
        values = self.headers.get_all("Authorization") or []
        if len(values) != 1:
            return None
        value = values[0].strip()
        scheme, separator, token = value.partition(" ")
        if not separator or scheme.lower() != "bearer":
            return None
        token = token.strip()
        if not token or any(ch.isspace() for ch in token):
            return None
        return token

    def _authorize(self, token_name: str) -> bool:
        if self.server.log_tokens is None or self.server.log_store is None:
            self._send_logs_error(503, "log_service_unavailable")
            return False
        expected = self.server.log_tokens.get(token_name, "")
        if not token_matches(expected, self._bearer_token()):
            self._send_logs_error(
                401,
                "unauthorized",
                extra_headers={"WWW-Authenticate": "Bearer"},
            )
            return False
        return True

    # -------------------------------------------------------- update routing
    @staticmethod
    def _classify(raw_target: str):
        """Return (kind, rel_path, status) using a strict update whitelist."""
        try:
            split = urlsplit(raw_target)
            raw_path = split.path or "/"
        except ValueError:
            return "reject", None, 400

        if not raw_path.startswith("/mwi/"):
            return "reject", None, 404

        decoded = unquote(raw_path, errors="replace")
        lowered = raw_path.lower()
        if (
            ".." in decoded
            or "\\" in decoded
            or "\x00" in decoded
            or "%2f" in lowered
            or "%5c" in lowered
            or "%00" in lowered
        ):
            return "reject", None, 403

        if raw_path == MANIFEST_PATH:
            return "file", "update.json", 200
        if APK_PATH_RE.fullmatch(raw_path):
            return "file", raw_path[len("/mwi/"):], 200
        return "reject", None, 404

    def _open_target(self, rel: str):
        """Open a regular file directly inside update_root without symlinks."""
        root = self.server.update_root
        candidate = os.path.join(root, rel)
        flags = os.O_RDONLY | getattr(os, "O_NOFOLLOW", 0) | getattr(os, "O_CLOEXEC", 0)
        try:
            fd = os.open(candidate, flags)
        except OSError as exc:
            if exc.errno in (errno.ENOENT, errno.ENOTDIR):
                return None, 404
            log(
                f'ERROR client={self._client_ip()} path="{self._target_for_log()}" '
                f"error=open:{exc.strerror or exc.errno}"
            )
            if exc.errno in (errno.ELOOP, errno.EACCES, errno.EPERM):
                return None, 403
            return None, 500

        try:
            st = os.fstat(fd)
            if not stat.S_ISREG(st.st_mode):
                os.close(fd)
                return None, 404
            real = os.path.realpath(candidate)
            if os.path.dirname(real) != root:
                os.close(fd)
                return None, 403
            return (fd, st.st_size), 200
        except OSError as exc:
            try:
                os.close(fd)
            except OSError:
                pass
            log(
                f'ERROR client={self._client_ip()} path="{self._target_for_log()}" '
                f"error=fstat:{exc.strerror or exc.errno}"
            )
            return None, 500

    # ------------------------------------------------------------ update serve
    def _serve_file(self, rel: str) -> None:
        opened, status = self._open_target(rel)
        if opened is None:
            self._send_error_response(status)
            return

        fd, size = opened
        content_type = JSON_TYPE if rel == "update.json" else APK_TYPE
        sent = 0
        headers_sent = False
        logged = False
        try:
            self.close_connection = True
            self.send_response(200)
            self._write_common_headers(content_type, size)
            self.end_headers()
            headers_sent = True

            if getattr(self, "command", None) == "GET":
                # fdopen takes ownership of fd and closes it on exit.
                with os.fdopen(fd, "rb", buffering=CHUNK_SIZE * 4) as fh:
                    fd = -1
                    while True:
                        chunk = fh.read(CHUNK_SIZE)
                        if not chunk:
                            break
                        self.wfile.write(chunk)
                        sent += len(chunk)

            self._log_access(200, sent)
            logged = True
        except (BrokenPipeError, ConnectionResetError, TimeoutError) as exc:
            log(
                f'ERROR client={self._client_ip()} path="{self._target_for_log()}" '
                f"error=client_disconnect:{type(exc).__name__} bytes={sent}"
            )
        except OSError as exc:
            log(
                f'ERROR client={self._client_ip()} path="{self._target_for_log()}" '
                f"error=serve:{exc.strerror or exc.errno} bytes={sent}"
            )
        finally:
            if fd >= 0:
                try:
                    os.close(fd)
                except OSError:
                    pass
            if not logged:
                self._log_access(200 if headers_sent else 500, sent)

    def _handle_update(self) -> None:
        raw_target = getattr(self, "path", "") or ""
        try:
            kind, rel, status = self._classify(raw_target)
        except Exception as exc:  # defensive: never leak a traceback to clients
            log(
                f'ERROR client={self._client_ip()} path="{self._target_for_log()}" '
                f"error=classify:{type(exc).__name__}"
            )
            kind, rel, status = "reject", None, 400
        if kind == "file" and rel is not None:
            self._serve_file(rel)
        else:
            self._send_error_response(status)

    # ------------------------------------------------------------- log routes
    def _classify_logs(self, raw_target: str):
        """Return (kind, arg, status) for /logs paths, or None for other paths."""
        try:
            split = urlsplit(raw_target)
            raw_path = split.path or "/"
        except ValueError:
            return "reject", None, 400

        if raw_path != "/logs" and not raw_path.startswith("/logs/"):
            return None

        decoded = unquote(raw_path, errors="replace")
        lowered = raw_path.lower()
        if (
            ".." in decoded
            or "\\" in decoded
            or "\x00" in decoded
            or "%2f" in lowered
            or "%5c" in lowered
            or "%00" in lowered
        ):
            return "reject", None, 403

        if raw_path == "/logs":
            return "redirect", None, 302
        if raw_path in VIEWER_ASSETS:
            return "viewer", raw_path, 200
        if raw_path == LOG_LIST_PATH:
            return "sessions", None, 200
        match = LOG_EVENTS_RE.fullmatch(raw_path)
        if match is not None:
            return "events", match.group(1), 200
        match = LOG_DETAIL_RE.fullmatch(raw_path)
        if match is not None:
            return "detail", match.group(1), 200
        return "reject", None, 404

    def _serve_viewer(self, route_path: str) -> None:
        asset = VIEWER_ASSETS.get(route_path)
        if asset is None:
            self._send_error_response(404)
            return
        name, content_type = asset
        root = self.server.viewer_dir
        candidate = os.path.join(root, name)
        flags = os.O_RDONLY | getattr(os, "O_NOFOLLOW", 0) | getattr(os, "O_CLOEXEC", 0)
        try:
            fd = os.open(candidate, flags)
        except OSError as exc:
            if exc.errno in (errno.ENOENT, errno.ENOTDIR):
                self._send_error_response(404)
            else:
                log(
                    f'ERROR client={self._client_ip()} path="{self._target_for_log()}" '
                    f"error=viewer_open:{exc.strerror or exc.errno}"
                )
                self._send_error_response(500)
            return
        try:
            st = os.fstat(fd)
            if not stat.S_ISREG(st.st_mode):
                self._send_error_response(404)
                return
            if os.path.dirname(os.path.realpath(candidate)) != root:
                self._send_error_response(403)
                return
            if st.st_size > MAX_VIEWER_ASSET_BYTES:
                self._send_error_response(500)
                return
            with os.fdopen(fd, "rb") as handle:
                fd = -1
                body = handle.read()
        except OSError as exc:
            log(
                f'ERROR client={self._client_ip()} path="{self._target_for_log()}" '
                f"error=viewer_read:{exc.strerror or exc.errno}"
            )
            self._send_error_response(500)
            return
        finally:
            if fd >= 0:
                try:
                    os.close(fd)
                except OSError:
                    pass

        extra_headers: Dict[str, str] = {}
        if content_type == HTML_TYPE:
            extra_headers = {
                "Content-Security-Policy": VIEWER_CSP,
                "X-Frame-Options": "DENY",
                "Referrer-Policy": "no-referrer",
            }
        sent = self._respond_bytes(200, content_type, body, extra_headers)
        self._log_access(200, sent)

    def _handle_logs_get(self, route) -> None:
        kind, arg, status = route
        if kind == "redirect":
            sent = self._respond_text(302, "302 Found\n", {"Location": "/logs/"})
            self._log_access(302, sent)
            return
        if kind == "viewer":
            self._serve_viewer(arg)
            return
        if kind == "sessions":
            if not self._authorize("viewToken"):
                return
            store = self.server.log_store
            self._send_json(
                200,
                {
                    "ok": True,
                    "sessions": store.list_summaries(),
                    "serverNowEpochMs": store.now_ms(),
                },
            )
            return
        if kind == "detail":
            if not self._authorize("viewToken"):
                return
            detail = self.server.log_store.get_detail(arg)
            if detail is None:
                self._send_logs_error(404, "session_not_found")
                return
            payload: Dict[str, Any] = {"ok": True}
            payload.update(detail)
            self._send_json(200, payload)
            return
        if kind == "events":
            self._send_logs_error(
                405, "method_not_allowed", extra_headers={"Allow": "POST"}
            )
            return
        self._send_logs_error(status, _reject_reason(status))

    def _ingest_length(self) -> int:
        transfer_encoding = self.headers.get_all("Transfer-Encoding") or []
        if transfer_encoding:
            raise _LogHttpError(
                411,
                "length_required",
                "Transfer-Encoding is not supported",
                {"Connection": "close"},
            )
        length_values = self.headers.get_all("Content-Length") or []
        if not length_values:
            raise _LogHttpError(
                411,
                "length_required",
                "Content-Length is required",
                {"Connection": "close"},
            )
        if len(length_values) != 1:
            raise _LogHttpError(400, "bad_request", "duplicate Content-Length")
        raw = length_values[0].strip()
        if CONTENT_LENGTH_RE.fullmatch(raw) is None:
            raise _LogHttpError(400, "bad_request", "invalid Content-Length")
        length = int(raw)
        if length > MAX_EVENT_BYTES:
            raise _LogHttpError(
                413,
                "payload_too_large",
                f"event must be at most {MAX_EVENT_BYTES} bytes",
            )
        return length

    def _require_json_content_type(self) -> None:
        values = self.headers.get_all("Content-Type") or []
        if len(values) != 1:
            raise _LogHttpError(415, "unsupported_media_type")
        media_type = values[0].split(";", 1)[0].strip().lower()
        if media_type != "application/json":
            raise _LogHttpError(415, "unsupported_media_type")

    def _handle_ingest(self, session_id: str) -> None:
        if not self._authorize("ingestToken"):
            return
        if not self.server.rate_limiter.allow(self._client_ip()):
            self._send_logs_error(
                429,
                "rate_limited",
                extra_headers={"Retry-After": "10"},
            )
            return

        try:
            length = self._ingest_length()
            self._require_json_content_type()
        except _LogHttpError as exc:
            self._send_logs_error(
                exc.status, exc.error, exc.message, exc.extra_headers
            )
            return

        try:
            body = self.rfile.read(length)
        except (TimeoutError, OSError):
            self._send_logs_error(400, "bad_request", "unable to read body")
            return
        if len(body) != length:
            self._send_logs_error(400, "bad_request", "incomplete body")
            return

        try:
            event = validate_event(parse_json_bytes(body))
            if event["sessionId"] != session_id:
                raise LogValidationError("event.sessionId does not match the path")
        except LogValidationError as exc:
            self._send_logs_error(400, "invalid_payload", str(exc))
            return

        try:
            duplicate, _received_at = self.server.log_store.append(session_id, event)
        except LogCapacityError as exc:
            if exc.scope == "session":
                self._send_logs_error(409, "session_limit_reached", str(exc))
            else:
                self._send_logs_error(507, "storage_limit_reached", str(exc))
            return
        except LogStorageError as exc:
            log(
                f'ERROR client={self._client_ip()} path="{self._target_for_log()}" '
                f"error=log_write:{exc}"
            )
            self._send_logs_error(500, "storage_error")
            return
        except Exception as exc:  # defensive: never send a traceback
            log(
                f'ERROR client={self._client_ip()} path="{self._target_for_log()}" '
                f"error=log_append:{type(exc).__name__}"
            )
            self._send_logs_error(500, "storage_error")
            return

        if duplicate:
            self._send_json(
                200, {"ok": True, "duplicate": True, "seq": event["seq"]}
            )
        else:
            self._send_json(
                202, {"ok": True, "duplicate": False, "seq": event["seq"]}
            )

    def _handle_logs_post(self, route) -> None:
        kind, arg, status = route
        if kind == "events":
            self._handle_ingest(arg)
            return
        if kind in ("redirect", "viewer", "sessions", "detail"):
            self._send_logs_error(
                405,
                "method_not_allowed",
                extra_headers={"Allow": "GET, HEAD"},
            )
            return
        self._send_logs_error(status, _reject_reason(status))

    # --------------------------------------------------------------- methods
    def do_GET(self):  # noqa: N802
        raw_target = getattr(self, "path", "") or ""
        log_route = self._classify_logs(raw_target)
        if log_route is not None:
            self._handle_logs_get(log_route)
            return
        self._handle_update()

    def do_HEAD(self):  # noqa: N802
        self.do_GET()

    def do_POST(self):  # noqa: N802
        raw_target = getattr(self, "path", "") or ""
        log_route = self._classify_logs(raw_target)
        if log_route is not None:
            self._handle_logs_post(log_route)
            return
        self._send_error_response(405, extra_headers={"Allow": "GET, HEAD"})

    def _method_not_allowed(self):  # noqa: N802
        raw_target = getattr(self, "path", "") or ""
        log_route = self._classify_logs(raw_target)
        allow = "GET, HEAD"
        if log_route is not None and log_route[0] == "events":
            allow = "POST"
        self._send_error_response(405, extra_headers={"Allow": allow})

    do_PUT = _method_not_allowed
    do_DELETE = _method_not_allowed
    do_PATCH = _method_not_allowed
    do_OPTIONS = _method_not_allowed
    do_TRACE = _method_not_allowed
    do_CONNECT = _method_not_allowed


class UpdateHTTPServer(ThreadingHTTPServer):
    daemon_threads = True
    allow_reuse_address = True
    request_queue_size = 64

    def __init__(
        self,
        server_address,
        RequestHandlerClass=UpdateHandler,
        *,
        update_dir: str = BASE_DIR,
        sessions_dir: str = LOG_SESSIONS_DIR,
        config_path: str = LOG_CONFIG_PATH,
        viewer_dir: str = VIEWER_DIR,
        limits: Optional[Limits] = None,
        rate_limiter: Optional[RateLimiter] = None,
    ) -> None:
        self.update_root = os.path.realpath(update_dir)
        self.viewer_dir = os.path.realpath(viewer_dir)
        self.rate_limiter = rate_limiter or RateLimiter()
        self.log_tokens: Optional[Dict[str, str]] = None
        self.log_store: Optional[SessionStore] = None
        try:
            self.log_tokens = load_tokens(config_path)
        except LogConfigError as exc:
            log(f"ERROR log-config path={config_path} error={exc}")
        try:
            self.log_store = SessionStore(
                sessions_dir, limits=limits, logger=log
            )
        except LogStorageError as exc:
            log(f"ERROR log-store path={sessions_dir} error={exc}")
        if self.log_tokens is not None and self.log_store is not None:
            log(f"LOG enabled sessions={os.path.realpath(sessions_dir)}")
        super().__init__(server_address, RequestHandlerClass)

    def handle_error(self, request, client_address):
        exc = sys.exc_info()[1]
        host = client_address[0] if isinstance(client_address, tuple) and client_address else "-"
        log(f"ERROR client={host} error=unhandled:{type(exc).__name__}: {exc}")


def main() -> int:
    if not os.path.isdir(BASE_DIR):
        log(f"ERROR root directory missing: {BASE_DIR}")
        return 1
    try:
        httpd = UpdateHTTPServer(
            (HOST, PORT),
            UpdateHandler,
            update_dir=BASE_DIR,
            sessions_dir=LOG_SESSIONS_DIR,
            config_path=LOG_CONFIG_PATH,
            viewer_dir=VIEWER_DIR,
        )
    except OSError as exc:
        log(f"ERROR bind failed host={HOST} port={PORT} error={exc}")
        return 1

    logs_ready = httpd.log_tokens is not None and httpd.log_store is not None
    log(
        f"START pid={os.getpid()} host={HOST} port={PORT} root={httpd.update_root} "
        f"logs={1 if logs_ready else 0} sessions={LOG_SESSIONS_DIR}"
    )
    stopping = threading.Event()

    def _request_stop(signum, _frame):
        if stopping.is_set():
            return
        stopping.set()
        log(f"SIGNAL name={signal.Signals(signum).name} pid={os.getpid()}")
        threading.Thread(target=httpd.shutdown, name="shutdown", daemon=True).start()

    signal.signal(signal.SIGTERM, _request_stop)
    signal.signal(signal.SIGINT, _request_stop)

    try:
        httpd.serve_forever(poll_interval=0.2)
    except KeyboardInterrupt:
        pass
    finally:
        httpd.server_close()
        log(f"STOP pid={os.getpid()}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
