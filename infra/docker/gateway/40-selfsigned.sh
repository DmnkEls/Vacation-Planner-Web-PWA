#!/bin/sh
# Erzeugt beim ersten Start ein selbst signiertes Zertifikat, falls /certs/cert.pem fehlt.
# Eigenes Zertifikat (z. B. von der NAS) einfach als /certs/cert.pem und /certs/key.pem einhängen.
set -e
mkdir -p /certs
if [ ! -f /certs/cert.pem ]; then
  host="${APP_HOST:-localhost}"
  san="DNS:${host},DNS:localhost,IP:127.0.0.1"
  case "$host" in *[!0-9.]*) ;; *) san="IP:${host},DNS:localhost,IP:127.0.0.1" ;; esac
  echo "Erzeuge selbst signiertes Zertifikat für ${host}"
  openssl req -x509 -newkey rsa:2048 -nodes -days 825 -keyout /certs/key.pem -out /certs/cert.pem \
    -subj "/CN=${host}" -addext "subjectAltName=${san}" 2>/dev/null
fi
