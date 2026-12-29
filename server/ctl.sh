#!/usr/bin/env bash
# Lifecycle control for the MWI update + startup-log service.
# systemd (user unit) is the single supervisor: it starts the service on boot
# (with lingering enabled) and restarts it after a crash.
set -euo pipefail

UNIT="mwi-update.service"
export XDG_RUNTIME_DIR="${XDG_RUNTIME_DIR:-/run/user/$(id -u)}"
export DBUS_SESSION_BUS_ADDRESS="${DBUS_SESSION_BUS_ADDRESS:-unix:path=$XDG_RUNTIME_DIR/bus}"

usage() {
  echo "usage: $(basename "$0") {start|stop|restart|status}" >&2
  exit 2
}

[[ $# -eq 1 ]] || usage
ACTION="$1"
case "$ACTION" in
  start|stop|restart|status) ;;
  *) usage ;;
esac

if ! command -v systemctl >/dev/null 2>&1; then
  echo "ERROR: systemctl not found; $UNIT is managed by systemd --user" >&2
  exit 1
fi

case "$ACTION" in
  start)
    systemctl --user start "$UNIT"
    systemctl --user is-active --quiet "$UNIT"
    echo "started: $UNIT (systemd --user)"
    ;;
  stop)
    systemctl --user stop "$UNIT"
    echo "stopped: $UNIT"
    ;;
  restart)
    systemctl --user restart "$UNIT"
    systemctl --user is-active --quiet "$UNIT"
    echo "restarted: $UNIT (systemd --user)"
    ;;
  status)
    systemctl --user --no-pager -l status "$UNIT"
    ;;
esac
