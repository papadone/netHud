#!/usr/bin/env bash
# Use the host's shared lock when installed; ordinary Linux hosts need no wrapper.
set -euo pipefail
(( $# > 0 )) || { echo 'run_heavy: command required' >&2; exit 2; }
if [[ ${NETHUD_HEAVY_ACTIVE:-0} == 1 ]]; then
  exec "$@"
fi
heavy="$(command -v vps-heavy || true)"
if [[ -z "$heavy" && -e "$HOME/.local/bin/vps-heavy" ]]; then
  heavy="$HOME/.local/bin/vps-heavy"
fi
if [[ -n "$heavy" ]]; then
  [[ -x "$heavy" ]] || { echo 'run_heavy: installed vps-heavy is not executable' >&2; exit 2; }
  exec "$heavy" env NETHUD_HEAVY_ACTIVE=1 "$@"
fi
exec env NETHUD_HEAVY_ACTIVE=1 "$@"
