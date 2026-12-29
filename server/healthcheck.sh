#!/usr/bin/env bash
# Non-destructive health check for the MWI update + startup-log service.
# Exit 0 only when systemd supervision, the listener, the original update
# contract, the log routes and the token configuration all check out.
set -u

BASE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
UNIT="mwi-update.service"
PORT="18080"
HOST="127.0.0.1"
BASE_URL="http://$HOST:$PORT"
CONFIG="$BASE/mwi-log-config.json"
SESSIONS_DIR="$BASE/logs/sessions"
export XDG_RUNTIME_DIR="${XDG_RUNTIME_DIR:-/run/user/$(id -u)}"
export DBUS_SESSION_BUS_ADDRESS="${DBUS_SESSION_BUS_ADDRESS:-unix:path=$XDG_RUNTIME_DIR/bus}"
fail=0

note() { printf '%s: %s\n' "$1" "$2"; }

# --------------------------------------------------------------- systemd
if systemctl --user is-active --quiet "$UNIT"; then
  note systemd "OK active"
else
  note systemd "FAIL state=$(systemctl --user is-active "$UNIT" 2>/dev/null || true)"
  fail=1
fi
if systemctl --user is-enabled --quiet "$UNIT"; then
  note unit-enabled "OK enabled"
else
  note unit-enabled "FAIL unit is not enabled"
  fail=1
fi
linger="$(loginctl show-user "$(id -un)" -p Linger 2>/dev/null | sed -n 's/^Linger=//p' || true)"
if [[ "$linger" == "yes" ]]; then
  note linger "OK yes"
else
  note linger "FAIL expected Linger=yes, got '${linger:-unknown}'"
  fail=1
fi

# ---------------------------------------------------------------- listener
listen="$(ss -ltnH "sport = :$PORT" 2>/dev/null || true)"
if grep -Fq "0.0.0.0:$PORT" <<<"$listen"; then
  note listen "OK 0.0.0.0:$PORT"
else
  note listen "FAIL expected 0.0.0.0:$PORT, got: ${listen:-<none>}"
  fail=1
fi

http_code() {
  local method="$1"
  shift
  curl -sS -o /dev/null --max-time 5 -X "$method" -w '%{http_code}' "$@" 2>/dev/null || true
}

# ---------------------------------------------------------- update channel
manifest="$(http_code GET "$BASE_URL/mwi/update.json")"
case "$manifest" in
  200) note manifest "OK 200 (published)" ;;
  404) note manifest "OK 404 (not published yet)" ;;
  *) note manifest "FAIL status=${manifest:-000} expected 200|404"; fail=1 ;;
esac

head_code="$(curl -sS -I -o /dev/null --max-time 5 -w '%{http_code}' "$BASE_URL/mwi/update.json" 2>/dev/null || true)"
if [[ "$head_code" == "200" || "$head_code" == "404" ]]; then
  note manifest-head "OK $head_code"
else
  note manifest-head "FAIL status=${head_code:-000} expected 200|404"
  fail=1
fi

listing="$(http_code GET "$BASE_URL/mwi/")"
if [[ "$listing" == "404" ]]; then
  note no-directory-listing "OK 404"
else
  note no-directory-listing "FAIL status=${listing:-000} expected 404"
  fail=1
fi

trav_plain="$(http_code GET --path-as-is "$BASE_URL/mwi/../.ssh")"
trav_encoded="$(http_code GET --path-as-is "$BASE_URL/mwi/%2e%2e/%2e%2e/.ssh")"
trav_slash="$(http_code GET --path-as-is "$BASE_URL/mwi/..%2f.ssh")"
for pair in "plain:$trav_plain" "encoded-dots:$trav_encoded" "encoded-slash:$trav_slash"; do
  name="${pair%%:*}"
  code="${pair#*:}"
  if [[ "$code" == "403" || "$code" == "404" ]]; then
    note "traversal-$name" "OK $code"
  else
    note "traversal-$name" "FAIL status=${code:-000} expected 403|404"
    fail=1
  fi
done

post_code="$(http_code POST "$BASE_URL/mwi/update.json")"
if [[ "$post_code" == "405" ]]; then
  note method-post "OK 405"
else
  note method-post "FAIL status=${post_code:-000} expected 405"
  fail=1
fi

# --------------------------------------------------------------- log routes
logs_page="$(http_code GET "$BASE_URL/logs/")"
if [[ "$logs_page" == "200" ]]; then
  note logs-page "OK 200"
else
  note logs-page "FAIL status=${logs_page:-000} expected 200"
  fail=1
fi

logs_js="$(http_code GET "$BASE_URL/logs/app.js")"
if [[ "$logs_js" == "200" ]]; then
  note logs-js "OK 200"
else
  note logs-js "FAIL status=${logs_js:-000} expected 200"
  fail=1
fi

logs_unauth="$(http_code GET "$BASE_URL/logs/api/sessions")"
if [[ "$logs_unauth" == "401" ]]; then
  note logs-unauth-list "OK 401"
else
  note logs-unauth-list "FAIL status=${logs_unauth:-000} expected 401"
  fail=1
fi

logs_post_unauth="$(http_code POST "$BASE_URL/logs/api/sessions/00000000-0000-4000-8000-000000000000/events")"
if [[ "$logs_post_unauth" == "401" ]]; then
  note logs-unauth-ingest "OK 401"
else
  note logs-unauth-ingest "FAIL status=${logs_post_unauth:-000} expected 401"
  fail=1
fi

if [[ -f "$CONFIG" ]]; then
  perm="$(stat -c '%a' "$CONFIG" 2>/dev/null || true)"
  if [[ "$perm" == "600" ]]; then
    note log-config "OK mode 600"
  else
    note log-config "FAIL mode=${perm:-unknown} expected 600"
    fail=1
  fi
else
  note log-config "FAIL missing $CONFIG"
  fail=1
fi

if [[ -d "$SESSIONS_DIR" ]]; then
  dir_perm="$(stat -c '%a' "$SESSIONS_DIR" 2>/dev/null || true)"
  if [[ "$dir_perm" == "700" ]]; then
    note log-store "OK mode 700"
  else
    note log-store "FAIL mode=${dir_perm:-unknown} expected 700"
    fail=1
  fi
else
  note log-store "FAIL missing $SESSIONS_DIR"
  fail=1
fi

auth_code="$(/usr/bin/python3 - "$HOST" "$PORT" "$CONFIG" <<'PY'
import http.client
import json
import sys

host, port, path = sys.argv[1], int(sys.argv[2]), sys.argv[3]
try:
    with open(path, "r", encoding="utf-8") as handle:
        config = json.load(handle)
    conn = http.client.HTTPConnection(host, port, timeout=5)
    try:
        conn.request(
            "GET",
            "/logs/api/sessions",
            headers={
                "Authorization": "Bearer " + config["viewToken"],
                "Accept": "application/json",
            },
        )
        response = conn.getresponse()
        response.read()
        print(response.status)
    finally:
        conn.close()
except Exception:
    print("000")
PY
)" || auth_code="000"
if [[ "$auth_code" == "200" ]]; then
  note logs-auth-list "OK 200"
else
  note logs-auth-list "FAIL status=${auth_code:-000} expected 200"
  fail=1
fi

if [[ "$fail" -eq 0 ]]; then
  echo "HEALTH: OK"
else
  echo "HEALTH: FAILED"
fi
exit "$fail"
