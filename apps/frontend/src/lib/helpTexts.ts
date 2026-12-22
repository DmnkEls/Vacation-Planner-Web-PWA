// Info-Kreise (#51): alle Kurz-Erklärungen an einem Ort – deutsch, ohne Fachjargon, ein bis drei Sätze.
// `term` ist der Begriff, auf den sich der Kreis bezieht („Erklärung zu …“), `text` das, was gezeigt wird.
// Der Kreis erklärt nur Hintergrund: Regeln, warum, wie gerechnet wird. Was sich direkt sagen lässt,
// wird umbeschriftet (apps/frontend/DESIGN.md, Abschnitt „Info-Kreis“).

export const helpTexts = {
  // — Tab „Kosten“ —
  costsTotal: {
    term: 'Reisekosten',
    text: 'Was die Reise insgesamt kostet: alle Kostenpositionen zusammen, in der Reiserwährung. Beträge in einer anderen Währung zählen mit dem Kurs, den du bei der Position eingetragen hast.',
  },
  costsPaid: {
    term: 'bezahlt',
    text: 'Die Summe aller Zahlungen mit Häkchen „bezahlt“, auch wenn sie erst später fällig sind.',
  },
  costsOpen: {
    term: 'noch offen',
    text: 'Gesamt abzüglich der bezahlten Zahlungen. Diesen Betrag musst du noch zahlen.',
  },
  costsSplit: {
    term: 'Davon gebucht und geschätzt',
    text: 'Gebucht heißt: Der Preis steht in einer Buchung. Geschätzt heißt: Du hast ihn vor der Buchung geschätzt. Sobald eine Position einen gebuchten Preis hat, zählt dieser statt der Schätzung.',
  },
  costsItems: {
    term: 'Kostenpositionen',
    text: 'Der Betrag rechts neben einer Position ist der noch offene Rest, nicht der Gesamtpreis. „fällig“ nennt die nächste Zahlung, die noch aussteht.',
  },
  costsMarkPaid: {
    term: 'Als bezahlt markieren',
    text: 'Markiert die nächste fällige Zahlung als heute und von dir bezahlt. Die weiteren Zahlungen der Position bleiben offen.',
  },
  costsEstimated: {
    term: 'Geschätzt',
    text: 'Dein Preis vor der Buchung, zum Beispiel aus einer Suche. Er zählt für die Summe, bis ein gebuchter Preis da ist. Eins von beiden genügt.',
  },
  costsBooked: {
    term: 'Gebucht',
    text: 'Der Preis aus der Buchung, so wie Bestätigung oder Rechnung ihn nennen. Er zählt statt der Schätzung.',
  },
  costsBookedBy: {
    term: 'Gebucht von',
    text: 'Wer von euch die Buchung gemacht hat. Die Angabe ist freiwillig.',
  },
  costsRate: {
    term: 'Kurs',
    text: 'Wie viel 1 in dieser Währung in der Reiserwährung wert ist. Damit rechnet die App den Betrag für alle Summen um.',
  },
  costsPayments: {
    term: 'Zahlungen',
    text: 'Geplante Zahlungen dieser Position, zum Beispiel Anzahlung und Restzahlung. Sie bestimmen, wann etwas fällig ist und wie viel noch offen ist.',
  },
  costsPaymentPaid: {
    term: 'bezahlt (Zahlung)',
    text: 'Ein Häkchen heißt: Diese Zahlung ist geleistet. Trag dazu ein, wann und von wem sie bezahlt wurde.',
  },
  costsBalance: {
    term: 'Dein Saldo',
    text: 'Rechnet nur mit den Ausgaben weiter unten: Wer mehr bezahlt hat, als er tragen muss, bekommt Geld zurück (grün). Wer weniger bezahlt hat, schuldet noch Geld (rot). Reisekosten aus Buchungen zählen hier nicht mit.',
  },
  costsSettlement: {
    term: 'So gleicht ihr aus',
    text: 'Wer wem wie viel überweist, damit am Ende jeder gleich viel von den Ausgaben trägt – mit möglichst wenigen Überweisungen. „Bezahlt“ heißt: Diese Überweisung ist erledigt. Sie wird dann als Ausgabe festgehalten und die Salden stimmen wieder.',
  },
  costsExpenses: {
    term: 'Ausgaben',
    text: 'Gemeinsame Ausgaben der Reise: Wer hat für wen bezahlt? Sie bestimmen die Salden und den Ausgleich.',
  },

  // — Tab „Übersicht“ —
  upcomingPayments: {
    term: 'Anstehende Zahlungen',
    text: 'Alle offenen Zahlungen der Kostenpositionen dieser Reise, sortiert nach Fälligkeit. Die nächste steht oben. Alle Fristen der Reise – auch Stornofristen, Check-in und Boarding – stehen im Bereich Fristen.',
  },
  savingsTarget: {
    term: 'Zielbetrag',
    text: 'Wie viel du bis zur Deadline gespart haben willst, zum Beispiel für eine Anzahlung. Der Sparplan gilt nur für dich.',
  },
  savingsMonthly: {
    term: 'pro Monat',
    text: 'Was du jeden Monat sparen musst, um das Ziel bis zur Deadline zu erreichen: der noch fehlende Betrag geteilt durch die verbleibenden Monate.',
  },

  // — Tab „Unterkunft“ —
  accommodationStatus: {
    term: 'Status',
    text: 'Im Blick heißt gesammelt zum Vergleichen, Favorit steht ganz vorne – reserviert oder gebucht ist damit noch nichts. Verworfen scheidet aus, bleibt aber zum Nachlesen stehen. Gebucht heißt: Diese Option ist die Unterkunft der Reise.',
  },
  accommodationPriceUnit: {
    term: 'Preis gilt',
    text: '„gesamt“ heißt: Der Betrag gilt für den ganzen Aufenthalt. „je Nacht“ heißt: Der Betrag gilt pro Nacht und wird mit den Nächten hochgerechnet.',
  },
  accommodationRate: {
    term: 'Kurs',
    text: 'Wie viel 1 in dieser Währung in der Reiserwährung wert ist. Damit lassen sich alle Optionen trotz unterschiedlicher Währung vergleichen.',
  },
  restaurants: {
    term: 'Restaurants in der Nähe',
    text: 'Restaurants, Imbisse und Cafés im gewählten Umkreis um diese Unterkunft, sortiert nach Luftlinie. Die Liste stammt von OpenStreetMap und wird einen Tag lang wiederverwendet. Ob ein Lokal offen ist, richtet sich nach der Uhrzeit am Reiseziel; „Für einen Tag übernehmen“ legt es als Idee oder mit Uhrzeit im Tagesplan ab.',
  },  sights: {
    term: 'Unternehmungen in der Nähe',
    text: 'Orte aus OpenStreetMap rund um die Unterkunft. „Bekannte zuerst“ stellt Orte mit Wikidata-Eintrag nach vorn – meist die mit Wikipedia-Artikel. Bewertungen und Eintrittspreise kennt OpenStreetMap nicht; „Kostenlos“ heißt, der Eintrag sagt ausdrücklich, dass nichts zu zahlen ist.',
  },


  // — Übersicht: Wetter (#25) —
  weather: {
    term: 'Wetter je Reisetag',
    text: 'Für jeden Reisetag das Wetter dort, wo du dann bist: an der Unterkunft, sonst am Reiseziel. Vorhersagen gibt es bis 16 Tage im Voraus, danach das typische Wetter derselben Tage aus drei Jahren. Die Daten kommen von Open-Meteo, sind 15 Minuten gültig und werden mit „Aktualisieren“ neu geholt.',
  },

  // — Bereich „Fristen“ (#22) —
  deadlines: {
    term: 'Fristen',
    text: 'Alles, was bis zu einem bestimmten Tag erledigt sein muss: Zahlungen, Stornofristen, Check-in und Boarding. Die Termine kommen aus den Kosten, der Unterkunft und den Strecken – änderst du dort etwas, ändert sich die Frist mit.',
  },
  deadlineReminder: {
    term: 'Erinnerung',
    text: 'Wie viele Tage vor einer Frist du eine Erinnerung bekommst, zum Beispiel 7 und 2 Tage vorher. Sie gilt für alle Fristen dieser Reise; erledigte Fristen erinnern nicht.',
  },
  deadlineDone: {
    term: 'Erledigt-Häkchen',
    text: 'Ein Häkchen bedeutet: Diese Frist ist erledigt. Bei Zahlungen setzt das Budget das Häkchen selbst, sobald die Zahlung als bezahlt eingetragen ist – dann zeigt es das nur an und lässt sich hier nicht nehmen.',
  },
  deadlineMissed: {
    term: 'verpasst',
    text: 'Die Frist ist vorbei und wurde nicht erledigt, zum Beispiel eine Zahlung, die nicht als bezahlt eingetragen ist. Hol das Versäumte nach oder setze das Häkchen, wenn es doch passiert ist.',
  },

  // — Tab „Personen“ —
  inviteLink: {
    term: 'Einladungslink',
    text: 'Wer den Link hat, kann deiner Reise beitreten. Gib ihn nur an Menschen, die mitreisen sollen. Nach 7 Tagen läuft er ab.',
  },
  roles: {
    term: 'Rolle',
    text: 'Besitzer: gehört die Reise, nur er lädt ein und entfernt jemanden. Bearbeiter: darf alles ändern. Betrachter: sieht die Reise, ändert aber nichts.',
  },

  // — Offline-Meldungen (über allen Seiten) —
  offlinePending: {
    term: 'Offline und Synchronisieren',
    text: 'Ohne Internet kannst du weiter arbeiten: Neue Einträge und Änderungen bleiben auf dem Gerät. „Synchronisiere“ heißt: Die App sendet sie gerade, sobald eine Verbindung da ist.',
  },
  offlineFailed: {
    term: 'nicht übernommen',
    text: 'Diese Änderungen hat der Server abgelehnt, zum Beispiel weil sich deine Rechte geändert haben oder die Reise gelöscht wurde. Sie werden nicht noch einmal gesendet.',
  },

  // — Kosten verteilen (#27) —
  costsSplitMode: {
    term: 'Verteilung',
    text: 'Gleichmäßig heißt: Alle Teilnehmer zahlen von dieser Position dasselbe, auch wer später dazukommt. Mit Anteilen legst du fest, wer wie viel trägt, zum Beispiel 2 : 1 für ein Zimmer für zwei und einen Einzelreisenden.',
  },
  costsSplitPersons: {
    term: 'Wer trägt was',
    text: 'Anteil ist, was eine Person von allen Kosten trägt, gezahlt, was sie schon belegt hat, und offen, was noch bei den Anbietern zu zahlen ist. Die Differenz zeigt, wer von den anderen Geld zurückbekommt oder noch einzahlt.',
  },
  pushNotifications: {
    term: 'Push-Benachrichtigung',
    text: 'Flugänderungen, Fristen und Erinnerungen kommen als Mitteilung auf dein Handy, sobald du dieses Gerät angemeldet hast – auch wenn die App zu ist. Dafür muss die App installiert und über HTTPS geöffnet sein; der Schalter gilt je Reise und nur für dich.',
  },
  costsDifference: {
    term: 'Differenz',
    text: 'Ein Plus bedeutet, die Person bekommt den Betrag zurück, ein Minus, sie zahlt ihn noch ein. Alle Differenzen zusammen ergeben null, und die Ausgleichsliste setzt sie in möglichst wenige Überweisungen um.',
  },
  leaveQuota: {
    term: 'Urlaubstage',
    text: 'Dein Kontingent steht in den Einstellungen je Jahr; ohne Einstellungen gelten 30 Tage, Montag bis Freitag und die bundesweiten Feiertage. Reisen mit festem Zeitraum und eigene Einträge zählen automatisch als verplant, Sperrtage bleiben für Vorschläge außen vor.',
  },
  leaveProposal: {
    term: 'Empfehlung',
    text: 'Gesucht wird der Zeitraum mit den meisten freien Tagen am Stück für die gewünschten Urlaubstage. Wochenenden, Feiertage deiner Region und Brückentage zwischen Feiertag und Wochenende zählen mit; bei mehreren Blöcken wird das Kontingent so aufgeteilt, dass zusammen am meisten frei wird.',
  },
  leaveBlocked: {
    term: 'Sperrtag',
    text: 'Ein Tag, an dem du keinen Urlaub nehmen kannst, zum Beispiel wegen eines Projekts. Er kostet kein Kontingent, Vorschläge lassen ihn aber außen vor.',
  },
  // — Packlisten-Vorlagen (#50) —
  packingTemplates: {
    term: 'Packlisten-Vorlagen',
    text: 'Eine Vorlage ist eine Packliste, die du an beliebig viele Reisen anhängst – zum Beispiel fürs Camping oder fürs Handgepäck. Angehängt wird eine Kopie: Was schon auf der Liste steht, wird übersprungen, und später änderst du Vorlage und Reise getrennt voneinander.',
  },
  packingTemplateDefault: {
    term: 'Standard-Vorlagen',
    text: 'Tippe in der Zeile einer Vorlage auf „☆ Standard“, um sie zum Standard zu machen. Standard-Vorlagen landen automatisch auf der Packliste jeder neuen Reise, in der Reihenfolge, in der du sie markiert hast; ein weiterer Tipp auf „★ Standard“ nimmt die Markierung zurück. Doppelte Einträge werden dabei übersprungen.',
  },
} as const;

export type HelpKey = keyof typeof helpTexts;
export type HelpEntry = (typeof helpTexts)[HelpKey];
