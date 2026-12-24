#!/usr/bin/env python3
"""Prüft einen laufenden NAS-Stack von außen, so wie Browser und App ihn nutzen.

Läuft identisch lokal und in CI; smoke-test.sh setzt die Variablen:
    APP_URL                  öffentliche HTTPS-Adresse, z. B. https://localhost:8443
    HTTP_URL                 HTTP-Adresse desselben Stacks, z. B. http://localhost:8095
    KEYCLOAK_ADMIN
    KEYCLOAK_ADMIN_PASSWORD
    SMOKE_CREDENTIALS        (optional) Datei für das angelegte Testkonto. Ist sie nicht leer,
                             wird nur noch das Konto verwendet (Lauf nach einem Neustart).
    SMOKE_VIA_PROXY          (optional) "1": alle Anfragen an die öffentliche Adresse laufen über
                             den HTTP-Port, mit den Headern eines Reverse-Proxys des NAS.

Das Zertifikat ist selbst signiert, deshalb prüft dieses Skript TLS nicht (smoke-test.sh prüft den
Subject Alt Name). Exit 0 nur, wenn alle Checks bestehen.
"""
import base64
import hashlib
import html as html_module
import json
import os
import re
import secrets
import ssl
import sys
import urllib.error
import urllib.parse
import urllib.request
from html.parser import HTMLParser

REALM = "vacation-planner"
CLIENT_ID = "vacation-frontend"
APP_URL = os.environ["APP_URL"].rstrip("/")
HTTP_URL = os.environ["HTTP_URL"].rstrip("/")
PUBLIC_HOST = urllib.parse.urlsplit(APP_URL).netloc
ADMIN_USER = os.environ["KEYCLOAK_ADMIN"]
ADMIN_PASSWORD = os.environ["KEYCLOAK_ADMIN_PASSWORD"]
PROXIED = os.environ.get("SMOKE_VIA_PROXY", "") == "1"
# Letzter Lauf mit Platzhalter-Zugangsdaten für Google: der Realm muss den Anbieter dann enthalten.
EXPECT_GOOGLE = os.environ.get("SMOKE_EXPECT_GOOGLE", "") == "1"

ISSUER = f"{APP_URL}/auth/realms/{REALM}"
WELL_KNOWN = f"/auth/realms/{REALM}/.well-known/openid-configuration"
OIDC = f"/auth/realms/{REALM}/protocol/openid-connect"
ADMIN = f"/auth/admin/realms/{REALM}"
FORM = {"Content-Type": "application/x-www-form-urlencoded"}
JSON = {"Content-Type": "application/json"}

CREDENTIALS = os.environ.get("SMOKE_CREDENTIALS", "")
ACCOUNT = None
# Die Datei existiert von Anfang an, bleibt aber leer, wenn noch kein Konto angelegt wurde.
if CREDENTIALS and os.path.getsize(CREDENTIALS) > 0:
    with open(CREDENTIALS, encoding="utf-8") as handle:
        ACCOUNT = json.load(handle)
FRESH = ACCOUNT is None  # erster Lauf gegen leere Volumes

_tls = ssl.create_default_context()
_tls.check_hostname = False
_tls.verify_mode = ssl.CERT_NONE

results = []


class CheckFailed(Exception):
    """Ein Check ist fehlgeschlagen; die folgenden Schritte des Blocks werden übersprungen."""

    def __init__(self, message, reported=False):
        super().__init__(message)
        self.reported = reported


def report(ok, name, detail=""):
    results.append(ok)
    print(f"{'PASS' if ok else 'FAIL'} {name}" + (f"  [{detail}]" if detail else ""))
    return ok


def expect(ok, name, detail=""):
    if not report(ok, name, detail):
        raise CheckFailed(name, reported=True)


def section(title, checks):
    print(f"--- {title}")
    try:
        checks()
    except CheckFailed as exc:
        if not exc.reported:
            report(False, str(exc))
    except Exception as exc:  # Unerwartetes wird als fehlgeschlagener Check gewertet
        report(False, title, f"{type(exc).__name__}: {exc}")


class NoRedirect(urllib.request.HTTPRedirectHandler):
    """Folgt Redirects nicht selbst: Der Location-Header ist hier das Ergebnis."""

    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


def new_opener():
    return urllib.request.build_opener(urllib.request.HTTPSHandler(context=_tls), NoRedirect())


def raw_request(opener, url, data=None, headers=None):
    """Gibt (Status, Header, Body) zurück. Ein Redirect liefert Status 3xx samt Location-Header."""
    req = urllib.request.Request(url, data=data, headers=headers or {})
    try:
        with opener.open(req, timeout=20) as resp:
            return resp.status, resp.headers, resp.read()
    except urllib.error.HTTPError as err:
        return err.code, err.headers, err.read()


def request(opener, url, data=None, headers=None):
    headers = dict(headers or {})
    # Browser nennen bei Anfragen mit Inhalt immer die Herkunft (Origin). Hinter dem Gateway muss das
    # Backend sie als dieselbe erkennen, sonst antwortet es 403 „Invalid CORS request“.
    if data is not None and urllib.parse.urlsplit(url).path.startswith("/api/"):
        headers.setdefault("Origin", APP_URL)
    return raw_request(opener, via_proxy(url, headers), data, headers)


def via_proxy(url, headers):
    """Simuliert den Reverse-Proxy des NAS: Anfragen an die öffentliche Adresse gehen an den
    HTTP-Port des Gateways, mit den Headern, die ein solcher Proxy setzt."""
    parts = urllib.parse.urlsplit(url)
    if PROXIED and parts.scheme == "https" and parts.netloc == PUBLIC_HOST:
        headers["X-Forwarded-Proto"] = "https"
        headers["X-Forwarded-Host"] = PUBLIC_HOST
        return f"{HTTP_URL}{parts.path}" + (f"?{parts.query}" if parts.query else "")
    return url


class Session:
    """Browser-Sitzung mit Cookies. Bewusst ohne CookieJar: Einem simulierten Proxy reicht der
    HTTP-Port, Secure-Cookies müssen trotzdem mitgehen, so wie der Browser sie über HTTPS schickt."""

    def __init__(self):
        self.opener = new_opener()
        self.cookies = {}

    def request(self, url, data=None, headers=None):
        headers = dict(headers or {})
        if self.cookies:
            headers["Cookie"] = "; ".join(f"{name}={value}" for name, value in self.cookies.items())
        status, response_headers, body = request(self.opener, url, data, headers)
        for cookie in response_headers.get_all("Set-Cookie") or []:
            name, _, value = cookie.split(";", 1)[0].partition("=")
            self.cookies[name.strip()] = value.strip()
        return status, response_headers, body


plain = new_opener()


def outcome(status, body, expected=200):
    """Detail für die Ausgabe: den Body nur zeigen, wenn etwas schiefging (keine Token im Log)."""
    return f"Status {status}" if status == expected else f"Status {status} {body[:160]!r}"


def get_json(url, headers=None):
    status, _, body = request(plain, url, headers=headers)
    expect(status == 200, f"GET {urllib.parse.urlsplit(url).path}", outcome(status, body))
    return json.loads(body)


class Form(HTMLParser):
    """Liest das <form>, dessen Action-URL action_part enthält, samt seiner hidden Inputs."""

    def __init__(self, action_part):
        super().__init__()
        self.action_part = action_part
        self.action = None
        self.hidden = {}
        self.inside = False

    def handle_starttag(self, tag, attrs):
        attrs = dict(attrs)
        if tag == "form":
            # Nur das erste passende Formular: Dahinter steht auf der Anmeldeseite das für den Fingerabdruck.
            self.inside = self.action is None and self.action_part in (attrs.get("action") or "")
            if self.inside:
                self.action = attrs["action"]
        elif tag == "input" and self.inside and attrs.get("type") == "hidden" and attrs.get("name"):
            self.hidden[attrs["name"]] = attrs.get("value", "")

    def handle_endtag(self, tag):
        if tag == "form":
            self.inside = False


def page_title(body):
    found = re.search(rb"<title>(.*?)</title>", body, re.S)
    return found.group(1).decode(errors="replace").strip() if found else ""


def page_errors(body):
    """Meldungen, mit denen Keycloak ein Formular abgelehnt hat (für die Diagnose)."""
    found = re.findall(
        r'class="[^"]*(?:kc-feedback-text|kc-alert-text|alert__title)[^"]*"[^>]*>(.*?)</', body, re.S
    )
    return "; ".join(re.sub(r"\s+", " ", re.sub(r"<[^>]+>", "", part)).strip() for part in found)


def parse_form(session, url, action_part, page):
    """Ruft eine Keycloak-Seite ab und liefert deren Formular; page nennt die Seite für die Ausgabe."""
    status, _, body = session.request(url)
    expect(status == 200, f"{page} wird ausgeliefert", outcome(status, body))
    form = Form(action_part)
    form.feed(body.decode(errors="replace"))
    expect(bool(form.action), f"Formular auf der {page}", page_title(body))
    return form


def submit_form(session, action, fields):
    status, headers, body = session.request(action, data=urllib.parse.urlencode(fields).encode(), headers=FORM)
    location = headers.get("Location")
    if not location:
        html = body.decode(errors="replace")
        raise CheckFailed(f"Formular wurde abgelehnt: {page_errors(html) or page_title(body) or f'Status {status}'}")
    return location


def auth_request(endpoint):
    """Beginnt den Autorisierungs-Flow wie die App (PKCE, S256)."""
    verifier = base64.urlsafe_b64encode(secrets.token_bytes(48)).rstrip(b"=").decode()
    challenge = base64.urlsafe_b64encode(hashlib.sha256(verifier.encode()).digest()).rstrip(b"=").decode()
    state, nonce = secrets.token_urlsafe(24), secrets.token_urlsafe(24)
    query = urllib.parse.urlencode({
        "client_id": CLIENT_ID,
        "redirect_uri": f"{APP_URL}/",
        "response_type": "code",
        "scope": "openid",
        "code_challenge": challenge,
        "code_challenge_method": "S256",
        "state": state,
        "nonce": nonce,
    })
    return Session(), verifier, state, nonce, f"{APP_URL}{endpoint}?{query}"


def code_from_redirect(location, state):
    expect(location.startswith(f"{APP_URL}/"), "Keycloak leitet zur App zurück", location.split("?")[0])
    params = {k: v[0] for k, v in urllib.parse.parse_qs(urllib.parse.urlsplit(location).query).items()}
    expect(not params.get("error"), "Kein Fehler im Redirect", str(params.get("error_description", ""))[:200])
    expect(params.get("state") == state, "State im Redirect stimmt")
    expect(bool(params.get("code")), "Autorisierungs-Code vorhanden")
    return params["code"]


def exchange(code, verifier):
    """Tauscht den Autorisierungs-Code gegen Token, wie keycloak-js es tut."""
    data = urllib.parse.urlencode({
        "grant_type": "authorization_code", "code": code, "redirect_uri": f"{APP_URL}/",
        "client_id": CLIENT_ID, "code_verifier": verifier,
    }).encode()
    status, _, body = request(plain, f"{APP_URL}{OIDC}/token", data=data, headers=FORM)
    expect(status == 200, "Code gegen Token tauschen", outcome(status, body))
    return json.loads(body)


def claims(token):
    payload = token.split(".")[1]
    return json.loads(base64.urlsafe_b64decode(payload + "=" * (-len(payload) % 4)))


def check_id_token(token, nonce, user):
    id_claims = claims(token["id_token"])
    expect(id_claims.get("iss") == ISSUER, "Issuer im ID-Token", str(id_claims.get("iss")))
    expect(id_claims.get("nonce") == nonce, "Nonce im ID-Token")
    expect(id_claims.get("preferred_username") == user, "ID-Token gehört zum angemeldeten Nutzer", user)
    return token["access_token"]


def trips(token):
    status, _, body = request(plain, f"{APP_URL}/api/v1/trips", headers={"Authorization": f"Bearer {token}"})
    expect(status == 200, "API mit Token aufrufen", outcome(status, body))
    return [trip.get("title") for trip in json.loads(body)]


def register(user, password):
    """Registriert ein Konto über „Registrieren" auf der Login-Seite und liefert den Access-Token."""
    session, verifier, state, nonce, url = auth_request(f"{OIDC}/registrations")
    form = parse_form(session, url, "/login-actions/registration", "Registrierungsseite")
    location = submit_form(session, form.action, dict(
        form.hidden,
        firstName="Smoke", lastName="Test", email=f"{user}@example.com", username=user,
        password=password, **{"password-confirm": password},
    ))
    return check_id_token(exchange(code_from_redirect(location, state), verifier), nonce, user)


def login(user, password):
    """Meldet sich über das Login-Formular an und liefert den Access-Token."""
    session, verifier, state, nonce, url = auth_request(f"{OIDC}/auth")
    form = parse_form(session, url, "/login-actions/authenticate", "Login-Seite")
    location = submit_form(session, form.action, dict(form.hidden, username=user, password=password))
    for _ in range(5):
        if location.startswith(f"{APP_URL}/"):
            break
        # Zwischenschritt (z. B. erneutes Formular): Meldung noch einmal abgeben.
        form = parse_form(session, location, "/login-actions/authenticate", "Login-Seite (Zwischenschritt)")
        location = submit_form(session, form.action, dict(form.hidden, username=user, password=password))
    else:
        raise CheckFailed("Anmeldung endet nach 5 Schritten nicht")
    return check_id_token(exchange(code_from_redirect(location, state), verifier), nonce, user)


def create_trip(token, title):
    trip = {"title": title, "destination": "Smoke-Test", "startDate": "2027-05-01", "endDate": "2027-05-10", "currency": "EUR"}
    headers = {**JSON, "Authorization": f"Bearer {token}"}
    status, _, body = request(plain, f"{APP_URL}/api/v1/trips", data=json.dumps(trip).encode(), headers=headers)
    expect(status == 201, "Trip anlegen", outcome(status, body, 201))


def gateway_checks():
    status, _, body = request(plain, f"{HTTP_URL}/actuator/health")
    expect(status == 200 and json.loads(body).get("status") == "UP", "Health über den Gateway", outcome(status, body))
    status, headers, _ = request(plain, f"{HTTP_URL}/actuator/prometheus")
    # Der Pfad fällt auf das SPA-Fallback (HTML). Geprüft wird nur, dass keine Metriken nach außen gehen.
    exposed = status == 200 and "text/plain" in (headers.get("Content-Type") or "")
    expect(not exposed, "Prometheus-Metriken sind nicht nach außen erreichbar", f"Status {status}")

    status, headers, body = request(plain, f"{HTTP_URL}/")
    expect(status == 200 and b"<title>Vacation Planner</title>" in body, "Frontend", outcome(status, body))
    csp = headers.get("Content-Security-Policy") or ""
    expect("default-src 'self'" in csp and "frame-ancestors 'self'" in csp, "Content-Security-Policy gesetzt", csp[:80])
    expect(headers.get("X-Content-Type-Options") == "nosniff", "X-Content-Type-Options: nosniff")
    expect("no-cache" in (headers.get("Cache-Control") or ""), "index.html wird nicht lange gecacht",
           str(headers.get("Cache-Control")))
    status, headers, _ = request(plain, f"{HTTP_URL}/trips/abc")
    expect(status == 200 and "text/html" in (headers.get("Content-Type") or ""), "SPA-Fallback für Routen", f"Status {status}")
    scripts = re.findall(r'src="(/assets/[^"]+\.js)"', body.decode(errors="replace"))
    expect(len(scripts) > 0, "Frontend-Bundle referenziert")
    bundle = b"".join(request(plain, HTTP_URL + src)[2] for src in scripts)
    if scripts:
        _, asset_headers, _ = request(plain, HTTP_URL + scripts[0])
        expect("immutable" in (asset_headers.get("Cache-Control") or ""), "Gebaute Dateien lange cachebar",
               str(asset_headers.get("Cache-Control")))
    expect(b"test123" not in bundle, "Kein Demo-User im Frontend-Bundle")

    status, _, body = request(plain, f"{HTTP_URL}/api/v1/trips")
    expect(status == 401, "API ohne Token", outcome(status, body, 401))

    # Schreiben wie im Browser (mit Herkunft), aber über eine Adresse, die nirgends als Herkunft
    # eingetragen ist – nicht APP_URL. Das Gateway muss sie dem Backend so durchreichen, dass es die
    # Anfrage als gleich-original erkennt. Sonst kommt 403 „Invalid CORS request“ statt 401.
    port = urllib.parse.urlsplit(APP_URL).port or 443
    other = f"127.0.0.1:{port}"
    headers = {**JSON, "Host": other, "Origin": f"https://{other}"}
    status, _, body = raw_request(plain, f"https://localhost:{port}/api/v1/trips", data=b"{}", headers=headers)
    expect(status == 401, "Schreib-Anfrage ohne Token über nicht eingetragene Adresse", outcome(status, body, 401))

    status, _, body = request(plain, f"{APP_URL}/")
    expect(status == 200, "HTTPS", outcome(status, body))


def keycloak_checks():
    def discovery(base, headers=None):
        return get_json(f"{base}{WELL_KNOWN}", headers)

    doc = discovery(APP_URL)
    expect(doc.get("issuer") == ISSUER, "Keycloak-Issuer", str(doc.get("issuer")))
    expect(str(doc.get("authorization_endpoint", "")).startswith(ISSUER), "Login-URL liegt am öffentlichen Origin")

    # Der HTTP-Port ist der Anschluss für einen Reverse-Proxy des NAS. Mit dessen Headern muss Keycloak
    # die öffentliche Adresse melden, sonst lehnt der Browser-Login dort ab.
    proxied = {"X-Forwarded-Proto": "https", "X-Forwarded-Host": PUBLIC_HOST}
    doc = discovery(HTTP_URL, proxied)
    expect(doc.get("issuer") == ISSUER, "Issuer hinter einem Reverse-Proxy (HTTP-Port) gleich",
           str(doc.get("issuer")))

    # Admin-API: der Admin-Zugang funktioniert und der Realm hat APP_URL übernommen.
    data = urllib.parse.urlencode({
        "grant_type": "password", "client_id": "admin-cli", "username": ADMIN_USER, "password": ADMIN_PASSWORD,
    }).encode()
    status, _, body = request(plain, f"{APP_URL}/auth/realms/master/protocol/openid-connect/token", data=data, headers=FORM)
    expect(status == 200, "Keycloak-Admin-Anmeldung", outcome(status, body))
    auth = {"Authorization": f"Bearer {json.loads(body)['access_token']}"}

    providers = [p.get("alias") for p in get_json(f"{APP_URL}{ADMIN}/identity-provider/instances", auth)]
    expect(providers == (["google"] if EXPECT_GOOGLE else []),
           "Identitätsanbieter wie erwartet", str(providers))

    clients = get_json(f"{APP_URL}{ADMIN}/clients?clientId={CLIENT_ID}", auth)
    client = clients[0] if clients else {}
    # Entscheidend sind die Redirect-URIs (sie begrenzen den Login auf APP_URL); ein rootUrl ist optional.
    expect(client.get("redirectUris") == [f"{APP_URL}/*"] and client.get("rootUrl") in (None, APP_URL),
           "Realm hat APP_URL übernommen", f"redirectUris={client.get('redirectUris')}")
    expect(client.get("publicClient") is True and client.get("directAccessGrantsEnabled") is False,
           "Client ist public und ohne Password-Grant")
    realm = get_json(f"{APP_URL}{ADMIN}", auth)
    expect(realm.get("registrationAllowed") is True, "Registrierung ist offen")
    users = [user.get("username") for user in get_json(f"{APP_URL}{ADMIN}/users?max=20", auth)]
    if FRESH:
        expect(users == [], "Realm startet ohne Nutzer", str(users))
    else:
        expect(users == [ACCOUNT["username"]], "Konto hat den Neustart überstanden (Volume kc-db)", str(users))


def login_page_checks():
    """Die Anmeldung ist Keycloaks Seite im Design der App (Theme vacation): ohne sie bliebe der Standard-Look."""
    challenge = base64.urlsafe_b64encode(hashlib.sha256(b"smoke").digest()).rstrip(b"=").decode()
    query = urllib.parse.urlencode({
        "client_id": CLIENT_ID, "redirect_uri": f"{APP_URL}/", "response_type": "code", "scope": "openid",
        "code_challenge": challenge, "code_challenge_method": "S256",
    })
    # Mit Sitzung: Die Vermittlungsadresse des Google-Buttons gehört zur Sitzung der Anmeldeseite.
    session = Session()
    status, _, body = session.request(f"{APP_URL}{OIDC}/auth?{query}")
    expect(status == 200, "Anmeldeseite wird ausgeliefert", outcome(status, body))
    page = body.decode(errors="replace")
    expect("css/vacation.css" in page and 'class="vp-brand-name"' in page and "<title>Vacation Planner</title>" in page,
           "Anmeldeseite im Design der App")
    expect('id="rememberMe"' in page and "Mit Fingerabdruck anmelden" in page,
           "Anmeldeseite mit „Angemeldet bleiben“ und Fingerabdruck")

    # Google-Button: Keycloak vermittelt (relative Adresse) und leitet an Google weiter.
    google = re.search(r'id="social-google"[^>]*href="([^"]+)"', page)
    expect(bool(google) == EXPECT_GOOGLE, "Google-Button",
           "vorhanden" if google else "nicht vorhanden")
    if EXPECT_GOOGLE and google:
        status, headers, _ = session.request(f"{APP_URL}{html_module.unescape(google.group(1))}")
        target = urllib.parse.urlsplit(headers.get("Location") or "")
        expect(status in (301, 302, 303, 307) and target.scheme == "https" and target.netloc == "accounts.google.com",
               "Google-Button leitet an Google weiter", f"Status {status} -> {target.netloc}{target.path}")
        params = urllib.parse.parse_qs(target.query)
        expect(params.get("redirect_uri") == [f"{APP_URL}/auth/realms/{REALM}/broker/google/endpoint"],
               "Redirect-URI, die bei Google eingetragen wird", str(params.get("redirect_uri")))


def account_checks():
    if FRESH:
        user, password = f"smoke-{secrets.token_hex(4)}", "Smoke-" + secrets.token_urlsafe(15)
        title = f"Smoke-Trip {secrets.token_hex(3)}"
        access = register(user, password)
        expect(trips(access) == [], "Frisches Konto startet ohne Trips")
        create_trip(access, title)
        expect(trips(access) == [title], "Angelegter Trip ist in der Liste")
        if CREDENTIALS:
            with open(CREDENTIALS, "w", encoding="utf-8") as handle:
                json.dump({"username": user, "password": password, "trip": title}, handle)
    else:
        user, password, title = ACCOUNT["username"], ACCOUNT["password"], ACCOUNT["trip"]

    # Anmelden über das Login-Formular, im zweiten Lauf mit dem Konto vom ersten.
    access = login(user, password)
    if not FRESH:
        expect(trips(access) == [title], "Trip hat den Neustart überstanden (Volume app-db)")


def main():
    section("Gateway und Frontend", gateway_checks)
    section("Keycloak", keycloak_checks)
    section("Anmeldeseite", login_page_checks)
    section("Anmeldung per PKCE (wie die App)", account_checks)
    failed = results.count(False)
    print(f"{len(results) - failed}/{len(results)} Checks bestanden")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
