#!/usr/bin/env bash
# Does the site work for a visitor? Used on every push, before a release, and on the live site on a schedule.
#   1. /api/health is UP
#   2. the page and its script load, with the security headers
#   3. a sign-in with a wrong password is refused, which needs the database
#   4. with SMOKE_DEMO=1, a demo starts filled in. Not on the live site, where demos would pile up.
# Anything failing is tried again, so a deploy's restart doesn't count as an outage.
#
# Usage: ./smoke.sh [site]        Retry settings: SMOKE_ATTEMPTS, SMOKE_WAIT (seconds)
set -uo pipefail

site="${1:-https://launchkit.ikechi.dev}"
attempts="${SMOKE_ATTEMPTS:-7}"
wait="${SMOKE_WAIT:-30}"

get() { curl -fsS --max-time 15 "$@"; }

health() { get "$site/api/health" | grep -q '"status":"UP"'; }

page() {
  local answer script
  answer=$(get -i "$site/") || return 1
  grep -qi '^content-security-policy:' <<< "$answer" || return 1
  script=$(grep -oE '/assets/[^"]+\.js' <<< "$answer" | head -1)
  [[ -n "$script" ]] && get -o /dev/null "$site$script"
}

signin() {
  [[ $(curl -sS --max-time 15 -o /dev/null -w '%{http_code}' "$site/api/v1/auth/login" -H 'Content-Type: application/json' \
    -d '{"email":"nobody@example.com","password":"not a password"}') == 401 ]]
}

demo() {
  local token
  token=$(get -X POST "$site/api/v1/auth/demo" | grep -oE '"accessToken":"[^"]+' | cut -d'"' -f4)
  [[ -n "$token" ]] && get "$site/api/v1/workspaces" -H "Authorization: Bearer $token" | grep -q 'Harbour Studio'
}

checks=(health page signin)
[[ "${SMOKE_DEMO:-}" == 1 ]] && checks+=(demo)

status=0
for check in "${checks[@]}"; do
  for ((i = 1; ; i++)); do
    if "$check"; then
      echo "ok    $check"
      break
    fi
    if ((i >= attempts)); then
      echo "FAIL  $check, after $attempts attempts on $site"
      [[ -n "${GITHUB_ACTIONS:-}" ]] && echo "::error::$site: the $check check failed"
      status=1
      break
    fi
    sleep "$wait"
  done
done
exit "$status"
