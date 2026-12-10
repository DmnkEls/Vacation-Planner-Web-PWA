set $backend  http://backend:8082;
set $keycloak http://keycloak:8080;

client_max_body_size 2m;

location /api/ {
    proxy_pass $backend;
    proxy_set_header Host $http_host;
    proxy_set_header X-Real-IP $remote_addr;
    proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
    proxy_set_header X-Forwarded-Proto $fwd_proto;
    # Externe Adresse (host:port) auch ans Backend: Es vergleicht sie mit der Herkunft (Origin) von
    # Schreib-Anfragen aus dem Browser. Fehlt sie, rechnet es mit dem Standardport und lehnt ab (403).
    proxy_set_header X-Forwarded-Host $fwd_host;
}

# Buchung importieren (#114): Bestätigungen als PDF oder Foto bis 10 MB
location = /api/v1/booking-imports {
    client_max_body_size 11m;
    proxy_pass $backend;
    proxy_set_header Host $http_host;
    proxy_set_header X-Real-IP $remote_addr;
    proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
    proxy_set_header X-Forwarded-Proto $fwd_proto;
    proxy_set_header X-Forwarded-Host $fwd_host;
}

# nur Health nach außen; /actuator/prometheus bleibt intern
location /actuator/health {
    proxy_pass $backend;
    proxy_set_header Host $http_host;
}

# Keycloak-Verwaltung und Admin-Anmeldung (Realm „master“) nur nach KEYCLOAK_ADMIN_CONSOLE (#77,
# erzeugt von 30-admin-access.sh). Ohne diese Sperre wäre die Verwaltung aus dem Internet erreichbar.
location ^~ /auth/admin/ {
    include /etc/nginx/vp-admin-access.inc;
    proxy_pass $keycloak;
    proxy_set_header Host $http_host;
    proxy_set_header X-Real-IP $remote_addr;
    proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
    proxy_set_header X-Forwarded-Proto $fwd_proto;
    proxy_set_header X-Forwarded-Host $fwd_host;
    proxy_buffer_size 16k;
    proxy_buffers 8 16k;
}
location ^~ /auth/realms/master/ {
    include /etc/nginx/vp-admin-access.inc;
    proxy_pass $keycloak;
    proxy_set_header Host $http_host;
    proxy_set_header X-Real-IP $remote_addr;
    proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
    proxy_set_header X-Forwarded-Proto $fwd_proto;
    proxy_set_header X-Forwarded-Host $fwd_host;
    proxy_buffer_size 16k;
    proxy_buffers 8 16k;
}

location /auth/ {
    proxy_pass $keycloak;
    proxy_set_header Host $http_host;
    proxy_set_header X-Real-IP $remote_addr;
    proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
    proxy_set_header X-Forwarded-Proto $fwd_proto;
    proxy_set_header X-Forwarded-Host $fwd_host;
    proxy_buffer_size 16k;
    proxy_buffers 8 16k;
}

# Einladungslinks: Vorschau-Bots bekommen Reisetitel und Zeitraum vom Backend (nur wer den Link hat, ist eingeladen).
location ~ "^/join/([A-Za-z0-9_-]{10,200})$" {
    # Nur für den Weg zum Backend: daraus baut es die volle Adresse des Vorschaubilds
    proxy_set_header Host $http_host;
    proxy_set_header X-Forwarded-Proto $fwd_proto;
    proxy_set_header X-Forwarded-Host $fwd_host;
    if ($vp_preview_bot) {
        rewrite ^/join/([^/]+)$ /api/v1/previews/invitations/$1 break;
        proxy_pass $backend;
    }
    root /usr/share/nginx/html;
    try_files /index.html =404;
    add_header Cache-Control "no-cache" always;
    include /etc/nginx/vp-headers.inc;
}

# Geteilte Reise-Links (#153): Vorschau-Bots bekommen die Link-Vorschau vom Backend, alle anderen die App.
location ~ "^/trips/([0-9a-fA-F-]{36})$" {
    # Nur für den Weg zum Backend: daraus baut es die volle Adresse des Vorschaubilds
    proxy_set_header Host $http_host;
    proxy_set_header X-Forwarded-Proto $fwd_proto;
    proxy_set_header X-Forwarded-Host $fwd_host;
    if ($vp_preview_bot) {
        rewrite ^/trips/([^/]+)$ /api/v1/previews/trips/$1 break;
        proxy_pass $backend;
    }
    root /usr/share/nginx/html;
    try_files /index.html =404;
    add_header Cache-Control "no-cache" always;
    include /etc/nginx/vp-headers.inc;
}

# Frontend: statische Datei aus diesem Image, sonst SPA-Fallback für den Vue-Router (History-Mode).
# Läuft ein weiterer Proxy vor dem Image, der / direkt auf dieses Container zieht, greift dasselbe.
location / {
    root /usr/share/nginx/html;
    try_files $uri $uri/ /index.html;
    # index.html (und der SPA-Fallback) immer neu prüfen, damit ein Update sofort ankommt
    add_header Cache-Control "no-cache" always;
    include /etc/nginx/vp-headers.inc;
}

# Gebaute Dateien tragen einen Hash im Namen und ändern sich nie (#77)
location /assets/ {
    root /usr/share/nginx/html;
    try_files $uri =404;
    add_header Cache-Control "public, max-age=31536000, immutable" always;
    include /etc/nginx/vp-headers.inc;
}

# Versionskennung: nie cachen, die App vergleicht sie mit dem laufenden Code
location = /version.json {
    root /usr/share/nginx/html;
    add_header Cache-Control "no-store" always;
    include /etc/nginx/vp-headers.inc;
}

# Service Worker nie lange cachen
location = /sw.js {
    root /usr/share/nginx/html;
    add_header Cache-Control "no-cache" always;
    include /etc/nginx/vp-headers.inc;
}
