# Lärmwerk – Produktkonzept (Entwurf, 2026-12-20)

Status: Entwurf zur Abstimmung, nichts umgesetzt. Dieses Dokument steht über `docs/UX-CONCEPT.md` (wie sehen die Screens aus) und neben `docs/ANALYSIS-AND-PLAN.md` (wie wird gemessen). Es beantwortet, wozu die App da ist und was als Nächstes gebaut werden soll.
Aussagen über den Ist-Stand sind am Code geprüft (Stand `ac10778`, v0.1.2). Unsicheres ist mit **[zu prüfen]** markiert.

## 0. Kernidee in drei Sätzen

Lärmwerk ist kein Schallpegelmesser, sondern ein **Beweisheft für Lüftungslärm**: Es beantwortet die Frage „An welchem Ort macht welche Lüftungsstufe wie viel mehr Lärm als ‚Aus‘, und passt das zu den Momenten, in denen es mich stört?“.
Die Währung der App ist deshalb die **Differenz zu „Aus“ am selben Ort mit demselben Handy** (ΔL in dB), nicht der absolute Pegel.
Heute ist die App eine Sammlung einzelner Messungen. Es fehlen die drei Dinge, die aus Messungen einen Beleg machen: die **geführte Messreihe**, der **Stand der Beweisführung** auf der Startseite und der **Bericht für Dritte**.

## 1. Zweck und Leitfrage

### 1.1 Problem
Die Lüftung stört nachts. Stefan will wissen und belegen können, **wo** (Zuluft-/Abluft-Ventil, Lüftungsgerät, Schlafzimmer) und **bei welcher Stufe** (Aus/Reduziert/Normal/Party) sie wie viel lauter ist, um (a) selbst die richtige Stufe bzw. den richtigen Zeitplan zu wählen und (b) gegenüber Handwerker, Lüftungsfirma oder Hausverwaltung nicht nur „es ist zu laut“ zu sagen.

### 1.2 Nutzer und Leser

| Rolle | Wer | Was sie braucht |
|---|---|---|
| Messender | Stefan, allein, ein Gerät (Defy) | Wenig Eingaben, klare Führung, nachts bedienbar |
| Betroffene | Stefan und Mitbewohner | In Sekunden „jetzt stört es“ festhalten |
| Leser des Berichts | Lüftungsfirma, Handwerker, Hausverwaltung | Eine Seite, verständlich ohne App und ohne Akustikwissen, mit ehrlicher Angabe der Methode |

Die App bleibt eine Ein-Nutzer-App ohne Konten. Dritte bekommen ein Dokument, keinen Zugang.

### 1.3 Leitfrage und Erfolg
Leitfrage auf jedem Auswerte-Screen: **„Wie viel lauter als ‚Aus‘ ist Stufe X an Ort Y, und ist das belastbar?“**

Erfolg ist erreicht, wenn:
1. für jeden der vier Orte alle Stufen mit n ≥ 3 gemessen sind (die Vergleichslogik verlangt das schon: `CompareRow.fewRepetitions`),
2. die App zu jedem Ort einen Satz liefert wie „Schlafzimmer: Normal liegt 6 dB über Aus (deutlich, belastbar), Party 11 dB (dominant)“,
3. ein Bericht in unter 2 Minuten erzeugt ist, den ein Dritter ohne Rückfrage versteht,
4. nach einer Anpassung (Ventil eingestellt, Schalldämpfer, anderer Zeitplan) derselbe Bericht „vorher/nachher“ zeigt,
5. „Zu laut“ im Dunkeln in unter 3 Sekunden gespeichert ist.

Nicht Ziel: Grenzwertnachweis, Gutachten, Dauerüberwachung als Selbstzweck, mehrere Geräte oder Nutzer.

## 2. Ehrlichkeit der Messung

### 2.1 Was wir wissen (aus Plan, R2, `device-defy.md`)
- Eigenrauschen von Handy-Mikrofonen typisch 28–34 dB(A); für das Defy nicht gemessen. Nachts im Schlafzimmer liegt der wahre Pegel wahrscheinlich an oder unter dieser Grenze.
- Das Defy nutzt `VOICE_RECOGNITION` (UNPROCESSED wird nicht unterstützt). Effekte sind im Framework aus; ob das HAL Rauschunterdrückung anwendet, ist **weder bestätigt noch ausgeschlossen** (ein Lauf, Drift 2,42 dB über 10-s-Blöcke, ohne Trend). Linearität ist nicht gemessen.
- Keine Kalibrierung, keine Ruhemessung vorhanden. Die App zeigt deshalb Werte wie „−83,5 dB(A) relativ“ (dBFS plus Offset 0).
- Terzbänder unter 100 Hz sind unsicher (Hochpass der MEMS-Mikrofone); Brummen kann unterschätzt werden.

### 2.2 Empfehlung: drei Aussagestufen, sichtbar an jedem Wert

| Stufe | Voraussetzung | Was die App sagt | Was sie nicht sagt |
|---|---|---|---|
| **A – Vergleich** (heute) | gleiche Position, gleiches Handy, „Aus“ am selben Ort in derselben Sitzung | „+6 dB über Aus“, Hörbarkeitsstufe, belastbar ja/nein, Spektrum und Tonspitze | keinen absoluten Pegel, keinen Grenzwertbezug |
| **B – grob absolut** | Kalibrierung per Referenz-App (gibt es schon, als „grob“ gekennzeichnet) | „ca. 38 dB(A), grob“, immer mit Zusatz | „überschreitet“ oder „hält ein“ |
| **C – abgeglichen** | Kalibrierung neben einem Klasse-2-Gerät plus Ruhemessung plus bestandener Linearitätstest | „38 dB(A) (mit Klasse-2-Gerät abgeglichen)“, Vergleich mit einem Zielwert als Orientierung | „Nachweis“, „Gutachten“, „normgerecht gemessen“ |

Die Stufe steht als kleines Kennzeichen neben jeder Zahl und groß im Bericht. Ein Wert wechselt nie stillschweigend die Stufe; das Datenmodell trennt Rohwert und Offset bereits (`laeqDbfs`, `calibrationOffsetDb`), der Vergleich mischt kalibriert und unkalibriert schon heute nicht (R2 L7).

### 2.3 Konkrete Regeln
1. **Schlagzeile ist die Differenz, nicht der Pegel.** Auf Home, Ergebnis und im Bericht steht zuerst ΔL zu „Aus“ mit Hörbarkeitswort. Negative „relativ“-Zahlen wandern in die Details. Ohne passendes „Aus“ steht dort „Noch kein Vergleich: ‚Aus‘ am selben Ort fehlt“ und ein Knopf, der genau diese Messung startet.
2. **Keine Ampel auf absolute Pegel in Stufe A.** Der Entwurf in `UX-CONCEPT.md` (grün < 35, gelb < 45 …) wäre in Stefans heutigem Zustand dauerhaft grau, also wirkungslos, und in Stufe B eine Scheingenauigkeit. Farbe kodiert stattdessen die **Hörbarkeit der Differenz** (nicht wahrnehmbar / wahrnehmbar ≥ 3 / deutlich ≥ 5 / dominant ≥ 10 dB; diese Stufen sind implementiert und als Faustregel gekennzeichnet). Absolute Farbschwellen erst in Stufe C und dann gegen einen selbst gesetzten Zielwert.
3. **Unsicherheit als Wort, nicht als Formel.** „belastbar“ / „innerhalb der Streuung“ / „zu wenige Wiederholungen“ gibt es schon; s und n bleiben eine Ebene tiefer.
4. **„An der Messgrenze“ ist ein Ergebnis.** „≤ X“ wird als „leiser als das Handy messen kann“ formuliert. Für den Bericht ist das eine brauchbare Aussage („Stufe Reduziert im Schlafzimmer nicht von ‚Aus‘ unterscheidbar“).
5. **Gerätevertrauen ist ein eigener, sichtbarer Zustand** („Messkette geprüft: Ruhemessung ✓, Linearität offen, Rauschunterdrückung ungeklärt“). Solange die Linearität offen ist, trägt jeder Bericht den Satz „Differenzen über 10 dB sind auf diesem Gerät nicht überprüft“. Ob eine HAL-Rauschunterdrückung stationäres Rauschen dämpft, würde sogar Stufe A verfälschen; deshalb ist der Rest von T11 Voraussetzung für die Weitergabe von Berichten, nicht für das Messen.
6. **Grenzwerte nennt die App nicht als Tatsache.** Siehe 5.6.
7. **Kein Audio.** Es werden nur Pegel und Spektren gespeichert. Das steht so im Berechtigungstext und bleibt so.

## 3. Nutzerreisen

| # | Reise | Auslöser | Wunsch-Zeitaufwand | Heute |
|---|---|---|---|---|
| R1 | Spontan „Zu laut“ | nachts im Bett, genervt | ≤ 3 s, ein Tipp, ohne Lesen | Ein Tipp auf Home speichert sofort (Zeit, HA-Zustand falls eingerichtet). Kein Pegel, kleiner Knopf, Rückmeldung nur als Toast |
| R2 | Messreihe an einem Ort | ruhiger Abend, Stativ | ca. 25 min je Ort, davon < 2 min Bedienung | Jede Messung einzeln: Home → Vorbereiten → Start → Ergebnis → Speichern, 15-mal. Reihenfolge und Wartezeit stehen nur in der Hilfe |
| R3 | Auswerten und Bericht | am Schreibtisch, vor Termin | 2 min bis zum teilbaren Dokument | Vergleichs-Screen vorhanden und fachlich gut; Export nur als CSV/JSON aller Daten, kein lesbarer Bericht |
| R4 | Nachtbeobachtung | „Wann genau wird es laut?“ | 1 min Start am Abend, 2 min Lesen am Morgen | Nicht möglich (Dauer 30–300 s) |
| R5 | Einrichten und Vertrauen herstellen | einmalig | 15 min, geführt | Ruhemessung und Kalibrierung vorhanden, aber als Linkliste; kein Überblick, was noch fehlt |

**R1 – „Zu laut“ (Soll).** Sperrbildschirm oder App öffnen → eine große Fläche → Vibration als Bestätigung (Augen dürfen zu bleiben) → fertig. Die App fragt nichts. Optional (Einstellung, Empfehlung: an) läuft direkt danach eine **Kurzmessung von 30 s** ohne Countdown, die an der Markierung hängt und als „Spontanmessung“ nie in den Stufenvergleich eingeht (Position unkontrolliert). Am nächsten Tag zeigt die App „2 Markierungen ohne Details“ und lässt Ort und Bewertung mit zwei Tipps ergänzen.

**R2 – Messreihe (Soll).** Ort wählen, Position notieren (`positionNote` existiert im Modell, hat aber kein Eingabefeld) → die App führt durch Aus → Reduziert → Normal → Party → Aus, je 3 Wiederholungen. Pro Schritt: „Stufe auf Normal stellen“ → Wartezeit 2 min läuft sichtbar ab (bei eingerichtetem HA erkennt die App den Wechsel über `haLevelLastChanged` selbst) → drei Messungen laufen automatisch hintereinander → gültige Messungen werden ohne Rückfrage gespeichert, abgelehnte automatisch wiederholt. Stefan tippt nur beim Stufenwechsel. Am Ende steht das Ergebnis der Reihe als ein Satz je Stufe. Empfohlene Dauer je Messung in der Reihe: 60 s (15 Messungen plus 4 Wartezeiten ≈ 25 min; bei 120 s wären es ≈ 40 min). Ob 60 s für stabile Tieftonbänder reichen, zeigt das vorhandene `UNSTABLE`-Flag und die Streuung; **[zu prüfen]** an der ersten echten Reihe.

**R3 – Auswerten und Bericht (Soll).** Tab „Auswerten“ öffnet mit der Matrix Ort × Stufe (ΔL, Hörbarkeit, belastbar). Tipp auf eine Zelle zeigt Einzelmessungen und Spektrum. „Bericht erstellen“ → Orte und Zeitraum wählen → PDF mit einer Seite Kernaussagen, einer Seite Methode und Grenzen → Teilen oder in Downloads speichern (beide Wege gibt es für CSV/JSON schon; das Share-Sheet ist auf dem Defy durch Wachwerk blockiert, also ist „In Downloads“ der Hauptweg).

**R4 – Nachtbeobachtung (Soll).** Abends: Handy ans Ladegerät an die Schlafposition, „Nacht starten“. Die App speichert je Minute LAeq, L95 und LAFmax und, falls HA eingerichtet ist, die Stufe; kein Audio. Morgens: eine Zeitachse mit Stufenwechseln, lautesten Abschnitten und den „Zu laut“-Markierungen dieser Nacht. Ehrlich bleibt: Absolutwerte liegen nachts an der Messgrenze, der Wert der Nacht liegt im **Zeitmuster** („um 02:00 schaltet der Zeitplan auf Normal, 4 Minuten später markiert“).

**R5 – Einrichten (Soll).** Eine Checkliste „Messkette“ unter „Mehr“ mit vier Punkten und jeweils einem Knopf: Ruhemessung (nachts, 2 min), Linearitätstest (T11-Rest), Kalibrierung (optional), Home Assistant (optional, nur mit Stefans Ja). Die Startseite zeigt den nächsten offenen Punkt als dezente Zeile.

## 4. Informationsarchitektur

### 4.1 Objekte heute (Room v2, `data/Entities.kt`)

| Objekt | Inhalt | Anmerkung |
|---|---|---|
| `Place` | Name, Reihenfolge, builtIn | Vorgaben: Gerät, Zuluft-Ventil, Abluft-Ventil, Schlafzimmer. „Gerät“ meint das Lüftungsgerät |
| `Measurement` | Ort, Stufe, Kennwerte in dBFS, Offset, Spektrum, Flags, HA-Zustand Start/Ende, `purpose` (NORMAL/FLOOR/CALIBRATION), Status DRAFT/SAVED | `note` und `positionNote` existieren, sind aber in keinem Screen eingebbar |
| `LoudMark` | Zeit, optional Ort, Bewertung 1–5, Notiz, HA-Zustand | kein Pegel, keine Verbindung zu einer Messung |
| `Calibration`, `SystemFloor` | je (Quelle, Rate, Encoding) | fachlich richtig, gerätebezogen |
| Stufe | Enum `NoiseLevel` (Aus/Reduziert/Normal/Party) | fest, passt zur Anlage |

Es gibt keine Liste aller Messungen: Home zeigt die letzten 5 gespeicherten, der Vergleich nur Gruppen. Ältere Einzelmessungen sind in der App nicht mehr erreichbar (nur im Export).

### 4.2 Zielbild

```
Ort ──< Messreihe ──< Messung >── Stufe
 │         │             │
 │         └ Position, Bemerkung, Anlagenstand (über die Zeit)
 ├──< Markierung ── (0..1) Spontanmessung
 └──< Nacht ──< Minutenwert
Änderung (Datum, Text) ── teilt die Zeit in „vorher / nachher“
Bericht = Abfrage über Orte + Zeitraum (wird nicht gespeichert, nur erzeugt)
Messkette = Ruhemessung + Kalibrierung + Geräteprüfung (je Quelle/Rate/Encoding)
```

### 4.3 Was im Datenmodell fehlt

| Lücke | Vorschlag | Schema |
|---|---|---|
| Zusammengehörige Messungen einer Sitzung | Tabelle `series` (id, placeId, startedAt, positionNote, note); `measurement.seriesId` nullable | v3 |
| Spontanmessung von Vergleichsmessung trennen | `MeasurementPurpose.SPOT`; Vergleich nimmt nur `NORMAL` | v3 (Enum als Text, keine Spaltenänderung) |
| Markierung mit Pegel | `loud_mark.measurementId` nullable | v3 |
| Vorher/Nachher | Tabelle `change` (id, at, text). Zuordnung rein über die Zeit, kein Fremdschlüssel | v3 |
| Nachtverlauf | Tabellen `night` (id, placeId, startedAt, endedAt, Format, Flags) und `night_sample` (nightId, at, laeq, l95, lafmax, haLevel) | v4 |
| Zielwert | Einstellung (Zahl in dB(A) plus Quellenangabe als Freitext), kein Schema | – |
| Geräteprüfung (Linearität, NS) | Einstellung/kleine Tabelle mit Datum und Ergebnis | v3 oder DataStore |
| Soundteppich im Ergebnis | bewusst **nicht** speichern (hoher Platzbedarf, geringer Belegwert); das gemittelte Terzspektrum reicht | – |

Empfehlung: v3 bündelt `series`, `seriesId`, `measurementId` an der Markierung und `change` in **einer** Migration, damit das Defy nur einmal migriert werden muss (Migration v1→v2 war dort bereits ein eigener Prüfaufwand).

### 4.4 Navigation
Drei Ziele, wie in `UX-CONCEPT.md`, aber anders geschnitten: **Messen · Auswerten · Mehr**.

| Tab | Inhalt | Unterschied zum UX-Entwurf |
|---|---|---|
| **Messen** | „Zu laut“ (größte Fläche), „Messreihe fortsetzen/starten“, Einzelmessung, Zeile „nächster Schritt“ | Statuskarte zeigt nicht die letzte Messung mit Ampel, sondern den **Stand der Beweisführung** (z. B. „Schlafzimmer vollständig · Zuluft-Ventil: Party fehlt“) |
| **Auswerten** | Matrix Ort × Stufe als Einstieg; Umschalter „Verlauf“ (Zeitachse aus Messungen, Markierungen, Änderungen, Nächten); „Bericht erstellen“ | Im UX-Entwurf ist der Verlauf der Einstieg und der Vergleich ein Umschalter. Die Leitfrage wird aber von der Matrix beantwortet, nicht von der Liste |
| **Mehr** | Messkette (Checkliste), Orte, Einstellungen, Home Assistant, Daten (Export CSV/JSON), Hilfe | Kalibrierung wird Teil der Checkliste statt eigener Link |

## 5. Fehlende Funktionen mit hohem Nutzen

| # | Funktion | Nutzen | Aufwand | Risiko |
|---|---|---|---|---|
| F1 | **Geführte Messreihe** (R2) mit automatischer Wiederholung, Wartezeit, Auto-Speichern | sehr hoch: macht n ≥ 3 und „Aus davor und danach“ zum Normalfall; spart ca. 60 Tipps je Ort | M | Controller kennt nur Einzelmessungen; Ablaufsteuerung gehört über den Controller, nicht hinein. Auto-Speichern ändert die DRAFT-Semantik (nur innerhalb einer Reihe) |
| F2 | **Bericht als PDF** (R3) | sehr hoch: einziger Weg zu Dritten | M | Layout per `android.graphics.pdf.PdfDocument` (Framework, keine neue Abhängigkeit) ist Handarbeit; Formulierungen müssen die Aussagestufe einhalten |
| F3 | **Stand der Beweisführung** auf Home (Abdeckung Ort × Stufe, nächster Schritt) | hoch: beantwortet „was fehlt noch?“ | S | gering, rechnet auf `CompareModel.rows` |
| F4 | **Änderungen / vorher–nachher** | hoch für den Dialog mit der Firma („nach Einstellung 4 dB leiser“) | S | Zuordnung über Zeit ist einfach; Vergleich braucht einen Zeitraumfilter |
| F5 | **„Zu laut“ mit Kurzmessung** und Vibration | hoch: verbindet Empfinden und Pegel | M | Mikrofon-Dienst darf nur aus dem Vordergrund starten (Plan H6): aus App ja, aus Kachel/Widget nein. Position unkontrolliert, deshalb strikt getrennt halten |
| F6 | **Verlauf** aller Messungen und Markierungen mit Filter | mittel: heute sind alte Messungen in der App unerreichbar | S | gering (`observeFiltered` existiert im DAO) |
| F7 | **Nachtbeobachtung** (R4) | mittel bis hoch für die Frage „wann“ | L | Akku, Doze, Wachwerk auf dem Defy; Wake-Lock über Stunden; Werte an der Messgrenze; mögliche HAL-Rauschunterdrückung wirkt über Stunden stärker. Erst nach geklärter Messkette |
| F8 | **Zielwert als Orientierung** (5.6) | mittel, nur in Stufe C sinnvoll | S | Gefahr falscher Sicherheit; nur mit Quellenangabe und Disclaimer |
| F9 | **Messkette-Checkliste** inkl. Linearitätstest in der App (drei Pegelstufen, die Stefan am Lautsprecher einstellt) | mittel: macht die Voraussetzung für F2 sichtbar | S–M | braucht externe Schallquelle; der Diagnose-Screen liefert bisher nur 1-s-Pegel ins Log, die Auswertung fehlt |
| F10 | **Schnellzugriff „Zu laut“** als Schnelleinstellungs-Kachel | mittel | S | Verhalten auf dem Sperrbildschirm und unter Wachwerk **[zu prüfen]**; ohne Kurzmessung (siehe F5) |
| F11 | Notiz- und Positionsfeld an Messung und Reihe | niedrig, aber fast gratis (Felder existieren) | S | keins |

Bewusst **nicht** empfohlen: Audiomitschnitte (Datenschutz, Speicher, Mitbewohner), Cloud-Sync, mehrere Geräte, Schalten der Lüftungsstufe aus der App (wäre ein schreibender HA-Zugriff; nur nach ausdrücklicher Freigabe überhaupt zu diskutieren).

### 5.6 Grenzwert-Bezug
Empfehlung: Die App kennt **keine eingebauten Grenzwerte**. Sie bietet einen frei setzbaren **Zielwert** mit Pflichtfeld „Quelle“ (z. B. Datenblatt der Anlage, Planungsunterlage, Vertrag). Er wird nur in Aussagestufe C als Linie gezeigt, mit dem Text „Orientierung, kein Nachweis“.

Welche Regel für Stefans Fall einschlägig ist, hängt davon ab, ob die Anlage zur eigenen Wohnung gehört oder eine gemeinsame Anlage des Hauses ist. Kandidaten für eine getrennte Recherche, hier ausdrücklich ohne Zahlen: DIN 4109-1 (Geräusche gebäudetechnischer Anlagen in schutzbedürftigen Räumen), VDI 4100, DIN 1946-6 (Wohnungslüftung), die Herstellerangabe zum Schallpegel der Anlage; TA Lärm gilt für Anlagen im Sinne des Immissionsschutzrechts und ist für eine Wohnungslüftung vermutlich nicht einschlägig. Alles **[zu prüfen]** an Primärquellen. Der vorhandene Hilfetext („oft etwa 25 dB(A) genannt, vor Verwendung prüfen“) bleibt bis dahin die einzige Zahl in der App. Wichtig für die Erwartung: Normwerte dieser Größenordnung liegen unter der Messgrenze des Handys; ein Handy kann eine Einhaltung nie zeigen, höchstens eine deutliche Überschreitung plausibel machen.

## 6. Interaktions- und Designprinzipien

1. **Ein Tipp für das Dringende.** „Zu laut“ ist die größte Fläche, fragt nichts, bestätigt haptisch. Alles Weitere ist nachträglich.
2. **Die App führt, der Nutzer bestätigt.** In der Messreihe ist der Normalfall „nichts tun“. Rückfragen nur bei echten Entscheidungen (Stufe gewechselt? Reihe abbrechen?).
3. **Erst die Aussage, dann die Zahl, dann die Technik.** Satz („deutlich lauter als Aus“) → ΔL → LAeq, s, n → Quelle, Format, Flags. Fachwörter (LAeq, L95, Fast) erst ab der dritten Ebene.
4. **Jede Zahl trägt ihre Aussagestufe** (Vergleich / grob / abgeglichen) und nie eine Nachkommastelle mehr, als sie verdient (Differenzen auf ganze dB, Details auf 0,1).
5. **Nachtbetrieb.** Dunkles Theme folgt dem System (ist umgesetzt, `ui/theme/Theme.kt`); zusätzlich eine Nachtansicht für „Zu laut“ und die Nachtbeobachtung: fast schwarzer Hintergrund, gedimmte Schrift, keine Toasts, kein Ton. Während einer Messung bleibt der Bildschirm an (umgesetzt); in der Nachtbeobachtung darf er ausgehen.
6. **Barrierefreiheit.** Farbe nie allein (Hörbarkeit immer als Wort plus Symbol), Touchflächen ≥ 48 dp, Hauptaktionen ≥ 64 dp, Schriftgrößen-Skalierung ohne abgeschnittene Zahlen, Diagramme mit Textalternative (Beschreibungen für Spektrum und Vergleich existieren bereits), Quer- und Hochformat.
7. **Nichts geht verloren.** Messungen werden vor der Anzeige gesichert (DRAFT, umgesetzt). In der Messreihe überlebt der Fortschritt einen Prozesstod; eine angefangene Reihe ist auf Home als „fortsetzen“ sichtbar.
8. **Datenschutz: alles lokal.** Kein Audio, keine Cloud, kein Konto, keine Analyse-Dienste. Netzwerk nur zu einem selbst eingetragenen Home Assistant im lokalen Netz (UrlGuard), Standard aus. Daten verlassen das Gerät nur durch eine ausdrückliche Export- oder Berichtsaktion. Backups sind abgeschaltet; der Export ist die Sicherung, darauf weist die App nach einer abgeschlossenen Reihe hin.
9. **Home Assistant ist Komfort, nie Voraussetzung.** Jede Reise funktioniert mit von Hand gewählter Stufe. HA erspart den Tipp beim Stufenwechsel und liefert in der Nacht die Stufe mit.
10. **Sprache.** Deutsch, kurze Sätze, keine Schuldzuweisung im Bericht („gemessen wurde …“, nicht „die Anlage ist mangelhaft“).

## 7. Roadmap

Jede Stufe ist einzeln auslieferbar (eigener Release, auf dem Defy per Screenshot geprüft). K0 ist Voraussetzung für die Weitergabe von Berichten, nicht für K1–K3.

| Stufe | Inhalt | Schema | Aufwand |
|---|---|---|---|
| **K0 Messkette** | Rest T11 (Linearität in drei Pegelstufen, zweiter Drift-Lauf), Nacht-Ruhemessung. Braucht Stefan und eine Schallquelle; kaum Code | – | ½ Tag mit Stefan |
| **K1 Klare Startseite** | U1 und U2 mit den Änderungen unten; „Zu laut“ groß mit Vibration; Differenz als Schlagzeile im Ergebnis; Notiz-/Positionsfeld (F11); Verlauf als einfache Liste (F6) | – | ca. 2 Tage |
| **K2 Messreihe** | F1, F3; Navigationsleiste Messen · Auswerten · Mehr; Vorbereiten als Bottom Sheet (U3) | v3 | ca. 3 Tage |
| **K3 Auswerten und Bericht** | Matrix als Einstieg, F2 (PDF), F4 (Änderungen), Messkette-Checkliste (F9), Zielwert (F8) | (v3) | ca. 3 Tage |
| **K4 Spontan** | F5 (Kurzmessung an der Markierung), F10 (Kachel), Nachtansicht | (v3) | ca. 2 Tage |
| **K5 Nacht** | F7 | v4 | ca. 4 Tage, hohes Geräterisiko |
| **K6 Home Assistant** | T24, nur nach ausdrücklichem Ja | – | offen |

### 7.1 Verhältnis zu U1–U5 aus `UX-CONCEPT.md`

| UI-Stufe | Bleibt | Ändert sich | Landet in |
|---|---|---|---|
| **U1** Home, „Mehr“, Theme | Große „Zu laut“-Fläche, Wiederholen-Chip, Linkliste weg, Akzentfarbe, dunkles Theme | Statuskarte zeigt den Stand der Beweisführung statt „38 dB(A) ● ruhig“ (ab K2; in K1 die letzte Differenz zu „Aus“). Ort „Gerät“ wird **nicht** zu „Ohne Ort“: es ist das Lüftungsgerät, besser umbenennen in „Lüftungsgerät“ | K1 |
| **U2** Messscreen | Kontextzeile statt doppeltem Titel, ein Fortschrittsbalken, Mini-Pegelverlauf, Soundteppich mit Skala | Keine Pegelfarbe nach absoluten Schwellen (2.3). Große Zahl: in Stufe A neutral mit Kennzeichen „Vergleichswert“; ganze dB | K1 |
| **U3** Bottom Sheet, Dauer-Presets | Sheet, Presets 30/60/120 s | Erster Eintrag im Sheet ist „Messreihe“ (empfohlen), Einzelmessung der zweite Weg; HA-Hinweis nur als Icon bleibt | K2 |
| **U4** Navigationsleiste, Verlauf | Leiste mit drei Zielen, Markierungen in der Zeitachse | Tab heißt „Auswerten“, Einstieg ist die Matrix, Verlauf ist der Umschalter (im Entwurf umgekehrt) | K2/K3 |
| **U5** Ergebnis mit Kernaussage | Ein Satz oben, Kacheln, Spektrum, Tonhinweis | Der Satz ist die Differenz zu „Aus“, nicht „Nachtgrenze um 8 dB überschritten“ (Grenzwertaussage nur in Stufe C gegen Zielwert). In der Messreihe entfällt der Ergebnis-Screen je Messung zugunsten einer Reihen-Zusammenfassung | K1 (einzeln), K2 (Reihe) |

Unverändert bleiben DSP, Audio-Pipeline, Vergleichsstatistik, Export CSV/JSON und die Sicherheitsregeln aus R2. Neu gegenüber dem UX-Entwurf ist, dass K2–K5 das Datenmodell erweitern; die Aussage „Messung, DSP, Datenbank und Export bleiben unverändert“ gilt nur für K1.

## 7a. Beschlossen am 2026-12-20 (Stefan) und vertieft in D1/D2

- **Home Assistant:** nur als spätere Option (K6), jetzt nichts anbinden, in HA nichts anlegen.
- **Bericht:** erst zum Anschauen, aber von Anfang an so gebaut, dass er weitergegeben werden kann (D2 §3). Bis die Messkette geprüft ist, trägt jede Seite „VORLÄUFIG“.
- **Relativ und absolut:** beides. ΔL wird immer auf Rohwerten gerechnet, der Absolutwert ist eine zweite Zahl mit Aussagestufe, berechnet und nicht gespeichert (D1 §A).
- **Reihenfolge:** K1 → K2 → K3 → K3b → K4 → K5 → K6, K0 läuft parallel (D2 §1).
- **Messreihe:** Aus → Reduziert → Normal → Party → Aus, je 3 × 60 s, für Berichte eine zweite Reihe an einem anderen Tag in umgekehrter Folge (D1 §B).
- **„Zu laut“:** speichert sofort, misst optional 30 s mit; Start nur aus sichtbarer Activity, Standardort „Schlafzimmer“ (D2 §2).

**Schema v3 (eine Migration, K2):** D2 §4 (`series`, `change`, Spalten an `measurement`/`loud_mark`, Zweck `SPOT`) plus die Kalibrierungserweiterung aus D1 §A (Referenzgerät, Signal, Streuung, Unsicherheit, Gültigkeitsbereich, OS-Build). Beides gehört in dieselbe Migration, damit das Defy nur einmal migriert wird.

**Bekannte Stolpersteine für K2:** `CompareModel` muss auf `purpose == NORMAL` filtern und ΔL auf Rohwerten rechnen (statt Offsets zu mischen). Der Countdown braucht für die Kurzmessung eine Ausnahme vom 5-s-Minimum.

**Vor jeder Weitergabe:** Messkettenprüfung (D1 §C, ca. 20 min, Rest von T11).

## 8. Offene Fragen an Stefan

| # | Frage | Empfehlung |
|---|---|---|
| 1 | Wer soll den Bericht lesen, und gehört die Anlage zur eigenen Wohnung oder zum Haus? | **Bericht für die Lüftungsfirma bzw. den Handwerker auslegen** (technisch, sachlich, Differenzen). Die Antwort entscheidet auch, welche Norm bzw. welcher Vertragswert in 5.6 recherchiert wird |
| 2 | Reichen Differenzen (Stufe A), oder braucht es absolute Werte? | **Mit A starten; für ein Wochenende ein Klasse-2-Gerät leihen**, sobald die Messreihe (K2) steht. Damit sind Kalibrierung, Linearität und Ruhepegel in einem Zug erledigt (Stufe C) |
| 3 | Reihenfolge: zuerst Messreihe und Bericht (K2/K3) oder zuerst Spontan/Nacht (K4/K5)? | **K1 → K2 → K3**, weil nur das die Leitfrage beantwortet; K4 danach, K5 nur wenn die Frage „wann“ dann noch offen ist |
| 4 | Messreihe mit 3 × 60 s je Stufe (ca. 25 min je Ort) oder 3 × 120 s (ca. 40 min)? | **3 × 60 s**, an der ersten Reihe prüfen, ob Streuung und `UNSTABLE` unauffällig sind |
| 5 | Soll „Zu laut“ automatisch 30 s mitmessen (Handy liegt dann am Bett, Bildschirm bleibt kurz an)? | **Ja, abschaltbar**, als Spontanmessung getrennt vom Vergleich; weiterhin kein Audio |
| 6 | Home Assistant lesend anbinden (Token eines Nicht-Admin-Nutzers, kein echter Nur-Lese-Zugang)? | **Jetzt nicht.** Erst vor K5 entscheiden; dort bringt die automatisch mitgeschriebene Stufe den größten Gewinn. Bis dahin wird nichts in HA angelegt |
