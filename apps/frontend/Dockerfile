# ---------- build ----------
FROM --platform=$BUILDPLATFORM node:22-alpine AS build
WORKDIR /app
COPY package*.json ./
RUN npm ci
COPY . .
# Build-time config (Vite inlined import.meta.env). Für LAN single-origin:
# API relativ (/api -> Reverse-Proxy), Keycloak unter /auth.
ARG VITE_API_BASE_URL=
ARG VITE_KEYCLOAK_URL=/auth
ARG VITE_KEYCLOAK_REALM=vacation-planner
ARG VITE_KEYCLOAK_CLIENT_ID=vacation-frontend
ENV VITE_API_BASE_URL=$VITE_API_BASE_URL \
    VITE_KEYCLOAK_URL=$VITE_KEYCLOAK_URL \
    VITE_KEYCLOAK_REALM=$VITE_KEYCLOAK_REALM \
    VITE_KEYCLOAK_CLIENT_ID=$VITE_KEYCLOAK_CLIENT_ID
RUN npm run build

# ---------- runtime: Frontend und Gateway in einem Image ----------
# Liefert die PWA aus und reicht /api und /auth weiter (ein Origin). HTTPS mit einem selbst
# signierten Zertifikat, sofern kein eigenes unter /certs liegt (Volume gateway-certs). Ändert sich
# das Zertifikat dort (z. B. Erneuerung durch den Container „certs“), lädt nginx neu.
FROM nginx:alpine
# Sicherheitsupdates der Alpine-Pakete mitnehmen (Trivy meldet sonst z. B. OpenSSL, libxml2, BusyBox)
# Tagesdatum aus der CI: baut die Paket-Schicht einmal am Tag neu, statt sie aus dem Build-Cache zu nehmen.
# Sonst kämen Sicherheits-Patches nie an, solange das Basis-Image gleich bleibt.
ARG PATCH_DAY=
RUN echo "Paketstand ${PATCH_DAY:-ohne Datum}" && apk upgrade --no-cache && apk add --no-cache openssl
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY vp-locations.inc /etc/nginx/vp-locations.inc
COPY vp-headers.inc /etc/nginx/vp-headers.inc
COPY --from=build /app/dist /usr/share/nginx/html
COPY --chmod=755 30-admin-access.sh /docker-entrypoint.d/30-admin-access.sh
COPY --chmod=755 40-selfsigned.sh /docker-entrypoint.d/40-selfsigned.sh
COPY --chmod=755 50-cert-reload.sh /docker-entrypoint.d/50-cert-reload.sh
EXPOSE 80 443
