#!/usr/bin/env bash
# Idempotent start through the systemd user unit.
set -euo pipefail
BASE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
exec "$BASE/ctl.sh" start
