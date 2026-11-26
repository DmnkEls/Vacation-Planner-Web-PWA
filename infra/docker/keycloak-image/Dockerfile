# Keycloak mit eingebautem Realm „vacation-planner". ${APP_URL} im Realm wird beim ersten Start
# aus der Umgebungsvariable APP_URL ersetzt (Keycloak-Import unterstützt Platzhalter).
FROM quay.io/keycloak/keycloak:26.0
COPY realm.json /opt/keycloak/data/import/realm.json
