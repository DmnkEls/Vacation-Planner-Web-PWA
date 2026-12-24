"""LLM-Evaluation für den Buchungs-Import (Issue #60).

Ruft Ollama direkt auf und misst Varianten, ohne die App zu verändern:
  --arch A2   Modell extrahiert alles per JSON-Schema
  --arch A3   wie A2, aber jedes Feld mit Textbeleg (Zitat aus der Eingabe)
  --tools T1  zusätzlich nur lesende Werkzeuge (Stubs aus kontext.json)
  --input E1  Text aus eingabe.txt (E2: derselbe Weg mit Tesseract-Text in ocr.txt)
  --input E3  nur Seitenbilder (seite*.png/jpg), E4 Seitenbilder und Tesseract-Text
A1 (heutige Regeln aus BookingFacts) läuft im Java-Teil und ist hier nicht enthalten.

Ergebnisse landen unter results/ (gitignoriert). Testdaten gehören nicht ins Repo.
"""
import argparse
import base64
import datetime as dt
import functools
import json
import pathlib
import time
import urllib.request

ROOT = pathlib.Path(__file__).parent
SCHEMA = json.loads((ROOT / "schema" / "buchung.schema.json").read_text(encoding="utf-8"))
FELDER = ["buchungsnummer", "reisender", "flugnummer"]
ZEIT = ["ort", "datum", "uhrzeit"]
BILDER = {".png", ".jpg", ".jpeg", ".webp"}
# Nur mit Werkzeugen (T1) beantwortbar: Gibt es die Buchung schon, und zu welcher Reise gehört sie?
ZUORDNUNG = {"duplikat": {"type": "boolean"}, "reise": {"type": ["string", "null"]}}

SYSTEM = ("Du extrahierst Reisebuchungen aus dem Text. Erfinde nichts: fehlt eine Angabe, nimm null. "
          "Wähle den Buchungstyp nur aus der Liste. "
          # Ollama erzwingt "pattern" aus dem Schema nicht, deshalb stehen die Formate auch hier
          "Datum als JJJJ-MM-TT, Uhrzeit als HH:MM, Zeitzone als Abstand zu UTC wie +05:30 oder null. "
          "Je Flugstrecke, Zugfahrt, Unterkunft oder Kreuzfahrt eine eigene Buchung, auch bei Hin- und Rückreise. "
          "abflug ist der Beginn (Abflug, Check-in, Abholung, Einlass), ankunft das Ende (Ankunft, Check-out, Rückgabe). "
          "ort ist beim Flug der IATA-Code, sonst Bahnhof, Hafen oder Name der Unterkunft. "
          "reisender ist nur die zuerst genannte reisende Person, flugnummer auch eine Zug- oder Busnummer. "
          "Werbung und Angebote ohne Buchung ergeben eine leere Liste. Gib ausschließlich JSON nach dem Schema aus.")
SYSTEM_A3 = SYSTEM + (" Ergänze zu jedem Feld in 'belege' das wörtliche Zitat aus dem Text, das es belegt.")
ZUSATZ_T1 = (" Prüfe mit suche_reise, ob es die Buchung schon gibt (duplikat), und mit finde_reise, zu welcher Reise sie "
             "gehört (reise = Kennung der Reise oder null).")

TOOLS = [
    {"type": "function", "function": {"name": "suche_reise", "description": "Sucht bestehende Buchungen per Buchungsnummer (Duplikate).",
                                      "parameters": {"type": "object", "properties": {"buchungsnummer": {"type": "string"}}, "required": ["buchungsnummer"]}}},
    {"type": "function", "function": {"name": "finde_reise", "description": "Reisen, in deren Zeitraum ein Datum fällt.",
                                      "parameters": {"type": "object", "properties": {"datum": {"type": "string", "description": "JJJJ-MM-TT"}}, "required": ["datum"]}}},
    {"type": "function", "function": {"name": "flughafen", "description": "Name eines Flughafens per IATA-Code.",
                                      "parameters": {"type": "object", "properties": {"code": {"type": "string"}}, "required": ["code"]}}},
]


@functools.lru_cache
def faehigkeiten(host, modell):
    req = urllib.request.Request(f"{host}/api/show", data=json.dumps({"model": modell}).encode(),
                                 headers={"Content-Type": "application/json"})
    with urllib.request.urlopen(req, timeout=60) as r:
        return json.loads(r.read()).get("capabilities", [])


def chat(host, modell, nachrichten, schema, ctx, tools=None):
    body = {"model": modell, "messages": nachrichten, "stream": False,
            "options": {"temperature": 0, "num_ctx": ctx, "num_predict": 4000}}
    if schema:
        body["format"] = schema
    if "thinking" in faehigkeiten(host, modell):
        body["think"] = False
    if tools:
        body["tools"] = tools
    req = urllib.request.Request(f"{host}/api/chat", data=json.dumps(body).encode(),
                                 headers={"Content-Type": "application/json"})
    start = time.time()
    with urllib.request.urlopen(req, timeout=7200) as r:
        antwort = json.loads(r.read())
    antwort["_sekunden"] = round(time.time() - start, 1)
    return antwort


def werkzeug(name, args, kontext):
    if name == "suche_reise":
        # „buchungen“ unterscheidet nach Nummer; „suche_reise“ ist die ältere Form mit fester Antwort
        if "buchungen" in kontext:
            hit = kontext["buchungen"].get(args.get("buchungsnummer"))
            return json.dumps({"ergebnis": [hit] if hit else []}, ensure_ascii=False)
        return json.dumps(kontext.get("suche_reise", {"ergebnis": []}), ensure_ascii=False)
    if name == "finde_reise":
        tag = str(args.get("datum") or "")
        return json.dumps({"ergebnis": [r for r in kontext.get("reisen", []) if r["von"] <= tag <= r["bis"]]}, ensure_ascii=False)
    if name == "flughafen":
        return json.dumps({"name": kontext.get("flughafen", {}).get(args.get("code"))}, ensure_ascii=False)
    return json.dumps({"fehler": "unbekanntes Werkzeug"})


def eingabe(fall, weg):
    """Text und Bilder (Base64) für den Eingabeweg; `None`, wenn dem Fall die Dateien dafür fehlen."""
    datei = fall / ("eingabe.txt" if weg == "E1" else "ocr.txt")
    bilder = sorted(p for p in fall.glob("seite*") if p.suffix.lower() in BILDER) if weg in ("E3", "E4") else []
    if (weg != "E3" and not datei.exists()) or (weg in ("E3", "E4") and not bilder):
        return None
    text = "" if weg == "E3" else datei.read_text(encoding="utf-8")
    return text, [base64.b64encode(p.read_bytes()).decode() for p in bilder]


def schema_fuer(arch, tools):
    schema = json.loads(json.dumps(SCHEMA))
    buchung = schema["properties"]["buchungen"]["items"]
    if arch == "A3":
        buchung["properties"]["belege"] = {"type": "object", "additionalProperties": {"type": "string"}}
        buchung["required"].append("belege")
    if tools == "T1":
        buchung["properties"].update(ZUORDNUNG)
        buchung["required"].extend(ZUORDNUNG)
    return schema


def ausfuehren(args, text, bilder, kontext):
    schema = schema_fuer(args.arch, args.tools)
    system = (SYSTEM_A3 if args.arch == "A3" else SYSTEM) + (ZUSATZ_T1 if args.tools == "T1" else "")
    frage = {"role": "user", "content": text or "Lies die Buchungen aus den Seitenbildern."}
    if bilder:
        frage["images"] = bilder
    nachrichten = [{"role": "system", "content": system}, frage]
    sekunden, tokens, tool_aufrufe = 0.0, 0, []

    def fragen(schema_, tools_=None):
        nonlocal sekunden, tokens
        antwort = chat(args.host, args.model, nachrichten, schema_, args.ctx, tools_)
        sekunden += antwort["_sekunden"]
        tokens = max(tokens, antwort.get("prompt_eval_count") or 0)
        return antwort["message"]

    if args.tools == "T1":
        for _ in range(4):
            msg = fragen(None, TOOLS)
            if not msg.get("tool_calls"):
                break
            nachrichten.append(msg)
            for call in msg["tool_calls"]:
                name = call["function"]["name"]
                arg = call["function"].get("arguments", {})
                tool_aufrufe.append({"name": name, "args": arg})
                nachrichten.append({"role": "tool", "content": werkzeug(name, arg, kontext), "tool_name": name})
    # Die Antwort selbst immer mit Schema und ohne Werkzeuge: Beides zusammen lässt sich nicht erzwingen.
    msg = fragen(schema)
    try:
        daten = json.loads(msg.get("content") or "{}")
        valide = isinstance(daten, dict) and isinstance(daten.get("buchungen"), list)
    except json.JSONDecodeError:
        daten, valide = {}, False
    return {"daten": daten, "valide": valide, "sekunden": round(sekunden, 1), "tokens": tokens,
            "tool_aufrufe": tool_aufrufe, "rohantwort": msg.get("content")}


def gleich(ist, soll):
    """Vergleich ohne Leerzeichen und Großschreibung: „EW 972“ ist „EW972“."""
    return ist == soll or (isinstance(ist, str) and isinstance(soll, str)
                           and "".join(ist.split()).lower() == "".join(soll.split()).lower())


def zuordnen(erwartet, gefunden):
    """Jede erwartete Buchung bekommt höchstens einen Fund: gleiche Nummer und Art, dann gleiche Art und gleicher Tag."""
    frei = list(gefunden)
    paare = [None] * len(erwartet)
    tag = lambda b: ((b.get("abflug") or {}).get("datum"))
    regeln = (lambda e, g: g.get("typ") == e["typ"] and gleich(g.get("buchungsnummer"), e["buchungsnummer"]) and tag(g) == tag(e),
              lambda e, g: g.get("typ") == e["typ"] and e["buchungsnummer"] and gleich(g.get("buchungsnummer"), e["buchungsnummer"]),
              lambda e, g: g.get("typ") == e["typ"] and tag(e) and tag(g) == tag(e))
    for passt in regeln:
        for i, e in enumerate(erwartet):
            if paare[i] is None:
                paare[i] = next((g for g in frei if passt(e, g)), None)
                if paare[i] is not None:
                    frei = [g for g in frei if g is not paare[i]]
    return paare, frei


def im_text(feld, wert, text):
    """Steht der Wert im Text? Daten und Zeiten auch in den üblichen deutschen und englischen Schreibweisen."""
    formen = [str(wert)]
    if feld.endswith("datum"):
        try:
            d = dt.date.fromisoformat(str(wert))
        except ValueError:
            return False
        formen += [d.strftime("%d.%m.%Y"), d.strftime("%d.%m.%y"), f"{d.day}.{d.month}.{d.year}", d.strftime("%d/%m/%Y")]
        namen = MONATE[d.month - 1]
        if any(f"{t}{n}".lower() in text.lower() for n in namen for t in (f"{d.day}. ", f"{d.day:02}. ", f"{d.day} ", f"{d.day:02} ")):
            return True
    elif feld.endswith("uhrzeit"):
        formen += [str(wert).replace(":", "."), str(wert).lstrip("0")]
    return any(f.lower() in text.lower() for f in formen)


MONATE = [("Jan",), ("Feb",), ("Mär", "Mar"), ("Apr",), ("Mai", "May"), ("Jun",), ("Jul",), ("Aug",), ("Sep",), ("Okt", "Oct"), ("Nov",), ("Dez", "Dec")]


def bewerten(ergebnis, erwartet, text, mit_werkzeugen=True):
    """
    Feldgenaue Treffer und vollständig korrekte Buchungen. Ein zu Recht leeres Feld ist ein Treffer. Zeitzone, Duplikat
    und Reise zählen nur, wenn die Referenz sie nennt. Halluzination: falscher Wert, der auch nicht im Text steht.
    `auch_richtig` nennt je Feld weitere richtige Schreibweisen. Duplikat und Reise zählen nur mit Werkzeugen.
    Ohne Text (nur Bild) lässt sich das nicht prüfen, dann ist sie `None`.
    """
    soll_b = erwartet["buchungen"]
    gefunden = [g for g in ergebnis["daten"].get("buchungen", []) if isinstance(g, dict)] if ergebnis["valide"] else []
    paare, ueberzaehlig = zuordnen(soll_b, gefunden)
    treffer = gesamt = halluz = gesetzt = vollstaendig = 0
    gruppen = {"zeitzone": [0, 0], "duplikat": [0, 0], "reise": [0, 0]}
    for e, b in zip(soll_b, paare):
        pruefe = [(f, e.get(f), (b or {}).get(f)) for f in ["typ", *FELDER]]
        for teil in ("abflug", "ankunft"):
            ist_teil = (b or {}).get(teil) or {}
            pruefe += [(f"{teil}.{z}", e[teil].get(z), ist_teil.get(z)) for z in ZEIT]
            if "zeitzone" in e[teil]:
                pruefe.append((f"{teil}.zeitzone", e[teil]["zeitzone"], ist_teil.get("zeitzone")))
        pruefe += [(f, e[f], (b or {}).get(f)) for f in ZUORDNUNG if f in e and mit_werkzeugen]
        alle = b is not None
        for name, soll, ist in pruefe:
            richtig = b is not None and any(gleich(ist, s) for s in [soll, *e.get("auch_richtig", {}).get(name, [])])
            gesamt += 1
            treffer += richtig
            gesetzt += ist is not None
            alle = alle and richtig
            gruppe = gruppen.get(name.split(".")[-1])
            if gruppe:
                gruppe[0] += richtig
                gruppe[1] += 1
            elif not richtig and ist not in (None, "") and name != "typ" and text and not im_text(name, ist, text):
                halluz += 1
        vollstaendig += alle
    return {
        "feldtreffer": round(treffer / gesamt, 3) if gesamt else None,
        "vollstaendig_korrekt": f"{vollstaendig}/{len(soll_b)}",
        "fehlende_buchungen": sum(p is None for p in paare),
        "ueberzaehlige_buchungen": len(ueberzaehlig),
        "halluzinationen": halluz if text else None,
        "gesetzte_felder": gesetzt,
        **{name: f"{a}/{b}" if b else None for name, (a, b) in gruppen.items()},
    }


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--cases", required=True, help="Ordner mit Fällen (je Ordner eingabe.txt, erwartet.json)")
    p.add_argument("--model", required=True, help="Ollama-Tag, z. B. qwen3.5:4b")
    p.add_argument("--arch", choices=["A2", "A3"], default="A2")
    p.add_argument("--tools", choices=["T0", "T1"], default="T0")
    p.add_argument("--input", choices=["E1", "E2", "E3", "E4"], default="E1", help="Eingabeweg")
    p.add_argument("--ctx", type=int, default=4096)
    p.add_argument("--host", default="http://localhost:11434")
    p.add_argument("--out", default=str(ROOT / "results"))
    args = p.parse_args()
    if args.tools == "T1" and "tools" not in faehigkeiten(args.host, args.model):
        p.error(f"{args.model} unterstützt keine Werkzeuge, T1 ist damit nicht messbar")

    faelle = sorted(d for d in pathlib.Path(args.cases).iterdir() if (d / "erwartet.json").exists())
    zeit = dt.datetime.now().strftime("%Y%m%d-%H%M%S")
    zeilen, uebersprungen = [], []
    for fall in faelle:
        kontext = json.loads((fall / "kontext.json").read_text(encoding="utf-8")) if (fall / "kontext.json").exists() else {}
        erwartet = json.loads((fall / "erwartet.json").read_text(encoding="utf-8"))
        material = eingabe(fall, args.input)
        if material is None:
            print(f"{fall.name}: übersprungen, keine Dateien für {args.input}")
            uebersprungen.append(fall.name)
            continue
        text, bilder = material
        ergebnis = ausfuehren(args, text, bilder, kontext)
        zeilen.append({"fall": fall.name, **bewerten(ergebnis, erwartet, text, args.tools == "T1"), "sekunden": ergebnis["sekunden"],
                       "valide": ergebnis["valide"], "tokens_eingabe": ergebnis["tokens"],
                       # Ollama kürzt still: Füllt die Eingabe das Fenster fast aus, fehlte vermutlich Text
                       "kontext_voll": ergebnis["tokens"] >= args.ctx * 0.95, "tool_aufrufe": len(ergebnis["tool_aufrufe"]),
                       "rohantwort": ergebnis["rohantwort"]})
        print(f"{fall.name}: {zeilen[-1]['vollstaendig_korrekt']}, {zeilen[-1]['sekunden']} s")

    out = pathlib.Path(args.out)
    out.mkdir(parents=True, exist_ok=True)
    datei = out / f"{args.model.replace(':', '_')}_{args.arch}_{args.tools}_{args.input}_ctx{args.ctx}_{zeit}.json"
    datei.write_text(json.dumps({"modell": args.model, "architektur": args.arch, "tools": args.tools,
                                 "eingabe": args.input, "kontext": args.ctx, "uebersprungen": uebersprungen, "faelle": zeilen}, ensure_ascii=False, indent=2), encoding="utf-8")
    print(f"Ergebnis: {datei}")


if __name__ == "__main__":
    main()
