#!/usr/bin/env bash
# Restart through the systemd user unit.
set -euo pipefail
BASE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
exec "$BASE/ctl.sh" restart
