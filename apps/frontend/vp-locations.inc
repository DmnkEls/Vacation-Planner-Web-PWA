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

# nur Health nach außen; /actuator/prometheus bleibt intern
location /actuator/health {
    proxy_pass $backend;
    proxy_set_header Host $http_host;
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

# Frontend: statische Datei aus diesem Image, sonst SPA-Fallback für den Vue-Router (History-Mode).
# Läuft ein weiterer Proxy vor dem Image, der / direkt auf dieses Container zieht, greift dasselbe.
location / {
    root /usr/share/nginx/html;
    try_files $uri $uri/ /index.html;
}

# Service Worker nie lange cachen
location = /sw.js {
    root /usr/share/nginx/html;
    add_header Cache-Control "no-cache";
}
