#!/usr/bin/env bash
# Independent offline tests; no Android SDK, APK or network required.
set -euo pipefail
root="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
cd -- "$root"
exec bash "$root/tools/run_heavy.sh" python3 "$root/test/run.py" "${1:-current}"
