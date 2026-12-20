"""LLM-Evaluation für den Buchungs-Import (Issue #60).

Ruft Ollama direkt auf und misst Varianten, ohne die App zu verändern:
  --arch A2   Modell extrahiert alles per JSON-Schema
  --arch A3   wie A2, aber jedes Feld mit Textbeleg (Zitat aus der Eingabe)
  --tools T1  zusätzlich nur lesende Werkzeuge (Stubs aus kontext.json)
A1 (heutige Regeln aus BookingFacts) läuft im Java-Teil und ist hier nicht enthalten.

Ergebnisse landen unter results/ (gitignoriert). Testdaten gehören nicht ins Repo.
"""
import argparse
import datetime as dt
import json
import pathlib
import time
import urllib.request

ROOT = pathlib.Path(__file__).parent
SCHEMA = json.loads((ROOT / "schema" / "buchung.schema.json").read_text(encoding="utf-8"))
FELDER = ["buchungsnummer", "reisender", "flugnummer"]
ZEIT = ["ort", "datum", "uhrzeit"]

SYSTEM = ("Du extrahierst Reisebuchungen aus dem Text. Erfinde nichts: fehlt eine Angabe, nimm null. "
          "Wähle den Buchungstyp nur aus der Liste. Gib ausschließlich JSON nach dem Schema aus.")
SYSTEM_A3 = SYSTEM + (" Ergänze zu jedem Feld in 'belege' das wörtliche Zitat aus dem Text, das es belegt.")

TOOLS = [
    {"type": "function", "function": {"name": "suche_reise", "description": "Sucht bestehende Buchungen per Buchungsnummer (Duplikate).",
                                      "parameters": {"type": "object", "properties": {"buchungsnummer": {"type": "string"}}, "required": ["buchungsnummer"]}}},
    {"type": "function", "function": {"name": "flughafen", "description": "Name eines Flughafens per IATA-Code.",
                                      "parameters": {"type": "object", "properties": {"code": {"type": "string"}}, "required": ["code"]}}},
]


def chat(host, modell, nachrichten, schema, ctx, tools=None):
    body = {"model": modell, "messages": nachrichten, "stream": False, "format": schema,
            "options": {"temperature": 0, "num_ctx": ctx}}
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
        return json.dumps(kontext.get("suche_reise", {"ergebnis": []}), ensure_ascii=False)
    if name == "flughafen":
        return json.dumps({"name": kontext.get("flughafen", {}).get(args.get("code"))}, ensure_ascii=False)
    return json.dumps({"fehler": "unbekanntes Werkzeug"})


def ausfuehren(args, fall, kontext):
    text = (fall / "eingabe.txt").read_text(encoding="utf-8")
    schema = SCHEMA
    system = SYSTEM_A3 if args.arch == "A3" else SYSTEM
    if args.arch == "A3":
        schema = json.loads(json.dumps(SCHEMA))
        schema["properties"]["buchungen"]["items"]["properties"]["belege"] = {
            "type": "object", "additionalProperties": {"type": "string"}}
        schema["properties"]["buchungen"]["items"]["required"].append("belege")
    nachrichten = [{"role": "system", "content": system}, {"role": "user", "content": text}]
    tools = TOOLS if args.tools == "T1" else None
    tool_aufrufe = []
    for _ in range(4):
        antwort = chat(args.host, args.model, nachrichten, schema if not tools else None, args.ctx, tools)
        msg = antwort["message"]
        nachrichten.append(msg)
        if not msg.get("tool_calls"):
            break
        for call in msg["tool_calls"]:
            name = call["function"]["name"]
            arg = call["function"].get("arguments", {})
            tool_aufrufe.append({"name": name, "args": arg})
            nachrichten.append({"role": "tool", "content": werkzeug(name, arg, kontext), "name": name})
    try:
        daten = json.loads(msg.get("content") or "{}")
        valide = True
    except json.JSONDecodeError:
        daten, valide = {}, False
    return {"daten": daten, "valide": valide, "sekunden": antwort.get("_sekunden"),
            "tool_aufrufe": tool_aufrufe, "rohantwort": msg.get("content")}


def bewerten(ergebnis, erwartet, text):
    """Feldgenaue Treffer, Halluzinationen (gesetzt, aber nicht im Text belegt), Vollständigkeit je Buchung."""
    erwartet_b = erwartet["buchungen"]
    gefunden = ergebnis["daten"].get("buchungen", []) if ergebnis["valide"] else []
    treffer = gesamt = halluz = gesetzt = 0
    vollstaendig = 0
    for e in erwartet_b:
        b = next((g for g in gefunden if g.get("typ") == e["typ"] and g.get("buchungsnummer") == e["buchungsnummer"]), None)
        pruefe = [(f, e.get(f), (b or {}).get(f)) for f in FELDER]
        for teil in ("abflug", "ankunft"):
            for z in ZEIT:
                pruefe.append((f"{teil}.{z}", e[teil][z], ((b or {}).get(teil) or {}).get(z)))
        alle = True
        for name, soll, ist in pruefe:
            gesamt += 1
            if ist is not None:
                gesetzt += 1
                if ist == soll:
                    treffer += 1
                else:
                    alle = False
                    if ist not in (None, "") and str(ist) not in text:
                        halluz += 1
            elif soll is not None:
                alle = False
        vollstaendig += 1 if (b is not None and alle) else 0
    for g in gefunden:
        if not any(e["buchungsnummer"] == g.get("buchungsnummer") for e in erwartet_b):
            halluz += 1
    return {
        "feldtreffer": round(treffer / gesamt, 3) if gesamt else None,
        "vollstaendig_korrekt": f"{vollstaendig}/{len(erwartet_b)}",
        "halluzinationen": halluz,
        "gesetzte_felder": gesetzt,
    }


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--cases", required=True, help="Ordner mit Fällen (je Ordner eingabe.txt, erwartet.json)")
    p.add_argument("--model", required=True, help="Ollama-Tag, z. B. qwen3.5:4b")
    p.add_argument("--arch", choices=["A2", "A3"], default="A2")
    p.add_argument("--tools", choices=["T0", "T1"], default="T0")
    p.add_argument("--ctx", type=int, default=4096)
    p.add_argument("--host", default="http://localhost:11434")
    p.add_argument("--out", default=str(ROOT / "results"))
    args = p.parse_args()

    faelle = sorted(d for d in pathlib.Path(args.cases).iterdir() if (d / "erwartet.json").exists())
    zeit = dt.datetime.now().strftime("%Y%m%d-%H%M%S")
    zeilen = []
    for fall in faelle:
        kontext = json.loads((fall / "kontext.json").read_text(encoding="utf-8")) if (fall / "kontext.json").exists() else {}
        erwartet = json.loads((fall / "erwartet.json").read_text(encoding="utf-8"))
        text = (fall / "eingabe.txt").read_text(encoding="utf-8")
        ergebnis = ausfuehren(args, fall, kontext)
        zeilen.append({"fall": fall.name, **bewerten(ergebnis, erwartet, text), "sekunden": ergebnis["sekunden"],
                       "valide": ergebnis["valide"], "tool_aufrufe": len(ergebnis["tool_aufrufe"]),
                       "rohantwort": ergebnis["rohantwort"]})
        print(f"{fall.name}: {zeilen[-1]['vollstaendig_korrekt']}, {zeilen[-1]['sekunden']} s")

    out = pathlib.Path(args.out)
    out.mkdir(parents=True, exist_ok=True)
    datei = out / f"{args.model.replace(':', '_')}_{args.arch}_{args.tools}_ctx{args.ctx}_{zeit}.json"
    datei.write_text(json.dumps({"modell": args.model, "architektur": args.arch, "tools": args.tools,
                                 "kontext": args.ctx, "faelle": zeilen}, ensure_ascii=False, indent=2), encoding="utf-8")
    print(f"Ergebnis: {datei}")


if __name__ == "__main__":
    main()
