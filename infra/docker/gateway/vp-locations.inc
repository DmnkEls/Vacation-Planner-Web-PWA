set $frontend http://frontend:80;
set $backend  http://backend:8082;
set $keycloak http://keycloak:8080;

client_max_body_size 2m;

location /api/ {
    proxy_pass $backend;
    proxy_set_header Host $http_host;
    proxy_set_header X-Real-IP $remote_addr;
    proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
    proxy_set_header X-Forwarded-Proto $fwd_proto;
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

location / {
    proxy_pass $frontend;
    proxy_set_header Host $http_host;
}
