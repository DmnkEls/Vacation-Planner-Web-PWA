// Info-Kreise (#51): alle Kurz-Erklärungen an einem Ort – deutsch, ohne Fachjargon, ein bis drei Sätze.
// `term` ist der Begriff, auf den sich der Kreis bezieht („Erklärung zu …“), `text` das, was gezeigt wird.
// Der Kreis erklärt nur Hintergrund: Regeln, warum, wie gerechnet wird. Was sich direkt sagen lässt,
// wird umbeschriftet (apps/frontend/DESIGN.md, Abschnitt „Info-Kreis“).

export const helpTexts = {
  // — Tab „Kosten“ —
  costsSplit: {
    term: 'Davon gebucht und geschätzt',
    text: 'Gebucht heißt: Der Preis steht in einer Buchung. Geschätzt heißt: Du hast ihn vor der Buchung geschätzt. Sobald ein gebuchter Preis da ist, zählt dieser statt der Schätzung.',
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
    text: 'Geplante Zahlungen dafür, zum Beispiel Anzahlung und Restzahlung. Sie bestimmen, wann etwas fällig ist und wie viel noch offen ist.',
  },
  costsPaymentPaid: {
    term: 'bezahlt (Zahlung)',
    text: 'Ein Häkchen heißt: Diese Zahlung ist geleistet. Trag dazu ein, wann und von wem sie bezahlt wurde.',
  },
  costsSettlement: {
    term: 'So gleicht ihr aus',
    text: 'Wer wem wie viel überweist, damit jeder genau seinen Anteil trägt, mit möglichst wenigen Überweisungen. Gerechnet wird mit den Ausgaben und den bezahlten Raten. „Bezahlt“ heißt: Diese Überweisung ist erledigt, sie steht danach unter „Ausgaben“.',
  },

  // — Tab „Übersicht“ —
  tripPeriods: {
    term: 'Mögliche Zeiträume',
    text: 'Der Stern macht einen Zeitraum zum bevorzugten, er steht dann auf der Reise. Beim Reservieren bleiben die anderen als Alternativen stehen.',
  },
  tripPeriodsReserved: {
    term: 'Mögliche Zeiträume',
    text: 'Der Stern verschiebt die Reservierung auf diesen Zeitraum. Er gilt dann bei allen Teilnehmern als belegt. Alternativen lassen sich entfernen, der reservierte Zeitraum nicht.',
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
  accommodationCompare: {
    term: 'Vergleich',
    text: 'Alle Preise stehen in der Währung der Reise, andere rechnet die App mit dem erfassten Kurs um. Verworfene stehen zuletzt. „Reihenfolge“ zeigt die gespeicherte Folge der Unterkünfte.',
  },
  accommodationStations: {
    term: 'Stationen',
    text: 'Hier steht je Nacht, welche gebuchte Unterkunft gilt und wo noch eine fehlt.',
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
    text: 'Gleichmäßig heißt: Alle Teilnehmer zahlen davon dasselbe, auch wer später dazukommt. Mit Anteilen legst du fest, wer wie viel trägt, zum Beispiel 2 : 1 für ein Zimmer für zwei und einen Einzelreisenden.',
  },
  costsSplitPersons: {
    term: 'Wer trägt was',
    text: 'Anteil ist, was eine Person von allen Kosten trägt, gezahlt, was sie schon beglichen hat, und offen, was von ihrem Anteil noch an die Anbieter geht. Rechts steht, ob sie von den anderen Geld zurückbekommt oder noch einzahlt.',
  },
  pushNotifications: {
    term: 'Push-Benachrichtigung',
    text: 'Flugänderungen, Fristen und Erinnerungen kommen als Mitteilung auf dein Handy, sobald du dieses Gerät angemeldet hast – auch wenn die App zu ist. Dafür muss die App installiert und über HTTPS geöffnet sein; der Schalter gilt je Reise und nur für dich.',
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
  // — „Mehr“ —
  displayCurrency: {
    term: 'Umrechnen in',
    text: 'Bei Reisen in anderer Währung steht der Gegenwert hinter dem Betrag („≈ …“), gerechnet mit dem Tageskurs der Europäischen Zentralbank.',
  },
  nightRun: {
    term: 'Sprachmodell',
    text: 'Speisekarten, Steckbriefe, Verhaltensregeln und Packvorschläge entstehen sonst über Nacht. „Jetzt auswerten“ startet das sofort.',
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
  // — „Buchung importieren“ —
  bookingImport: {
    term: 'Buchung importieren',
    text: 'Es geht mit Bestätigungen für Flug, Bahn, Fähre, Unterkunft, Tickets und Mietwagen. Die App liest sie aus, du prüfst die Angaben, erst dann stehen sie in der Reise. In einer Reise findest du das auch über „+“ und „Buchung hochladen“.',
  },
} as const;

export type HelpKey = keyof typeof helpTexts;
export type HelpEntry = (typeof helpTexts)[HelpKey];
