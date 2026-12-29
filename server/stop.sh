#!/usr/bin/env bash
# Stop the systemd user unit (it will not be restarted after an explicit stop).
set -euo pipefail
BASE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
exec "$BASE/ctl.sh" stop
