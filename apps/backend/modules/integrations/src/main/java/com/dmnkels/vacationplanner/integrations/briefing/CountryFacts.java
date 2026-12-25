package com.dmnkels.vacationplanner.integrations.briefing;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Feste Länderdaten fürs Reise-Briefing (#118): Steckdosen, Spannung, Notrufnummern, Trinkgeld. Bewusst eine
 * Tabelle im Code und nicht aus einem Sprachmodell – das hat in der Messung (#46) beim Trinkgeld durchweg falsch
 * gelegen. Die App zeigt „Angaben ohne Gewähr, vor der Reise prüfen“; fehlt ein Land, gibt es nur die Wikivoyage-Abschnitte.
 *
 * @param plugs     Steckertypen nach IEC (A, C, F, G …)
 * @param general   allgemeiner Notruf ({@code null}, wenn es keinen gibt)
 * @param tipping   {@code NONE} unüblich, {@code INCLUDED} im Preis (Kleingeld geben), {@code ROUND} aufrunden,
 *                  {@code USUAL} üblich (~10 %), {@code EXPECTED} erwartet (15–20 %)
 */
public record CountryFacts(
        String code,
        List<String> plugs,
        String voltage,
        String frequency,
        String general,
        String police,
        String ambulance,
        String fire,
        String tipping,
        String tippingNote) {

    // Land|Stecker|Volt|Hz|Notruf|Polizei|Rettung|Feuerwehr|Trinkgeld|Hinweis
    private static final String[] ROWS = {
            "DE|C,F|230|50|112|110|112|112|ROUND|Aufrunden; im Restaurant 5–10 %.",
            "AT|C,F|230|50|112|133|144|122|ROUND|Aufrunden; im Restaurant 5–10 %.",
            "CH|C,J|230|50|112|117|144|118|INCLUDED|Bedienung im Preis; Aufrunden ist nett.",
            "FR|C,E|230|50|112|17|15|18|INCLUDED|Service compris – Kleingeld liegen lassen ist üblich.",
            "IT|C,F,L|230|50|112|112|112|112|INCLUDED|Oft „coperto“ auf der Rechnung; Aufrunden genügt.",
            "ES|C,F|230|50|112|112|112|112|ROUND|Nicht erwartet; Aufrunden oder bis 10 % bei gutem Service.",
            "PT|C,F|230|50|112|112|112|112|ROUND|Aufrunden; im Restaurant 5–10 %.",
            "NL|C,F|230|50|112|112|112|112|ROUND|Aufrunden; im Restaurant 5–10 %.",
            "BE|C,E|230|50|112|101|100|100|INCLUDED|Bedienung im Preis; Aufrunden ist nett.",
            "LU|C,F|230|50|112|113|112|112|INCLUDED|Bedienung im Preis; Aufrunden ist nett.",
            "DK|C,E,F,K|230|50|112|112|112|112|INCLUDED|Bedienung im Preis.",
            "SE|C,F|230|50|112|112|112|112|ROUND|Nicht erwartet; Aufrunden ist nett.",
            "NO|C,F|230|50||112|113|110|ROUND|Nicht erwartet; Aufrunden ist nett.",
            "FI|C,F|230|50|112|112|112|112|NONE|Unüblich.",
            "IS|C,F|230|50|112|112|112|112|NONE|Unüblich.",
            "IE|G|230|50|112|112|112|112|USUAL|Im Restaurant 10–15 %, wenn kein Service berechnet ist.",
            "GB|G|230|50|999|999|999|999|USUAL|Im Restaurant 10–12,5 %; oft schon als „service charge“ berechnet.",
            "PL|C,E|230|50|112|112|112|112|USUAL|Im Restaurant um 10 %.",
            "CZ|C,E|230|50|112|158|155|150|USUAL|Im Restaurant um 10 %.",
            "SK|C,E|230|50|112|158|155|150|USUAL|Im Restaurant um 10 %.",
            "HU|C,F|230|50|112|112|112|112|USUAL|Im Restaurant 10–15 %, falls nicht berechnet.",
            "SI|C,F|230|50|112|113|112|112|USUAL|Im Restaurant um 10 %.",
            "HR|C,F|230|50|112|192|194|193|USUAL|Im Restaurant um 10 %.",
            "GR|C,F|230|50|112|100|166|199|ROUND|Aufrunden; im Restaurant 5–10 %.",
            "CY|G|230|50|112|112|112|112|USUAL|Im Restaurant um 10 %, falls nicht berechnet.",
            "MT|G|230|50|112|112|112|112|USUAL|Im Restaurant um 10 %.",
            "TR|C,F|230|50|112|112|112|112|USUAL|Im Restaurant 5–10 %.",
            "US|A,B|120|60|911|911|911|911|EXPECTED|Im Restaurant 15–20 % erwartet – Teil des Lohns.",
            "CA|A,B|120|60|911|911|911|911|EXPECTED|Im Restaurant 15–20 % erwartet.",
            "MX|A,B|127|60|911|911|911|911|USUAL|Im Restaurant 10–15 %.",
            "BR|C,N|127/220|60||190|192|193|INCLUDED|Meist 10 % „serviço“ auf der Rechnung.",
            "AR|C,I|220|50|911|101|107|100|USUAL|Im Restaurant um 10 %.",
            "CL|C,L|220|50||133|131|132|USUAL|10 % werden meist vorgeschlagen.",
            "PE|A,C|220|60||105|106|116|USUAL|Im Restaurant um 10 %.",
            "JP|A,B|100|50/60||110|119|119|NONE|Unüblich und kann verwirren.",
            "KR|C,F|220|60||112|119|119|NONE|Unüblich.",
            "CN|A,C,I|220|50||110|120|119|NONE|Unüblich.",
            "TH|A,B,C,O|230|50||191|1669|199|ROUND|Kleine Beträge sind üblich, Aufrunden.",
            "VN|A,C|220|50||113|115|114|ROUND|Nicht erwartet, kleine Beträge werden geschätzt.",
            "ID|C,F|230|50|112|110|118|113|ROUND|Oft Service auf der Rechnung; sonst Aufrunden.",
            "MY|G|240|50|999|999|999|994|NONE|Unüblich; oft 10 % Service berechnet.",
            "SG|G|230|50||999|995|995|NONE|Unüblich; 10 % Service sind meist berechnet.",
            "PH|A,B,C|220|60|911|911|911|911|USUAL|Im Restaurant um 10 %, falls nicht berechnet.",
            "IN|C,D,M|230|50|112|112|112|112|USUAL|Im Restaurant um 10 %.",
            "LK|D,G|230|50||119|1990|110|USUAL|Im Restaurant um 10 % zusätzlich zum Service.",
            "AE|C,D,G|230|50||999|998|997|USUAL|Im Restaurant 10–15 %.",
            "EG|C,F|220|50||122|123|180|USUAL|Trinkgeld („Bakschisch“) ist für viele Dienste üblich.",
            "MA|C,E|220|50||19|15|15|USUAL|Im Restaurant um 10 %; kleine Beträge für Dienste.",
            "TN|C,E|230|50||197|190|198|USUAL|Im Restaurant um 10 %.",
            "ZA|C,D,M,N|230|50|112|10111|10177|10177|USUAL|Im Restaurant 10–15 %.",
            "KE|G|240|50|112|999|999|999|USUAL|Im Restaurant um 10 %.",
            "TZ|D,G|230|50|112|112|112|112|USUAL|Im Restaurant um 10 %.",
            "AU|I|230|50|000|000|000|000|NONE|Unüblich; bei sehr gutem Service bis 10 %.",
            "NZ|I|230|50|111|111|111|111|NONE|Unüblich.",
    };

    private static final Map<String, CountryFacts> BY_CODE = new HashMap<>();

    static {
        for (String row : ROWS) {
            String[] f = row.split("\\|", -1);
            if (f.length != 10) {
                throw new IllegalStateException("Länderdaten kaputt: " + row);
            }
            BY_CODE.put(f[0], new CountryFacts(f[0], List.of(f[1].split(",")), f[2],
                    f[3], f[4].isEmpty() ? null : f[4], f[5], f[6], f[7], f[8], f[9]));
        }
    }

    /** Daten eines Landes (ISO 3166-1 alpha-2) oder {@code null}, wenn die Tabelle es nicht kennt. */
    public static CountryFacts of(String code) {
        return code == null ? null : BY_CODE.get(code);
    }

    /**
     * Braucht ein Gerät mit deutschem Stecker einen Adapter? Der Eurostecker (Typ C) passt in C, E, F, J, K, L und N –
     * dieselbe Regel wie in der App ({@code needsAdapter} in {@code briefing.ts}).
     */
    public boolean needsAdapter() {
        return plugs.stream().noneMatch(Set.of("C", "E", "F", "J", "K", "L", "N")::contains);
    }

    static int size() {
        return BY_CODE.size();
    }
}
