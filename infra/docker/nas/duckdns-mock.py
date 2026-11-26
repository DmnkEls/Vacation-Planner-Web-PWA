#!/usr/bin/env python3
"""Nachbau der DuckDNS-Schnittstelle, nur für smoke-test-acme.sh.

acme.sh meldet den Prüfeintrag für das Zertifikat unter https://www.duckdns.org/update an. Im Test
antwortet dieser Dienst stattdessen; im Compose-Netz ist er unter dem Namen www.duckdns.org
erreichbar. Er prüft den Token wie DuckDNS („OK“ oder „KO“) und trägt den Prüfeintrag bei der
Test-Umgebung ein, damit Pebble ihn bei der Prüfung findet.

Jede Anfrage wird in MOCK_LOG als JSON-Zeile festgehalten. So sieht der Test, was das DuckDNS-Modul
von acme.sh wirklich gesendet hat.

Umgebungsvariablen: MOCK_TOKEN, MOCK_LOG, MOCK_CERT, MOCK_KEY, CHALLTESTSRV (optional)
"""
import json
import os
import ssl
import time
import urllib.parse
import urllib.request
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

TOKEN = os.environ["MOCK_TOKEN"]
CHALLTESTSRV = os.environ.get("CHALLTESTSRV", "http://pebble-challtestsrv:8055")
LOG = os.environ["MOCK_LOG"]
# Domain -> aktuell gesetzter Prüfeintrag. DuckDNS kennt je Name genau einen.
TXT = {}


def record(**entry):
    entry["time"] = time.time()
    with open(LOG, "a", encoding="utf-8") as log:
        log.write(json.dumps(entry) + "\n")


def challtestsrv(path, domain, value=None):
    """Trägt den Prüfeintrag bei der Test-Umgebung ein (set-txt) oder entfernt ihn (clear-txt).

    DuckDNS wird wie acme.sh nur der Kurzname gemeldet („vp-smoke“); gesucht wird später unter dem
    vollständigen Namen.
    """
    if "." not in domain:
        domain += ".duckdns.org"
    data = {"host": "_acme-challenge." + domain + "."}  # die Test-Umgebung verlangt den Punkt am Ende
    if value is not None:
        data["value"] = value
    request = urllib.request.Request(
        CHALLTESTSRV + path, data=json.dumps(data).encode(),
        headers={"Content-Type": "application/json"}, method="POST",
    )
    with urllib.request.urlopen(request, timeout=10) as response:
        response.read()


class Handler(BaseHTTPRequestHandler):
    def reply(self, text, **entry):
        record(**entry)
        body = text.encode()
        self.send_response(200)
        self.send_header("Content-Type", "text/plain")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def log_message(self, *args):  # Die Ausgaben stehen in MOCK_LOG.
        pass

    def do_GET(self):
        url = urllib.parse.urlsplit(self.path)
        query = urllib.parse.parse_qs(url.query, keep_blank_values=True)
        domain = query.get("domains", [""])[0]
        txt = query.get("txt", [""])[0]
        clear = query.get("clear", [""])[0] == "true"
        token_ok = query.get("token", [""])[0] == TOKEN
        if url.path != "/update" or not domain or "," in domain:
            self.reply("KO", action="unexpected", path=self.path)
        elif not token_ok:
            self.reply("KO", action="rejected", domain=domain, token_ok=False)
        else:
            try:
                if clear:
                    old = TXT.pop(domain, "")
                    if old:
                        challtestsrv("/clear-txt", domain)
                    self.reply("OK", action="clear", domain=domain, txt=old)
                elif txt:
                    old = TXT.get(domain, "")
                    if old and old != txt:
                        challtestsrv("/clear-txt", domain)
                    TXT[domain] = txt
                    challtestsrv("/set-txt", domain, txt)
                    self.reply("OK", action="set", domain=domain, txt=txt)
                else:
                    # Adresse statt Prüfeintrag (Parameter ip oder ipv6): für den Test ohne Bedeutung.
                    self.reply("OK", action="address", domain=domain)
            except Exception as error:  # Test-Umgebung nicht erreichbar
                self.reply("KO", action="error", domain=domain, error=str(error))


def main():
    context = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    context.load_cert_chain(os.environ["MOCK_CERT"], os.environ["MOCK_KEY"])
    server = ThreadingHTTPServer(("0.0.0.0", 443), Handler)
    server.socket = context.wrap_socket(server.socket, server_side=True)
    server.serve_forever()


if __name__ == "__main__":
    main()
