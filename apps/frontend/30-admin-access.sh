#!/bin/sh
# Zugriff auf die Keycloak-Verwaltung (/auth/admin/, Realm „master“) über das Gateway (#77).
#   KEYCLOAK_ADMIN_CONSOLE=lan (Standard)  nur aus privaten Netzen (Heimnetz, Docker)
#   KEYCLOAK_ADMIN_CONSOLE=off             gesperrt (empfohlen, sobald die App aus dem Internet erreichbar ist
#                                          oder ein Reverse-Proxy des NAS davor steht – dann kommt jede Anfrage
#                                          scheinbar aus dem Heimnetz)
#   KEYCLOAK_ADMIN_CONSOLE=on              ohne Einschränkung (nicht empfohlen)
set -e
mode="${KEYCLOAK_ADMIN_CONSOLE:-lan}"
out=/etc/nginx/vp-admin-access.inc
case "$mode" in
  on)
    echo "# Keycloak-Verwaltung: ohne Einschränkung" > "$out" ;;
  off)
    echo "deny all;" > "$out" ;;
  lan)
    cat > "$out" <<'INC'
allow 127.0.0.0/8;
allow 10.0.0.0/8;
allow 172.16.0.0/12;
allow 192.168.0.0/16;
allow ::1;
allow fc00::/7;
allow fe80::/10;
deny all;
INC
    ;;
  *)
    echo "KEYCLOAK_ADMIN_CONSOLE='$mode' unbekannt (erlaubt: lan, off, on) – Verwaltung gesperrt." >&2
    mode=off
    echo "deny all;" > "$out" ;;
esac
echo "Keycloak-Verwaltung über das Gateway: $mode"
