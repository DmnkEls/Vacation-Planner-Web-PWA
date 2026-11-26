# Keycloak mit eingebautem Realm „vacation-planner" und dem Anmelde-Design der App (theme/vacation).
# ${APP_URL} im Realm ersetzt Keycloak beim Import aus der Umgebungsvariablen. entrypoint.sh
# ergänzt den Google-Identitätsanbieter, wenn GOOGLE_CLIENT_ID und GOOGLE_CLIENT_SECRET gesetzt sind.
FROM quay.io/keycloak/keycloak:26.0
COPY --chown=1000:0 realm.json /opt/keycloak/vacation/realm.json
COPY --chown=1000:0 --chmod=755 entrypoint.sh /opt/keycloak/vacation/entrypoint.sh
COPY --chown=1000:0 theme/vacation /opt/keycloak/themes/vacation
ENTRYPOINT ["/opt/keycloak/vacation/entrypoint.sh"]
CMD ["start", "--import-realm"]
