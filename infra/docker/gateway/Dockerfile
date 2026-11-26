# Gateway: ein Origin für Frontend, /api und /auth. Lauscht auf 80 (HTTP) und 443 (HTTPS, selbst
# signiert, wenn kein eigenes Zertifikat unter /certs liegt).
FROM nginx:1.27-alpine
RUN apk add --no-cache openssl
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY vp-locations.inc /etc/nginx/vp-locations.inc
COPY 40-selfsigned.sh /docker-entrypoint.d/40-selfsigned.sh
RUN chmod +x /docker-entrypoint.d/40-selfsigned.sh
EXPOSE 80 443
