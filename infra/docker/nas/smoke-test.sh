#!/usr/bin/env bash
# Startet den NAS-Stack mit lokal gebauten Images und prüft ihn von
# außen – in vier Phasen:
#   1. Erster Start auf leeren Volumes: Registrierung, Login, Trip anlegen.
#   2. Neustart ohne die Volumes anzufassen (wie Update oder Neustart des NAS): Konto, Trip und
#      Zertifikat müssen noch da sein.
#   3. Betrieb hinter einem Reverse-Proxy des NAS: Anmeldung und API über den HTTP-Port, mit den
#      Headern, die ein solcher Proxy setzt.
#   4. „Mit Google anmelden“: frischer Realm mit Platzhalter-Zugangsdaten, der Google-Button
#      muss vorhanden sein und an Google weiterleiten.
#
# Läuft identisch lokal und in CI (.github/workflows/ci.yml, Job „NAS-Stack startet“). Voraussetzungen:
# docker compose, python3, openssl und die drei Images, z. B. gebaut wie in CI:
#
#   docker build -t local/vacation-planner-backend:ci apps/backend
#   docker build -t local/vacation-planner-frontend:ci apps/frontend
#   docker build -t local/vacation-planner-keycloak:ci infra/docker/keycloak-image
#
# Der Stack läuft unter dem Projektnamen vp-nas-smoke und wird am Ende entfernt, samt Volumes.
#
# Belegte Ports lassen sich verschieben:  HTTP_PORT=18095 HTTPS_PORT=18443 smoke-test.sh
set -euo pipefail

here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

PROJECT="${PROJECT:-vp-nas-smoke}"
export HTTP_PORT="${HTTP_PORT:-8095}"
export HTTPS_PORT="${HTTPS_PORT:-8443}"
# localhost statt IP: Keycloak und Gateway akzeptieren jede Adresse, das Zertifikat enthält DNS:localhost.
export APP_HOST="${APP_HOST:-localhost}"
export APP_URL="${APP_URL:-https://localhost:${HTTPS_PORT}}"
# Werte nur für diesen Testlauf.
export DB_PASSWORD="${DB_PASSWORD:-smoke-db}"
export KC_DB_PASSWORD="${KC_DB_PASSWORD:-smoke-kc-db}"
export KEYCLOAK_ADMIN="${KEYCLOAK_ADMIN:-admin}"
export KEYCLOAK_ADMIN_PASSWORD="${KEYCLOAK_ADMIN_PASSWORD:-smoke-admin}"
export IMAGE_PREFIX="${IMAGE_PREFIX:-local}"
export IMAGE_TAG="${IMAGE_TAG:-ci}"
WAIT_TIMEOUT="${WAIT_TIMEOUT:-300}"

failed=0
pass() { echo "PASS $*"; }
fail() { echo "FAIL $*"; failed=1; }

compose() {
    docker compose -p "$PROJECT" -f "$here/docker-compose.yml" -f "$here/smoke-fast.compose.yml" "$@"
}

san() {
    # Nur die Zeile mit dem Subject Alt Name, ohne Leerzeichen, z. B. DNS:localhost,IP:127.0.0.1
    echo | openssl s_client -connect "localhost:${HTTPS_PORT}" 2>/dev/null \
        | openssl x509 -noout -ext subjectAltName | tail -1 | tr -d ' \t'
}

fingerprint() {
    echo | openssl s_client -connect "localhost:${HTTPS_PORT}" 2>/dev/null \
        | openssl x509 -noout -fingerprint -sha256
}

# Testkonto und Trip des ersten Laufs, für den Lauf nach dem Neustart.
creds="$(mktemp)"
chmod 600 "$creds"

# shellcheck disable=SC2329  # wird über den EXIT-Trap aufgerufen
cleanup() {
    local status=$?
    rm -f "$creds"
    if [ "$status" -ne 0 ]; then
        echo "=== Zustand bei Abbruch"
        compose ps -a || true
        echo "=== Healthchecks (letzte Ergebnisse je Container)"
        for c in $(compose ps -aq 2>/dev/null); do
            docker inspect --format '{{.Name}}: {{if .State.Health}}{{.State.Health.Status}}{{range .State.Health.Log}} | exit {{.ExitCode}}: {{printf "%.200s" .Output}}{{end}}{{else}}ohne Healthcheck{{end}}' "$c" || true
        done
        echo "=== Letzte Logzeilen"
        compose logs --no-color --tail 60 || true
    fi
    compose down -v --remove-orphans >/dev/null 2>&1 || true
    exit "$status"
}
trap cleanup EXIT

# Rückstände eines abgebrochenen Laufs aufräumen.
compose down -v --remove-orphans >/dev/null 2>&1 || true

echo "=== Phase 1: erster Start auf leeren Volumes (Projekt $PROJECT, $APP_URL)"
compose up -d --wait --wait-timeout "$WAIT_TIMEOUT"
pass "Alle Container laufen, Healthchecks grün"

if subject="$(san)"; then
    case "$subject" in
        "DNS:$APP_HOST"*|"IP:$APP_HOST"*) pass "Selbst signiertes Zertifikat für $APP_HOST ($subject)" ;;
        *) fail "Zertifikat enthält $APP_HOST nicht ($subject)" ;;
    esac
else
    fail "Keine TLS-Verbindung zu localhost:${HTTPS_PORT}"
fi
cert_before="$(fingerprint)"

echo "=== Phase 1: Prüfung"
HTTP_URL="http://localhost:${HTTP_PORT}" SMOKE_CREDENTIALS="$creds" python3 "$here/smoke-check.py" || fail "Prüfung beim ersten Start"

# Ende-zu-Ende im Browser (#81): nur, wenn Playwright bereitsteht (CI: npm ci + playwright install)
if [ "${SMOKE_E2E:-0}" = 1 ]; then
    echo "=== Phase 1: Ende-zu-Ende im Browser (Login, Packliste, offline abhaken, Sync)"
    APP_URL="$APP_URL" SMOKE_CREDENTIALS="$creds" node "$here/e2e-smoke.mjs" || fail "Ende-zu-Ende im Browser"
fi

echo "=== Phase 2: Neustart, Volumes bleiben (wie Update oder Neustart des NAS)"
compose down >/dev/null 2>&1
compose up -d --wait --wait-timeout "$WAIT_TIMEOUT"
pass "Stack startet mit vorhandenen Volumes"

if [ -n "$cert_before" ] && [ "$(fingerprint)" = "$cert_before" ]; then
    pass "Zertifikat aus gateway-certs wird wiederverwendet"
else
    fail "Zertifikat nach dem Neustart anders"
fi

echo "=== Phase 2: Prüfung"
HTTP_URL="http://localhost:${HTTP_PORT}" SMOKE_CREDENTIALS="$creds" python3 "$here/smoke-check.py" || fail "Prüfung nach dem Neustart"

echo "=== Phase 3: hinter einem Reverse-Proxy des NAS (Anfragen über den HTTP-Port, mit Proxy-Headern)"
HTTP_URL="http://localhost:${HTTP_PORT}" SMOKE_CREDENTIALS="$creds" SMOKE_VIA_PROXY=1 \
    python3 "$here/smoke-check.py" || fail "Prüfung hinter Reverse-Proxy"

echo '=== Phase 4: „Mit Google anmelden“ (Platzhalter-Zugangsdaten, frischer Realm)'
export GOOGLE_CLIENT_ID=123456789-test.apps.googleusercontent.com GOOGLE_CLIENT_SECRET=GOCSPX-test
compose down -v --remove-orphans >/dev/null 2>&1
compose up -d --wait --wait-timeout "$WAIT_TIMEOUT"
pass "Stack startet mit Google-Anbieter"

echo "=== Phase 4: Prüfung"
HTTP_URL="http://localhost:${HTTP_PORT}" SMOKE_EXPECT_GOOGLE=1 python3 "$here/smoke-check.py" \
    || fail "Prüfung mit Google-Anbieter"
unset GOOGLE_CLIENT_ID GOOGLE_CLIENT_SECRET

echo
if [ "$failed" -eq 0 ]; then
    echo "Smoke-Test bestanden"
else
    echo "Smoke-Test fehlgeschlagen"
fi
exit "$failed"
