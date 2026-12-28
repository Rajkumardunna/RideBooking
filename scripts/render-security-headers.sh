#!/usr/bin/env bash
# Puts the security headers of infrastructure/dev/security-headers.inc on a Render static site (Render does not
# use our nginx). Only missing headers are added, so it is safe to run on every deploy. A header that is already
# set in Render with another value is kept and reported.
# Never fails the build: a site without the headers still works, so problems are shown as warnings.
# Usage: RENDER_API_KEY=... API_URL=https://api.example scripts/render-security-headers.sh <service id> <label>
set -uo pipefail

service_id="${1:-}"
label="${2:-site}"
inc="$(dirname "$0")/../infrastructure/dev/security-headers.inc"
api="${RENDER_API_BASE:-https://api.render.com/v1}/services/$service_id/headers"
origin="$(printf '%s' "${API_URL:-}" | tr -d '\r\n ' | sed -E 's#^(https?://[^/]+).*#\1#')"

warn() { echo "::warning::$label security headers: $1"; }

if [ -z "$service_id" ] || [ -z "${RENDER_API_KEY:-}" ] || [[ ! "$origin" =~ ^https?://[^[:space:]]+$ ]]; then
  warn "not set (missing service ID, Render key or API address)"
  exit 0
fi

call() { curl --fail-with-body --silent --show-error --max-time 30 -H "Authorization: Bearer $RENDER_API_KEY" -H "Accept: application/json" "$@"; }

if ! current="$(call "$api?limit=100")"; then
  warn "could not read the current ones"
  exit 0
fi
# Each entry may be the header itself or wrapped, for example {"cursor":..,"headers":{..}}.
if ! current="$(printf '%s' "$current" | jq -c '[.. | objects | select((.name | type) == "string" and has("value"))]')"; then
  warn "unexpected answer from Render"
  exit 0
fi

while IFS= read -r line; do
  [[ "$line" =~ ^add_header[[:space:]]+([A-Za-z-]+)[[:space:]]+\"(.*)\"[[:space:]]+always\;$ ]] || continue
  name="${BASH_REMATCH[1]}"
  value="${BASH_REMATCH[2]//\\\"/\"}"
  value="${value//\$\{RB_API_ORIGIN\}/$origin}"
  old="$(printf '%s' "$current" | jq -r --arg n "$name" '[.[] | select((.name | ascii_downcase) == ($n | ascii_downcase))][0].value // empty')"
  if [ "$old" = "$value" ]; then
    echo "$label: $name is set"
  elif [ -n "$old" ]; then
    warn "$name has another value in Render, kept as it is"
  elif call -o /dev/null -X POST "$api" -H "Content-Type: application/json" \
      -d "$(jq -nc --arg n "$name" --arg v "$value" '{path: "/*", name: $n, value: $v}')"; then
    echo "$label: $name added"
  else
    warn "$name could not be added"
  fi
done < <(tr -d '\r' < "$inc")
