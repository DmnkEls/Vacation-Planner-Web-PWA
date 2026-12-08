# Link-Vorschau für Einladungslinks

Der Link, den man zum Einladen teilt (`/join/<token>`), hatte in WhatsApp & Co. keine eigene Vorschau; nur Reise-Seiten
(`/trips/<id>`) hatten sie (#153).

- Neuer öffentlicher Endpunkt `GET /api/v1/previews/invitations/{token}` (liefert eine kleine HTML-Seite mit Open-Graph-Angaben):
  Titel „Einladung: <Reise>“, Beschreibung „Du bist zu einer Reise eingeladen · 10. Feb. 2027 – 24. Feb. 2027. Plane mit
  im Vacation Planner.“, Vorschaubild mit voller Adresse. Ungültige, abgelaufene und zurückgezogene Links ergeben die
  allgemeine Seite „Vacation Planner“ (verrät nichts). Keine Rolle, keine Namen.
- Nginx (Frontend-Image und Gateway): Vorschau-Bots (WhatsApp, Telegram, Slack, Signal, Discord, Facebook, Twitter,
  LinkedIn) auf `/join/<token>` gehen ans Backend, alle anderen bekommen die App. Unveränderte Bot-Liste.
- Gemeinsame Seite in `common` (`LinkPreviewPage`), die auch die Vorschau der Reise-Seiten nutzt.
- Voraussetzung wie bisher: Die App muss für den Abruf erreichbar sein. WhatsApp erzeugt die Vorschau auf dem Gerät des
  Absenders (nach unserem Wissen), also muss das Handy dann in WireGuard sein; sonst bleibt die Vorschau leer.
