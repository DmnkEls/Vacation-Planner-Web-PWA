"""Tests ohne Modell: python3 -m unittest test_runner (im Ordner tools/llm-eval)."""
import argparse
import copy
import json
import pathlib
import tempfile
import unittest
from unittest import mock

import runner

TEXT = "Buchung PLATZ1, LX1234 am 15. Nov 2027 um 10:30 ab FRA, an NRT 16.11.2027 08:15"
SOLL = json.loads((runner.ROOT / "cases/beispiel-flug/erwartet.json").read_text(encoding="utf-8"))


def ergebnis(buchungen):
    return {"daten": {"buchungen": buchungen}, "valide": True}


class Bewertung(unittest.TestCase):
    def setUp(self):
        self.soll = copy.deepcopy(SOLL)
        self.ist = copy.deepcopy(SOLL["buchungen"])

    def werte(self, text=TEXT):
        return runner.bewerten(ergebnis(self.ist), self.soll, text)

    def test_alles_richtig_auch_mit_leerem_feld(self):
        self.soll["buchungen"][0]["reisender"] = self.ist[0]["reisender"] = None
        w = self.werte()
        self.assertEqual((w["feldtreffer"], w["vollstaendig_korrekt"], w["halluzinationen"]), (1.0, "1/1", 0))
        self.assertIsNone(w["zeitzone"])

    def test_erfundener_wert_in_leerem_feld(self):
        self.soll["buchungen"][0]["reisender"] = None
        self.ist[0]["reisender"] = "Erika Erfunden"
        w = self.werte()
        self.assertEqual((w["vollstaendig_korrekt"], w["halluzinationen"]), ("0/1", 1))

    def test_falsches_datum_aus_dem_text_ist_keine_halluzination(self):
        self.ist[0]["ankunft"]["datum"] = "2027-11-15"
        self.assertEqual(self.werte()["halluzinationen"], 0)
        self.ist[0]["ankunft"]["datum"] = "2027-12-24"
        self.assertEqual(self.werte()["halluzinationen"], 1)

    def test_doppelte_und_fehlende_buchungen(self):
        self.ist.append(copy.deepcopy(self.ist[0]))
        w = self.werte()
        self.assertEqual((w["vollstaendig_korrekt"], w["ueberzaehlige_buchungen"]), ("1/1", 1))
        self.ist = []
        w = self.werte()
        self.assertEqual((w["fehlende_buchungen"], w["feldtreffer"]), (1, 0.0))

    def test_hin_und_rueckflug_mit_gleicher_nummer(self):
        rueck = copy.deepcopy(self.ist[0])
        rueck["abflug"]["datum"] = rueck["ankunft"]["datum"] = "2027-11-30"
        self.soll["buchungen"].append(copy.deepcopy(rueck))
        self.ist = [rueck, self.ist[0]]
        self.assertEqual(self.werte()["vollstaendig_korrekt"], "2/2")

    def test_zeitzone_duplikat_und_reise(self):
        s, i = self.soll["buchungen"][0], self.ist[0]
        s["abflug"]["zeitzone"], i["abflug"]["zeitzone"] = "+01:00", "+01:00"
        s["ankunft"]["zeitzone"], i["ankunft"]["zeitzone"] = "+09:00", "+01:00"
        s.update(duplikat=True, reise="r1")
        i.update(duplikat=True, reise=None)
        w = self.werte()
        self.assertEqual((w["zeitzone"], w["duplikat"], w["reise"], w["vollstaendig_korrekt"]), ("1/2", "1/1", "0/1", "0/1"))

    def test_schreibweisen(self):
        s, i = self.soll["buchungen"][0], self.ist[0]
        i["flugnummer"], i["abflug"]["ort"] = "lx 1234", "Frankfurt"
        self.assertEqual(self.werte()["vollstaendig_korrekt"], "0/1")
        s["auch_richtig"] = {"abflug.ort": ["Frankfurt"]}
        self.assertEqual(self.werte()["vollstaendig_korrekt"], "1/1")

    def test_duplikat_zaehlt_nur_mit_werkzeugen(self):
        self.soll["buchungen"][0]["duplikat"] = True
        w = runner.bewerten(ergebnis(self.ist), self.soll, TEXT, mit_werkzeugen=False)
        self.assertEqual((w["duplikat"], w["vollstaendig_korrekt"]), (None, "1/1"))

    def test_nur_bild_ohne_halluzinationsmass(self):
        self.assertIsNone(self.werte(text="")["halluzinationen"])


class Ablauf(unittest.TestCase):
    def test_werkzeuge(self):
        k = {"buchungen": {"A1": {"reise": "r1"}}, "reisen": [{"id": "r1", "von": "2027-11-10", "bis": "2027-11-20"}]}
        self.assertEqual(json.loads(runner.werkzeug("suche_reise", {"buchungsnummer": "A1"}, k))["ergebnis"], [{"reise": "r1"}])
        self.assertEqual(json.loads(runner.werkzeug("suche_reise", {"buchungsnummer": "B2"}, k))["ergebnis"], [])
        self.assertEqual(len(json.loads(runner.werkzeug("finde_reise", {"datum": "2027-11-15"}, k))["ergebnis"]), 1)
        self.assertEqual(json.loads(runner.werkzeug("finde_reise", {}, k))["ergebnis"], [])

    def test_eingabewege(self):
        with tempfile.TemporaryDirectory() as d:
            fall = pathlib.Path(d)
            self.assertIsNone(runner.eingabe(fall, "E1"))
            (fall / "seite1.png").write_bytes(b"bild")
            self.assertEqual(runner.eingabe(fall, "E3"), ("", ["YmlsZA=="]))
            self.assertIsNone(runner.eingabe(fall, "E4"))
            (fall / "ocr.txt").write_text("Text", encoding="utf-8")
            self.assertEqual(runner.eingabe(fall, "E4"), ("Text", ["YmlsZA=="]))
            self.assertEqual(runner.eingabe(fall, "E2"), ("Text", []))

    def test_t1_antwortet_am_ende_mit_schema_und_zaehlt_alle_zeiten(self):
        antworten = [
            {"message": {"role": "assistant", "content": "", "tool_calls": [{"function": {"name": "flughafen", "arguments": {"code": "FRA"}}}]}},
            {"message": {"role": "assistant", "content": "fertig"}},
            {"message": {"role": "assistant", "content": json.dumps(SOLL)}, "prompt_eval_count": 900},
        ]
        args = argparse.Namespace(arch="A2", tools="T1", host="h", model="m", ctx=4096)
        with mock.patch.object(runner, "chat", side_effect=[{**a, "_sekunden": 2.0} for a in antworten]) as chat:
            e = runner.ausfuehren(args, TEXT, ["YmlsZA=="], {})
        self.assertEqual((e["valide"], e["sekunden"], e["tokens"], len(e["tool_aufrufe"])), (True, 6.0, 900, 1))
        letzter = chat.call_args.args
        self.assertIn("duplikat", letzter[3]["properties"]["buchungen"]["items"]["required"])
        self.assertIsNone(letzter[5])
        self.assertEqual(letzter[2][1]["images"], ["YmlsZA=="])


if __name__ == "__main__":
    unittest.main()
