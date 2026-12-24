# Keycloak mit eingebautem Realm „vacation-planner" und dem Anmelde-Design der App (theme/vacation).
# ${APP_URL} im Realm ersetzt Keycloak beim Import aus der Umgebungsvariablen. entrypoint.sh
# ergänzt den Google-Identitätsanbieter, wenn GOOGLE_CLIENT_ID und GOOGLE_CLIENT_SECRET gesetzt sind.
FROM quay.io/keycloak/keycloak:26.8
COPY --chown=1000:0 realm.json /opt/keycloak/vacation/realm.json
COPY --chown=1000:0 --chmod=755 entrypoint.sh /opt/keycloak/vacation/entrypoint.sh
COPY --chown=1000:0 theme/vacation /opt/keycloak/themes/vacation
# Browser behalten die Gestaltung 30 Tage unter derselben Adresse. Eine Kennung aus dem Inhalt sorgt dafür, dass eine
# geänderte vacation.css sofort geladen wird.
RUN cd /opt/keycloak/themes/vacation/login \
 && v=$(sha256sum resources/css/vacation.css | cut -c1-10) \
 && sed -i "s|css/vacation\.css$|css/vacation.css?v=$v|" theme.properties \
 && grep -q "vacation\.css?v=$v$" theme.properties
ENTRYPOINT ["/opt/keycloak/vacation/entrypoint.sh"]
CMD ["start", "--import-realm"]
