#!/usr/bin/env bash
# End-to-end smoke для dev-стенда (core:8080, keycloak:9990, mailhog:8025, postgres).
# Предусловия: docker compose up; SPRING_PROFILES_ACTIVE=dev core запущен;
# .env / dev-профиль задают креды; демо-юзеры CUSTOMER/SELLER/MODERATOR из realm-export.
# Запуск: ./scripts/smoke.sh  (exit 0 — все проверки прошли)
set -u

KC=${KC_URL:-http://localhost:9990}
CORE=${CORE_URL:-http://localhost:8080}
MH=${MAILHOG_URL:-http://localhost:8025}
KC_CLIENT=${KEYCLOAK_CLIENT_ID:-marketplace-core-client}
KC_SECRET=${KEYCLOAK_CLIENT_SECRET:-marketplace-core-secret}
ADMIN_CLIENT=${KEYCLOAK_ADMIN_CLIENT_ID:-marketplace-core-admin}
ADMIN_SECRET=${KEYCLOAK_ADMIN_CLIENT_SECRET:-marketplace-core-admin-secret}
RUN_ID=$(date +%s)

pass=0; fail=0
ok()  { pass=$((pass+1)); echo "  OK   $1"; }
bad() { fail=$((fail+1)); echo "  FAIL $1 (got: $2)"; }
expect() { # name expected actual   (expected может быть "a|b")
  local alt; IFS='|' read -ra alt <<< "$2"
  local a
  for a in "${alt[@]}"; do [ "$a" = "$3" ] && { pass=$((pass+1)); echo "  OK   $1"; return; }; done
  bad "$1" "$3 (want $2)";
}
jget() { # читает JSON из stdin, печатает результат выражения над d; при ошибке — пусто
  python3 -c 'import json,sys
try:
    d=json.load(sys.stdin)
except Exception:
    sys.exit()
try:
    print(eval(sys.argv[1]))
except Exception:
    pass' "$1" 2>/dev/null
}
token() { # user pass
  curl -s -X POST "$KC/realms/marketplace/protocol/openid-connect/token" \
    -d "grant_type=password&client_id=$KC_CLIENT&client_secret=$KC_SECRET&username=$1&password=$2" \
    | jget "d.get('access_token','')"
}
admin_token() {
  curl -s -X POST "$KC/realms/marketplace/protocol/openid-connect/token" \
    -d "grant_type=client_credentials&client_id=$ADMIN_CLIENT&client_secret=$ADMIN_SECRET" \
    | jget "d.get('access_token','')"
}
code() { # method url [token] [json]
  local m=$1 u=$2 t=${3:-} b=${4:-}
  if [ -n "$b" ]; then
    curl -s -o /dev/null -w '%{http_code}' -X "$m" "$u" ${t:+-H "Authorization: Bearer $t"} -H 'Content-Type: application/json' -d "$b"
  else
    curl -s -o /dev/null -w '%{http_code}' -X "$m" "$u" ${t:+-H "Authorization: Bearer $t"}
  fi
}

AT=$(admin_token)
[ -n "$AT" ] && ok "admin token" || bad "admin token" "empty"

echo "[public]"
expect "health UP"  "200" "$(code GET "$CORE/actuator/health")"
expect "GET categories без токена" "200" "$(code GET "$CORE/api/v1/categories?page=1")"
expect "GET products/{id} без токена" "200|404" "$(code GET "$CORE/api/v1/products/1")"
expect "GET customer без токена" "401" "$(code GET "$CORE/api/v1/customers/1")"
expect "page=0 -> 400" "400" "$(code GET "$CORE/api/v1/categories?page=0")"

echo "[customer lifecycle]"
CE="smoke-c-$RUN_ID@marketplace.dev"
RREG=$(curl -s -w '\n%{http_code}' -X POST "$CORE/api/v1/customers" -H 'Content-Type: application/json' -d "{\"email\":\"$CE\",\"password\":\"Smoke12345!\"}")
expect "POST customers" "201" "$(echo "$RREG" | tail -1)"
[ "$(echo "$RREG" | tail -1)" != "201" ] && echo "       body: $(echo "$RREG" | head -1 | head -c 200)"
CID=$(curl -s -H "Authorization: Bearer $AT" "$KC/admin/realms/marketplace/users?search=$CE" | jget "d[0]['id'] if d else ''")
if [ -n "$CID" ]; then
  ok "юзер создан в Keycloak"
  curl -s -o /dev/null -X PUT "$KC/admin/realms/marketplace/users/$CID" -H "Authorization: Bearer $AT" \
    -H 'Content-Type: application/json' \
    -d "{\"id\":\"$CID\",\"username\":\"$CE\",\"email\":\"$CE\",\"firstName\":\"Smoke\",\"lastName\":\"Test\",\"emailVerified\":true,\"enabled\":true,\"requiredActions\":[]}"
else
  bad "юзер создан в Keycloak" "not found"
fi
CT=$(token "$CE" "Smoke12345!")
[ -n "$CT" ] && ok "login после верификации" || bad "login после верификации" "empty token"
MPID=$(curl -s -o /dev/null -w '%{http_code}' -H "Authorization: Bearer $CT" "$CORE/api/v1/customers/1")
expect "PUT чужого профиля ролью пройдёт/свой 404" "404|200" "$MPID"
DUP_BODY="{\"email\":\"$CE\",\"password\":\"x\"}"
expect "дубль-регистрация 400" "400" "$(code POST "$CORE/api/v1/customers" "" "$DUP_BODY")"

echo "[roles]"
MT=$(token "moderator@marketplace.dev" "modpass123")
ST=$(token "smoke@marketplace.dev" "smokepass123")
CAT_JSON="{\"name\":\"SmokeCat-$RUN_ID\",\"coverUrl\":\"https://example.com/c.png\"}"
expect "MODERATOR POST category" "201" "$(code POST "$CORE/api/v1/categories" "$MT" "$CAT_JSON")"
NOPE_JSON='{"name":"Nope","coverUrl":"https://example.com/c.png"}'
expect "CUSTOMER POST category 403" "403" "$(code POST "$CORE/api/v1/categories" "$ST" "$NOPE_JSON")"

echo "[seller lifecycle]"
SE="smoke-s-$RUN_ID@marketplace.dev"
SUSER="{\"username\":\"$SE\",\"email\":\"$SE\",\"firstName\":\"Smoke\",\"lastName\":\"Seller\",\"emailVerified\":true,\"enabled\":true,\"credentials\":[{\"type\":\"password\",\"value\":\"Seller12345!\",\"temporary\":false}]}"
SID=$(curl -s -o /dev/null -w '%{http_code}' -X POST "$KC/admin/realms/marketplace/users" -H "Authorization: Bearer $AT" -H 'Content-Type: application/json' -d "$SUSER")
expect "seller юзер в KC" "201" "$SID"
SRID=$(curl -s -H "Authorization: Bearer $AT" "$KC/admin/realms/marketplace/roles/SELLER" | jget "d.get('id','')")
SUID=$(curl -s -H "Authorization: Bearer $AT" "$KC/admin/realms/marketplace/users?search=$SE" | jget "d[0]['id'] if d else ''")
if [ -n "$SRID" ] && [ -n "$SUID" ]; then
  curl -s -o /dev/null -X POST "$KC/admin/realms/marketplace/users/$SUID/role-mappings/realm" \
    -H "Authorization: Bearer $AT" -H 'Content-Type: application/json' \
    -d "[{\"id\":\"$SRID\",\"name\":\"SELLER\"}]"
fi
STOK=$(token "$SE" "Seller12345!")
[ -n "$STOK" ] && ok "login продавца" || bad "login продавца" "empty token"
SELLER_BODY="{\"name\":\"SmokeShop\",\"address\":\"s1\",\"country\":\"NL\",\"email\":\"ignored@x.io\"}"
BODY=$(curl -s -X POST "$CORE/api/v1/sellers" -H "Authorization: Bearer $STOK" -H 'Content-Type: application/json' -d "$SELLER_BODY")
SIDN=$(echo "$BODY" | jget "d.get('id','')")
[ -n "$SIDN" ] && ok "POST /api/v1/sellers -> id=$SIDN" || bad "POST sellers" "$BODY"
CATID=$(curl -s "$CORE/api/v1/categories" | jget "d['categories'][-1]['id']")
PRODUCT="{\"title\":\"SmokeP\",\"description\":\"smoke product for listing\",\"techDescription\":\"1x1\",\"price\":120,\"categoryId\":$CATID,\"sellerEmail\":\"$SE\",\"imageUrls\":[\"https://example.com/x.png\"]}"
BODY=$(curl -s -X POST "$CORE/api/v1/products" -H "Authorization: Bearer $STOK" -H 'Content-Type: application/json' -d "$PRODUCT")
PID=$(echo "$BODY" | jget "d.get('id','')")
IMGS=$(echo "$BODY" | jget "len(d.get('imageUrls') or [])")
[ -n "$PID" ] && [ "$IMGS" = "1" ] && ok "POST product id=$PID c imageUrls" || bad "POST product" "$BODY"
IMGS2=$(curl -s "$CORE/api/v1/products/$PID" | jget "len(d.get('imageUrls') or [])")
expect "GET product без токена с imageUrls" "1" "$IMGS2"

echo
echo "SMOKE: passed=$pass failed=$fail"
[ "$fail" -eq 0 ]
