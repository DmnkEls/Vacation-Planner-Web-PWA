#!/usr/bin/env bash
# Prüft das echte Zertifikat des NAS-Stacks gegen eine lokale Zertifikatsstelle: Pebble, der Test-
# Nachbau von Let's Encrypt, und einen Nachbau der DuckDNS-Schnittstelle (duckdns-mock.py). Außer zum
# Ziehen der Images ist dafür kein Internet nötig.
#
# Läuft identisch lokal und in CI (.github/workflows/ci.yml, Job „NAS-Stack mit echtem
# Zertifikat“). Voraussetzungen: docker compose, python3, curl, openssl und das Frontend-Image,
# z. B. gebaut wie in CI:
#
#   docker build -t local/vacation-planner-frontend:ci apps/frontend
#
# Fünf Schritte:
#   1. Falscher Token: „certs“ bricht mit Fehler ab, das Frontend läuft mit dem selbst signierten
#      Zertifikat weiter.
#   2. Korrigierter Token: Nach dem Neustart stellt „certs“ aus, obwohl der erste Versuch eine
#      angefangene Konfiguration hinterlassen hat. Das Frontend liefert das neue Zertifikat mit
#      vollständiger Kette.
#   3. Erneuerung, wie sie der Zeitplan des Images auslöst: neues Zertifikat, nginx lädt neu.
#   4. Unvollständiges Zertifikat: nginx behält das alte, bis Zertifikat und Schlüssel wieder
#      zusammenpassen.
#   5. Neustart mit erhaltenen Volumes: dasselbe Zertifikat, keine erneute Ausstellung.
#
# Der Stack läuft unter dem Projektnamen vp-nas-acme und wird am Ende entfernt, samt Volumes.
# Belegte Ports lassen sich verschieben, z. B.:
#   HTTP_PORT=18095 HTTPS_PORT=18443 SMOKE_PEBBLE_PORT=25000 SMOKE_MOCK_PORT=28080 smoke-test-acme.sh
set -euo pipefail

here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

PROJECT="${PROJECT:-vp-nas-acme}"
export HTTP_PORT="${HTTP_PORT:-8095}"
export HTTPS_PORT="${HTTPS_PORT:-8443}"
# Werte nur für diesen Testlauf. Backend, Keycloak und Datenbanken starten hier nicht; ihre
# Variablen sind nur zum Ausfüllen der Compose-Datei nötig.
export APP_HOST=localhost APP_URL="https://localhost:${HTTPS_PORT}"
export DB_PASSWORD=smoke-db KC_DB_PASSWORD=smoke-kc-db KEYCLOAK_ADMIN_PASSWORD=smoke-admin
export IMAGE_PREFIX="${IMAGE_PREFIX:-local}"
export IMAGE_TAG="${IMAGE_TAG:-ci}"
export SMOKE_PEBBLE_PORT="${SMOKE_PEBBLE_PORT:-15000}"
export SMOKE_MOCK_PORT="${SMOKE_MOCK_PORT:-18080}"
# Token, den der DuckDNS-Nachbau erwartet. Was certs erhält (SMOKE_DUCKDNS_TOKEN), setzt jeder Schritt.
export SMOKE_MOCK_TOKEN="${SMOKE_MOCK_TOKEN:-smoke-duckdns-token}"
WAIT_TIMEOUT="${WAIT_TIMEOUT:-180}"

PEBBLE_IMAGE=ghcr.io/letsencrypt/pebble:sha-5caaab3
DOMAIN=vp-smoke.duckdns.org
DOMAIN_SHORT=vp-smoke
TOKEN="$SMOKE_MOCK_TOKEN"

pass() { echo "PASS $*"; }
die() { echo "FAIL $*"; exit 1; }

compose() {
    docker compose -p "$PROJECT" -f "$here/docker-compose.yml" -f "$here/smoke-acme.compose.yml" \
        --profile acme "$@"
}

# wartet_bis "<Was>" <Sekunden> <Befehl...>: prüft alle zwei Sekunden, bis der Befehl erfolgreich ist.
wartet_bis() {
    local what=$1 timeout=$2
    shift 2
    local deadline=$(( $(date +%s) + timeout ))
    until "$@" >/dev/null 2>&1; do
        [ "$(date +%s)" -lt "$deadline" ] || die "Zeitüberschreitung nach ${timeout} s: $what"
        sleep 2
    done
}

# Die Zertifikatskette, die das Frontend für DOMAIN ausliefert (alle Zertifikate der Kette).
kette() {
    echo | openssl s_client -connect "127.0.0.1:${HTTPS_PORT}" -servername "$DOMAIN" -showcerts 2>/dev/null \
        | sed -n '/BEGIN CERTIFICATE/,/END CERTIFICATE/p'
}
san() { kette | openssl x509 -noout -ext subjectAltName 2>/dev/null | tail -1 | tr -d ' \t'; }
fingerabdruck() { kette | openssl x509 -noout -fingerprint -sha256 2>/dev/null; }
ist_acme_zertifikat() { [ "$(san)" = "DNS:$DOMAIN" ]; }
andere_als() { [ -n "$1" ] && [ "$(fingerabdruck)" != "$1" ]; }
certs_beendet() { [ -n "$certs_id" ] && [ "$(docker inspect -f '{{.State.Status}}' "$certs_id")" = exited ]; }

# Ruft die Seite wie ein Browser auf: curl prüft Name und Kette gegen die Wurzel der Test-Zertifikatsstelle.
https_status() {
    curl -s -m 10 -o /dev/null -w '%{http_code}' --cacert "$tmp/pebble-root.pem" \
        --resolve "$DOMAIN:$HTTPS_PORT:127.0.0.1" "https://$DOMAIN:${HTTPS_PORT}/"
}

# Prüft Zertifikat und Zwischenzertifikat gegen die Wurzel der Test-Zertifikatsstelle.
kette_gueltig() {
    kette > "$tmp/geliefert.pem"
    awk '/BEGIN CERTIFICATE/{n++} n==1' "$tmp/geliefert.pem" > "$tmp/blatt.pem"
    awk '/BEGIN CERTIFICATE/{n++} n>=2' "$tmp/geliefert.pem" > "$tmp/zwischen.pem"
    [ -s "$tmp/zwischen.pem" ] || return 1
    openssl verify -CAfile "$tmp/pebble-root.pem" -untrusted "$tmp/zwischen.pem" "$tmp/blatt.pem" >/dev/null 2>&1
}

mock_protokoll() {
    # $1: "abgelehnt" (Token falsch) oder "gesetzt-und-entfernt" (Ablauf einer Ausstellung)
    python3 - "$tmp/duckdns-requests.jsonl" "$1" "$DOMAIN_SHORT" <<'EOF'
import json
import sys

path, expect, domain = sys.argv[1:4]
eintraege = [json.loads(zeile) for zeile in open(path) if zeile.strip()]
abgelehnt = [e for e in eintraege if e.get("action") in ("rejected", "error", "unexpected")]
gesetzt = [e for e in eintraege if e.get("action") == "set"]
entfernt = [e for e in eintraege if e.get("action") == "clear"]
if expect == "abgelehnt":
    ok = any(e.get("domain") == domain for e in abgelehnt)
else:
    ok = (
        not abgelehnt
        and gesetzt
        and entfernt
        and gesetzt[-1]["domain"] == domain
        and gesetzt[-1]["txt"]
        and entfernt[-1]["txt"] == gesetzt[-1]["txt"]
        and eintraege.index(gesetzt[-1]) < eintraege.index(entfernt[-1])
    )
sys.exit(0 if ok else 1)
EOF
}

# Bringt das Zertifikat „fällig“ und führt genau den Befehl aus, den der Zeitplan des Images nutzt.
erneuern_wie_zeitplan() {
    compose exec -T certs sed -i 's/^Le_NextRenewTime=.*/Le_NextRenewTime=0/' \
        "/acme.sh/${DOMAIN}_ecc/${DOMAIN}.conf"
    # acme.sh druckt unter anderem das Zertifikat; die Ausgabe gehört nicht in den Testbericht.
    compose exec -T -e NO_ARI=1 certs /acmebin/acme.sh --cron --home /acmebin --config-home /acme.sh \
        > "$tmp/erneuerung.log" 2>&1
}

testumgebung_starten() {
    compose up -d --no-deps pebble-challtestsrv duckdns-mock
    wartet_bis "der DuckDNS-Nachbau erreichbar ist" "$WAIT_TIMEOUT" mock_erreicht
    # Pebble sucht seinen DNS-Server beim Start: erst starten, wenn die Test-Umgebung läuft.
    compose up -d --no-deps pebble
    wartet_bis "Pebble erreichbar ist" "$WAIT_TIMEOUT" \
        curl -sf -m 5 --cacert "$tmp/pebble.minica.pem" "https://127.0.0.1:${SMOKE_PEBBLE_PORT}/roots/0" \
        -o "$tmp/pebble-root.pem"
    mock_protokoll_leeren
}
# Die Anfrage aus der Erreichbarkeitsprüfung gehört nicht zum Test. Die Datei gehört dem Container,
# daher leert sie auch dieser.
mock_protokoll_leeren() { compose exec -T duckdns-mock sh -c ': > /smoke/duckdns-requests.jsonl'; }
mock_erreicht() {
    curl -s -m 5 --cacert "$tmp/ca-bundle.pem" --resolve "www.duckdns.org:${SMOKE_MOCK_PORT}:127.0.0.1" \
        "https://www.duckdns.org:${SMOKE_MOCK_PORT}/update?domains=probe&token=probe" | grep -qx KO
}

tmp="$(mktemp -d)"
chmod 700 "$tmp"
export SMOKE_DIR="$tmp" SMOKE_CA_BUNDLE="$tmp/ca-bundle.pem"

# shellcheck disable=SC2329  # wird über den EXIT-Trap aufgerufen
aufraeumen() {
    local status=$?
    if [ "$status" -ne 0 ]; then
        echo "=== Zustand bei Abbruch"
        compose ps -a || true
        echo "=== Log von certs (Ende)"
        compose logs --no-color --tail 40 certs || true
        echo "=== Log von frontend (Ende)"
        compose logs --no-color --tail 20 frontend || true
        if [ -f "$tmp/erneuerung.log" ]; then
            echo "=== Letzte Erneuerung (Ende)"
            tail -20 "$tmp/erneuerung.log"
        fi
        echo "=== Pebble: DNS-Server und Prüfergebnisse"
        compose logs --no-color pebble 2>/dev/null | grep -iE 'dns|txt|valid|error' | tail -12 || true
        echo "=== DNS-Abfragen, die bei der Test-Umgebung ankamen"
        compose exec -T -e DOMAIN="$DOMAIN" duckdns-mock python3 -c '
import json, os, urllib.request
r = urllib.request.Request("http://pebble-challtestsrv:8055/dns-request-history",
                           data=json.dumps({"host": "_acme-challenge." + os.environ["DOMAIN"]}).encode(),
                           method="POST")
print(urllib.request.urlopen(r, timeout=5).read().decode() or "(keine)")
' 2>/dev/null || echo "(nicht abrufbar)"
        echo "=== Anfragen an den DuckDNS-Nachbau"
        cat "$tmp/duckdns-requests.jsonl" 2>/dev/null || echo "(keine)"
    fi
    compose down -v --remove-orphans >/dev/null 2>&1 || true
    rm -rf "$tmp"
    exit "$status"
}
trap aufraeumen EXIT

# Rückstände eines abgebrochenen Laufs aufräumen.
compose down -v --remove-orphans >/dev/null 2>&1 || true

# Test-Zertifikate: eine eigene kleine CA für den DuckDNS-Nachbau und Pebbles CA aus dessen Image.
printf 'basicConstraints=CA:FALSE\nkeyUsage=digitalSignature,keyEncipherment\nextendedKeyUsage=serverAuth\nsubjectAltName=DNS:www.duckdns.org\n' > "$tmp/duckdns.ext"
openssl req -x509 -newkey rsa:2048 -nodes -days 2 -subj "/CN=Smoke Test CA" \
    -addext "basicConstraints=critical,CA:TRUE" -addext "keyUsage=critical,keyCertSign,cRLSign" \
    -keyout "$tmp/duckdns-ca.key" -out "$tmp/duckdns-ca.crt" 2>/dev/null
openssl req -newkey rsa:2048 -nodes -subj "/CN=www.duckdns.org" \
    -keyout "$tmp/duckdns.key" -out "$tmp/duckdns.csr" 2>/dev/null
openssl x509 -req -in "$tmp/duckdns.csr" -CA "$tmp/duckdns-ca.crt" -CAkey "$tmp/duckdns-ca.key" -CAcreateserial \
    -days 2 -sha256 -out "$tmp/duckdns.crt" -extfile "$tmp/duckdns.ext" 2>/dev/null
cid="$(docker create "$PEBBLE_IMAGE")"
docker cp -q "$cid:/test/certs/pebble.minica.pem" "$tmp/pebble.minica.pem"
docker rm -f "$cid" >/dev/null
cat "$tmp/pebble.minica.pem" "$tmp/duckdns-ca.crt" > "$tmp/ca-bundle.pem"

echo "=== Schritt 1: falscher Token (Projekt $PROJECT, https://$DOMAIN:$HTTPS_PORT)"
export SMOKE_DUCKDNS_TOKEN=falscher-token
testumgebung_starten
compose up -d --no-deps frontend certs
certs_id="$(compose ps -q certs)"
wartet_bis 'certs beendet sich' "$WAIT_TIMEOUT" certs_beendet
[ "$(docker inspect -f '{{.State.ExitCode}}' "$certs_id")" = 1 ] || die 'certs endet nicht mit Fehlercode 1'
mock_protokoll abgelehnt || die "Der DuckDNS-Nachbau hat keine Anfrage mit falschem Token erhalten"
pass 'certs bricht bei falschem Token mit Fehler ab'

wartet_bis "das Frontend antwortet" "$WAIT_TIMEOUT" curl -skf -m 5 -o /dev/null "https://localhost:$HTTPS_PORT/"
case "$(san)" in
    "DNS:$APP_HOST"*) pass "Frontend läuft weiter, mit dem selbst signierten Zertifikat für $APP_HOST ($(san))" ;;
    *) die "Frontend liefert nicht das selbst signierte Zertifikat, sondern: $(san)" ;;
esac
compose run --rm --no-deps --entrypoint sh certs -c "test -f /acme.sh/${DOMAIN}_ecc/${DOMAIN}.conf" \
    || die 'Nach dem Fehlschlag liegt keine Konfiguration vor; Schritt 2 prüft dann den Neustart nicht'
pass 'Der Fehlschlag hinterlässt eine angefangene Konfiguration (Ausgangslage für Schritt 2)'

echo "=== Schritt 2: korrigierter Token, certs startet neu – erste Ausstellung"
export SMOKE_DUCKDNS_TOKEN="$TOKEN"
mock_protokoll_leeren
compose up -d --no-deps --force-recreate certs
wartet_bis "das Frontend das Zertifikat für $DOMAIN liefert" "$WAIT_TIMEOUT" ist_acme_zertifikat
pass "Frontend liefert das ausgestellte Zertifikat für $DOMAIN ($(san))"
kette_gueltig || die "Die gelieferte Kette ist nicht bis zur Wurzel der Zertifikatsstelle gültig"
pass "Kette vollständig: $(grep -c 'BEGIN CERTIFICATE' "$tmp/geliefert.pem") Zertifikate, gültig bis zur Wurzel"
[ "$(https_status)" = 200 ] || die "Aufruf mit geprüftem Zertifikat liefert HTTP $(https_status)"
pass "Aufruf wie im Browser (Name und Kette geprüft): HTTP 200"
[ "$(compose exec -T frontend stat -c %a /certs/key.pem)" = 600 ] || die "Der private Schlüssel ist nicht nur für root lesbar"
pass "Privater Schlüssel nur für root lesbar (600)"
mock_protokoll gesetzt-und-entfernt || die "Der DuckDNS-Nachbau hat den Prüfeintrag nicht gesetzt und wieder entfernt"
pass "DuckDNS-Modul: Prüfeintrag gesetzt, nach der Prüfung wieder entfernt"

echo "=== Schritt 3: Erneuerung über den Zeitplan des Images"
vorher="$(fingerabdruck)"
erneuern_wie_zeitplan
wartet_bis "das Frontend das erneuerte Zertifikat liefert" "$WAIT_TIMEOUT" andere_als "$vorher"
kette_gueltig || die "Die gelieferte Kette ist nach der Erneuerung nicht gültig"
[ "$(https_status)" = 200 ] || die "Nach der Erneuerung liefert der Aufruf HTTP $(https_status)"
pass "Erneuertes Zertifikat wird ausgeliefert, nginx hat neu geladen"

echo "=== Schritt 4: unvollständiges Zertifikat schadet nicht"
vorher="$(fingerabdruck)"
compose exec -T certs sh -c 'echo unvollständig > /certs/key.pem'
sleep 4   # mehrere Prüfungen des Frontends (Intervall im Test: eine Sekunde)
[ "$(fingerabdruck)" = "$vorher" ] || die "nginx hat ein Zertifikat mit unpassendem Schlüssel geladen"
[ "$(https_status)" = 200 ] || die "Mit unvollständigem Zertifikat liefert der Aufruf HTTP $(https_status)"
# erst in eine Datei: "grep -q" beendet die Pipe beim ersten Treffer, "compose logs" stirbt dann an SIGPIPE und pipefail meldet Fehler
compose logs --no-color frontend > "$tmp/frontend.log" 2>/dev/null || true
grep -q 'unvollständig' "$tmp/frontend.log" || die "Das Frontend hat das unvollständige Zertifikat nicht gemeldet"
pass "nginx behält das alte Zertifikat, solange Zertifikat und Schlüssel nicht zusammenpassen"
erneuern_wie_zeitplan
wartet_bis "das Frontend nach der Erneuerung wieder ein gültiges Zertifikat liefert" "$WAIT_TIMEOUT" andere_als "$vorher"
kette_gueltig || die "Die gelieferte Kette ist nach dem Reparieren nicht gültig"
[ "$(compose exec -T frontend stat -c %a /certs/key.pem)" = 600 ] || die "Der private Schlüssel ist nach der Erneuerung nicht nur für root lesbar"
pass "Nach der nächsten Erneuerung ist das Zertifikat wieder vollständig"

echo "=== Schritt 5: Neustart mit erhaltenen Volumes (wie Update oder Neustart des NAS)"
vorher="$(fingerabdruck)"
anfragen="$(wc -l < "$tmp/duckdns-requests.jsonl")"
compose stop frontend certs >/dev/null 2>&1
compose up -d --no-deps frontend certs
wartet_bis "das Frontend nach dem Neustart antwortet" "$WAIT_TIMEOUT" ist_acme_zertifikat
[ "$(fingerabdruck)" = "$vorher" ] || die "Nach dem Neustart ist ein anderes Zertifikat eingerichtet"
[ "$(wc -l < "$tmp/duckdns-requests.jsonl")" = "$anfragen" ] || die "Nach dem Neustart wurde erneut ausgestellt"
[ "$(docker inspect -f '{{.State.Status}}' "$(compose ps -q certs)")" = running ] || die 'certs läuft nach dem Neustart nicht'
pass 'Dasselbe Zertifikat, keine erneute Ausstellung; certs wartet auf den nächsten Erneuerungstermin'

echo
echo "Smoke-Test bestanden"
