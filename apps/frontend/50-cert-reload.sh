#!/bin/sh
# Lädt nginx neu, sobald sich das Zertifikat unter /certs ändert, zum Beispiel wenn der Container
# „certs" nach einer Erneuerung neue Dateien ablegt. nginx liest Zertifikate nur beim Start und bei
# einem Reload. Läuft als Hintergrundprozess neben nginx; CERT_RELOAD_INTERVAL ist der Abstand in
# Sekunden zwischen zwei Prüfungen (Standard 60).
interval="${CERT_RELOAD_INTERVAL:-60}"
fingerprint() { cat /certs/cert.pem /certs/key.pem 2>/dev/null | md5sum | cut -d' ' -f1; }

(
    last="$(fingerprint)"
    while sleep "$interval"; do
        current="$(fingerprint)"
        [ "$current" != "$last" ] || continue
        # Erst prüfen, dann laden: Während certs schreibt, passen Zertifikat und Schlüssel kurz nicht zusammen.
        if ! check="$(nginx -t 2>&1)"; then
            echo "Zertifikat unter /certs unvollständig, versuche es in ${interval} s erneut: ${check}" >&2
            continue
        fi
        if nginx -s reload 2>/dev/null; then
            last="$current"
            echo "Zertifikat unter /certs hat sich geändert, nginx neu geladen"
        else
            echo "nginx ließ sich nicht neu laden, versuche es in ${interval} s erneut" >&2
        fi
    done
) &
