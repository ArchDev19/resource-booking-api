#!/usr/bin/env bash
# Seeds a running API with demo data, through the public HTTP API (not SQL), so every record
# passes the same validation, authorization and business rules as real traffic.
#
#   ./scripts/seed.sh                         # against http://localhost:8080
#   BASE_URL=http://host:8080 ./scripts/seed.sh
#
# Safe to run more than once: existing users, organization and resources are reused, and
# bookings that already exist are reported as conflicts (409) and skipped.
#
# Creates (password from SEED_PASSWORD, default below; for local demos only):
#   ana.admin@demo.test (ADMIN) · bruno.manager@demo.test (MANAGER) · carla.member@demo.test (MEMBER)
#   organization "Acme Demo" (acme-demo), 4 resources, and bookings for tomorrow (UTC).
set -euo pipefail

BASE_URL="${BASE_URL:-http://localhost:8080}"
API="$BASE_URL/api/v1"
PASSWORD="${SEED_PASSWORD:-demo-password-123}"
command -v jq >/dev/null || { echo "jq is required" >&2; exit 1; }
BODY=$(mktemp)
trap 'rm -f "$BODY"' EXIT

# Prints the response body; fails on any status not listed in $2 (default 2xx).
call() {
  local method=$1 url=$2 expected=${3:-2..} token=${4:-} data=${5:-}
  local args=(-s -o "$BODY" -w '%{http_code}' -X "$method" "$url" -H 'Content-Type: application/json')
  [[ -n $token ]] && args+=(-H "Authorization: Bearer $token")
  [[ -n $data ]] && args+=(-d "$data")
  local status
  status=$(curl "${args[@]}")
  if [[ ! $status =~ ^($expected)$ ]]; then
    echo "✗ $method $url -> $status: $(cat "$BODY")" >&2
    exit 1
  fi
  cat "$BODY"
}

# Logs in first and registers only when the account does not exist yet. This keeps reruns to one
# auth call per user; the API rate-limits /auth/** per IP (10 per minute by default).
user() { # email, display name → access token
  local email=$1 name=$2 credentials response
  credentials=$(jq -n --arg e "$email" --arg p "$PASSWORD" '{email:$e,password:$p}')
  response=$(call POST "$API/auth/login" '200|401' '' "$credentials")
  if [[ $(jq -r '.code // empty' <<<"$response") == invalid-credentials ]]; then
    call POST "$API/auth/register" 201 '' \
      "$(jq -n --arg e "$email" --arg p "$PASSWORD" --arg n "$name" '{email:$e,password:$p,displayName:$n}')" >/dev/null
    response=$(call POST "$API/auth/login" 200 '' "$credentials")
  fi
  jq -r .accessToken <<<"$response"
}

echo "Seeding $BASE_URL"
curl -sf "$BASE_URL/actuator/health" >/dev/null || { echo "API not reachable at $BASE_URL" >&2; exit 1; }

ANA=$(user ana.admin@demo.test "Ana López")
BRUNO=$(user bruno.manager@demo.test "Bruno Díaz")
CARLA=$(user carla.member@demo.test "Carla Ruiz")
echo "✓ users"

ORG=$(call GET "$API/organizations?size=100" 200 "$ANA" | jq -r '.content[] | select(.slug=="acme-demo") | .id')
if [[ -z $ORG ]]; then
  ORG=$(call POST "$API/organizations" 201 "$ANA" '{"name":"Acme Demo","slug":"acme-demo"}' | jq -r .id)
fi
echo "✓ organization $ORG"

for member in "bruno.manager@demo.test MANAGER" "carla.member@demo.test MEMBER"; do
  read -r email role <<<"$member"
  call POST "$API/organizations/$ORG/members" '201|409' "$ANA" \
    "$(jq -n --arg e "$email" --arg r "$role" '{email:$e,role:$r}')" >/dev/null
done
echo "✓ memberships"

call PUT "$API/organizations/$ORG/booking-policy" 200 "$ANA" \
  '{"maxBookingMinutes":240,"minNoticeMinutes":15,"maxAdvanceDays":60,"cancellationNoticeMinutes":60}' >/dev/null
echo "✓ booking policy"

resource() { # name, json body → id (existing active resource with that name is reused)
  local name=$1 body=$2 id
  id=$(call GET "$API/organizations/$ORG/resources?size=100" 200 "$BRUNO" \
    | jq -r --arg n "$name" '.content[] | select(.name==$n) | .id')
  [[ -n $id ]] || id=$(call POST "$API/organizations/$ORG/resources" 201 "$BRUNO" "$body" | jq -r .id)
  echo "$id"
}
ORION=$(resource "Meeting room Orion" '{"name":"Meeting room Orion","type":"ROOM","location":"HQ, 3rd floor","capacity":8,"requiresApproval":false,"description":"Video conferencing, whiteboard"}')
VEGA=$(resource "Boardroom Vega" '{"name":"Boardroom Vega","type":"ROOM","location":"HQ, 5th floor","capacity":16,"requiresApproval":true}')
PROJECTOR=$(resource "Portable projector" '{"name":"Portable projector","type":"EQUIPMENT","requiresApproval":false}')
VAN=$(resource "Delivery van" '{"name":"Delivery van","type":"VEHICLE","location":"Parking B","capacity":3,"requiresApproval":true}')
echo "✓ resources"

DAY=$(date -u -d tomorrow +%Y-%m-%d 2>/dev/null || date -u -v+1d +%Y-%m-%d)
book() { # token, resource, start, end, purpose
  local result
  result=$(call POST "$API/organizations/$ORG/bookings" '201|409' "$1" \
    "$(jq -n --arg r "$2" --arg s "${DAY}T$3:00Z" --arg e "${DAY}T$4:00Z" --arg p "$5" \
      '{resourceId:$r,start:$s,end:$e,purpose:$p}')")
  echo "  $5: $(jq -r 'if .code then "skipped (" + .code + ")" else .status end' <<<"$result")"
}
book "$CARLA" "$ORION" 09:00 10:00 "Team stand-up"
book "$CARLA" "$PROJECTOR" 09:00 10:00 "Stand-up demo"
book "$BRUNO" "$ORION" 10:00 11:30 "Sprint planning"
book "$CARLA" "$VAN" 14:00 16:00 "Client delivery"
book "$BRUNO" "$VEGA" 15:00 16:00 "Quarterly review"
echo "✓ bookings for $DAY"

cat <<SUMMARY

Done. Log in as any demo user with password "$PASSWORD":
  ana.admin@demo.test (ADMIN) · bruno.manager@demo.test (MANAGER) · carla.member@demo.test (MEMBER)
Organization id: $ORG
Try: GET $API/organizations/$ORG/resources/$ORION/availability?from=${DAY}T08:00:00Z&to=${DAY}T18:00:00Z
SUMMARY
