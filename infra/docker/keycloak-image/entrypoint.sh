#!/usr/bin/env bash
# Einstiegspunkt des Keycloak-Images: rendert die Realm-Datei und startet Keycloak dann wie gewohnt
# (Argumente: start --import-realm). Der Realm wird nur importiert, wenn er noch nicht existiert.
#
# „Mit Google anmelden" ist optional: Nur wenn GOOGLE_CLIENT_ID und GOOGLE_CLIENT_SECRET gesetzt
# sind, bekommt der Realm den Google-Identitätsanbieter. Die Zugangsdaten stehen damit nur in der
# Umgebung des Containers, nie im Image. ${APP_URL} ersetzt Keycloak beim Import selbst.
set -euo pipefail

template=/opt/keycloak/vacation/realm.json
import_dir=/opt/keycloak/data/import

fail() {
    echo "keycloak-entrypoint: $*" >&2
    exit 1
}

realm=$(cat "$template")
empty='"identityProviders": []'
[[ "$realm" == *"$empty"* ]] || fail "Platzhalter für Identitätsanbieter fehlt in der Realm-Datei"

if [ -n "${GOOGLE_CLIENT_ID:-}" ] || [ -n "${GOOGLE_CLIENT_SECRET:-}" ]; then
    [ -n "${GOOGLE_CLIENT_ID:-}" ] && [ -n "${GOOGLE_CLIENT_SECRET:-}" ] \
        || fail "Für die Google-Anmeldung sind GOOGLE_CLIENT_ID und GOOGLE_CLIENT_SECRET zusammen nötig"
    backslash=$(printf '\x5c')
    for value in "$GOOGLE_CLIENT_ID" "$GOOGLE_CLIENT_SECRET"; do
        # Die Werte landen in JSON: Anführungszeichen und Backslashes würden es zerbrechen.
        if [[ "$value" == *'"'* || "$value" == *"$backslash"* ]]; then
            fail "GOOGLE_CLIENT_ID und GOOGLE_CLIENT_SECRET dürfen keine Anführungszeichen oder Backslashes enthalten"
        fi
    done
    provider=$(cat <<EOF
{ "alias": "google", "displayName": "Google", "providerId": "google", "enabled": true, "updateProfileFirstLoginMode": "on", "config": { "clientId": "$GOOGLE_CLIENT_ID", "clientSecret": "$GOOGLE_CLIENT_SECRET", "defaultScope": "openid profile email", "trustEmail": "true", "syncMode": "IMPORT", "hideOnLoginPage": "false" } }
EOF
    )
    realm=${realm//"$empty"/"\"identityProviders\": [ $provider ]"}
    echo "keycloak-entrypoint: Google-Identitätsanbieter eingerichtet"
fi

# Zweite Adresse der App (optional, #152), z. B. die IP im Heimnetz neben der duckdns-Adresse: kommt als eigener
# Eintrag zu den erlaubten Weiterleitungen. Keycloak trennt mehrere Abmelde-Adressen mit „##“, nicht mit Komma.
# Die Platzhalter ${APP_URL} sollen wörtlich bleiben – Keycloak ersetzt sie beim Import selbst.
# shellcheck disable=SC2016
if [ -n "${APP_URL_ALT:-}" ]; then
    [[ "$APP_URL_ALT" =~ ^https?://[A-Za-z0-9.-]+(:[0-9]{1,5})?$ ]] \
        || fail "APP_URL_ALT muss eine Adresse wie https://192.168.1.20:8443 sein (ohne Pfad und ohne / am Ende)"
    [[ "$APP_URL_ALT" != "${APP_URL:-}" ]] || fail "APP_URL_ALT ist dieselbe Adresse wie APP_URL"
    for part in '"${APP_URL}/*"' '"${APP_URL}"' '"post.logout.redirect.uris": "${APP_URL}/*"'; do
        [[ "$realm" == *"$part"* ]] || fail "Platzhalter $part fehlt in der Realm-Datei"
    done
    realm=${realm//'"post.logout.redirect.uris": "${APP_URL}/*"'/"\"post.logout.redirect.uris\": \"\${APP_URL}/*##$APP_URL_ALT/*\""}
    realm=${realm//'"${APP_URL}/*"'/"\"\${APP_URL}/*\", \"$APP_URL_ALT/*\""}
    realm=${realm//'"${APP_URL}"'/"\"\${APP_URL}\", \"$APP_URL_ALT\""}
    echo "keycloak-entrypoint: zweite Adresse $APP_URL_ALT erlaubt"
fi

mkdir -p "$import_dir"
printf '%s\n' "$realm" > "$import_dir/vacation-planner-realm.json"

exec /opt/keycloak/bin/kc.sh "$@"
