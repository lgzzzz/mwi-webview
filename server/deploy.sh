#!/usr/bin/env bash
# Idempotent deploy of the MWI update + startup-log service to lgz.
#
#   server/deploy.sh [ssh-target]
#
# - stops a legacy manually-managed mwi_http.py (pidfile/lock) once;
# - keeps running systemd code hot until files are copied, then restarts;
# - preserves mwi/ (update files), server.log, logs/ and the token config;
# - installs the user-level systemd unit, enables lingering and the unit;
# - never prints token values.
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
TARGET="${1:-lgz}"
REMOTE_DIR="/home/lgz/mwi-update"
UNIT="mwi-update.service"
SSH_OPTS=(-o BatchMode=yes -o ConnectTimeout=10)
FILES=(
  mwi_http.py
  log_store.py
  mint_config.py
  viewer
  ctl.sh
  start.sh
  stop.sh
  restart.sh
  healthcheck.sh
  mwi-update.service
  README.md
)

for file in "${FILES[@]}"; do
  if [[ ! -e "$ROOT_DIR/server/$file" ]]; then
    echo "ERROR: missing server/$file" >&2
    exit 1
  fi
done

if ! ssh "${SSH_OPTS[@]}" "$TARGET" true; then
  echo "ERROR: cannot connect to $TARGET over SSH" >&2
  exit 1
fi

echo "[1/5] preflight and legacy migration on $TARGET"
mode="$(ssh "${SSH_OPTS[@]}" "$TARGET" 'bash -s' <<'REMOTE'
set -euo pipefail
export XDG_RUNTIME_DIR="${XDG_RUNTIME_DIR:-/run/user/$(id -u)}"
export DBUS_SESSION_BUS_ADDRESS="${DBUS_SESSION_BUS_ADDRESS:-unix:path=$XDG_RUNTIME_DIR/bus}"
DIR="/home/lgz/mwi-update"

if systemctl --user is-active --quiet mwi-update.service 2>/dev/null; then
  echo "MODE=systemd-active"
  exit 0
fi

if [[ -x "$DIR/ctl.sh" ]]; then
  "$DIR/ctl.sh" stop >/dev/null 2>&1 || true
fi

pids="$(pgrep -f "/usr/bin/python3 $DIR/mwi_http.py" || true)"
if [[ -n "$pids" ]]; then
  for pid in $pids; do
    kill -TERM "$pid" 2>/dev/null || true
  done
  for _ in $(seq 1 50); do
    alive=0
    for pid in $pids; do
      if kill -0 "$pid" 2>/dev/null; then
        alive=1
      fi
    done
    [[ "$alive" -eq 0 ]] && break
    sleep 0.1
  done
  for pid in $pids; do
    if kill -0 "$pid" 2>/dev/null; then
      kill -KILL "$pid" 2>/dev/null || true
    fi
  done
fi

for _ in $(seq 1 50); do
  if ! ss -ltnH "sport = :18080" 2>/dev/null | grep -q .; then
    echo "MODE=clean"
    exit 0
  fi
  sleep 0.1
done
echo "ERROR: port 18080 is held by an unknown process; refusing to continue" >&2
ss -ltnpH "sport = :18080" >&2 || true
exit 1
REMOTE
)"
echo "      $mode"

echo "[2/5] copy server files to $TARGET:$REMOTE_DIR"
ssh "${SSH_OPTS[@]}" "$TARGET" "mkdir -p '$REMOTE_DIR'"
TAR_OPTS=()
if tar --version 2>/dev/null | grep -qi 'bsdtar'; then
  # Avoid macOS xattr pax headers that GNU tar on lgz warns about.
  TAR_OPTS=(--no-xattrs)
fi
COPYFILE_DISABLE=1 tar "${TAR_OPTS[@]}" -C "$ROOT_DIR/server" -cf - "${FILES[@]}" \
  | ssh "${SSH_OPTS[@]}" "$TARGET" "tar -xf - -C '$REMOTE_DIR'"

echo "[3/5] configure tokens, permissions and systemd user unit"
ssh "${SSH_OPTS[@]}" "$TARGET" 'bash -s' <<'REMOTE'
set -euo pipefail
export XDG_RUNTIME_DIR="${XDG_RUNTIME_DIR:-/run/user/$(id -u)}"
export DBUS_SESSION_BUS_ADDRESS="${DBUS_SESSION_BUS_ADDRESS:-unix:path=$XDG_RUNTIME_DIR/bus}"
umask 077
DIR="/home/lgz/mwi-update"

/usr/bin/python3 "$DIR/mint_config.py" "$DIR/mwi-log-config.json"
chmod 600 "$DIR/mwi-log-config.json"
mkdir -p "$DIR/logs/sessions"
chmod 700 "$DIR/logs" "$DIR/logs/sessions"

# Normalise published file modes and drop legacy macOS AppleDouble leftovers.
find "$DIR" -maxdepth 2 -type f -name '._*' -delete
chmod 755 "$DIR/viewer"
chmod 644 "$DIR/log_store.py" "$DIR/README.md" "$DIR/mwi-update.service"
chmod 644 "$DIR/viewer/index.html" "$DIR/viewer/app.js" "$DIR/viewer/style.css"
chmod 755 "$DIR/mwi_http.py" "$DIR/mint_config.py" \
  "$DIR/ctl.sh" "$DIR/start.sh" "$DIR/stop.sh" "$DIR/restart.sh" "$DIR/healthcheck.sh"

install -d "$HOME/.config/systemd/user"
install -m 0644 "$DIR/mwi-update.service" "$HOME/.config/systemd/user/mwi-update.service"
rm -f "$DIR/mwi-http.pid" "$DIR/.mwi-http.lock"

linger="$(loginctl show-user "$(id -un)" -p Linger 2>/dev/null | sed -n 's/^Linger=//p' || true)"
if [[ "$linger" != "yes" ]]; then
  loginctl enable-linger "$(id -un)"
fi

systemctl --user daemon-reload
systemctl --user enable mwi-update.service >/dev/null
if systemctl --user is-active --quiet mwi-update.service; then
  systemctl --user restart mwi-update.service
else
  systemctl --user start mwi-update.service
fi
REMOTE

echo "[4/5] wait for $UNIT to become active and listen on 18080"
ssh "${SSH_OPTS[@]}" "$TARGET" 'bash -s' <<'REMOTE'
set -euo pipefail
export XDG_RUNTIME_DIR="${XDG_RUNTIME_DIR:-/run/user/$(id -u)}"
export DBUS_SESSION_BUS_ADDRESS="${DBUS_SESSION_BUS_ADDRESS:-unix:path=$XDG_RUNTIME_DIR/bus}"
ready=0
for _ in $(seq 1 100); do
  if systemctl --user is-active --quiet mwi-update.service \
    && ss -ltnH "sport = :18080" 2>/dev/null | grep -q "0.0.0.0:18080"; then
    ready=1
    break
  fi
  sleep 0.1
done
if [[ "$ready" -ne 1 ]]; then
  echo "ERROR: mwi-update.service did not become ready" >&2
  systemctl --user --no-pager --lines=30 status mwi-update.service >&2 || true
  exit 1
fi
REMOTE

echo "[5/5] healthcheck"
ssh "${SSH_OPTS[@]}" "$TARGET" "$REMOTE_DIR/healthcheck.sh"

cat <<EOF
Deployed to $TARGET:$REMOTE_DIR
Viewer:  http://101.133.156.172:18080/logs/
Tokens:  $REMOTE_DIR/mwi-log-config.json (mode 600, never printed by this script)
Service: systemctl --user status $UNIT
App config: copy uploadUrl/uploadToken into repo-root log.properties (see server/README.md)
EOF
