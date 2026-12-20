# D1 – Messmethodik: relative und absolute Werte, Wiederholungen, Freigabe für Berichte

Stand 2026-12-20, Entscheidungspapier (Entwurf zur Abstimmung, nichts umgesetzt). Grundlage: `docs/APP-CONCEPT.md`, `docs/ANALYSIS-AND-PLAN.md` (2.4, C12, T11), `docs/device-defy.md`, Code Stand `af34ea3`.
Zahlen ohne Quelle sind eigene Rechnungen aus Repo-Daten oder ausdrücklich als **Vorschlag** bzw. **[zu prüfen]** markiert. Normwerte werden nicht genannt.

## 0. Kernentscheidungen

1. **Zwei getrennte Zahlen, zwei getrennte Rechenwege.** Die Differenz ΔL wird immer aus Rohwerten (`laeqDbfs`) gerechnet und hängt nie von einer Kalibrierung ab. Der absolute Pegel ist Rohwert plus Offset und trägt Aussagestufe und Unsicherheit der Kalibrierung.
2. **Absolut belastbar nur über ein Klasse-2-Gerät**, am besten doppelt genutzt: als Kalibrierreferenz und als direkte Kontrollmessung an den echten Messpunkten.
3. **Messreihe: Aus → Reduziert → Normal → Party → Aus, je 3 × 60 s.** Für einen Bericht an Dritte zwei Reihen je Ort an verschiedenen Tagen, die zweite in umgekehrter Stufenfolge.
4. **Unsicherheit als ±-Angabe mit Mindestwert**, nicht als „95 %“. Drei Wiederholungen direkt hintereinander sind keine unabhängigen Messungen.
5. **Keine Weitergabe eines Berichts vor bestandener Messkettenprüfung** (Abschnitt C). Zufällige Streuung sieht man in den Daten, eine Rauschunterdrückung oder Nichtlinearität nicht.

## A. Relative und absolute Werte ohne Täuschung

### A.1 Befund am Code

| Punkt | Ist-Stand | Bewertung |
|---|---|---|
| Rohwert und Offset getrennt | `Measurement.laeqDbfs`, `calibrationOffsetDb`, `calibrationId` (Offset wird beim Messen eingefroren, `MeasurementController`) | gut, Nachkalibrieren bleibt möglich |
| Kalibrierdatensatz | `Calibration(audioSource, sampleRate, encoding, offsetDb, method, reference, at, active)` | es fehlen Referenzgerät, Signal, Streuung, Unsicherheit, Gültigkeit |
| Kalibrierablauf | eine Messung von 30 s (`CALIBRATION_DURATION_S`), ein Referenzwert, erlaubter Bereich 30–120 dB(A) (`REFERENCE_RANGE_DBA`) | ein Einzelwert ohne Streuung; der Bereich lässt Kalibrieren im leisen Bereich zu, obwohl der Hilfetext 55–70 dB(A) verlangt |
| Vergleich | `CompareModel.level()` = Rohwert + Offset; Gruppen getrennt nach „kalibriert ja/nein“ | Messungen mit verschiedenen Offsets (Referenz-App, später Klasse 2) landen in derselben Gruppe und würden gemittelt; unkalibrierte und kalibrierte Messungen desselben Orts werden getrennt, n halbiert sich |
| Belastbarkeit | `isRobust`: \|ΔL\| ≥ 2·sqrt(s1²/n1 + s2²/n2), Kommentar „≈ 95 %“ | bei n = 3 ist der Faktor 2 zu optimistisch (siehe B.5) |
| Export | Messung enthält `calibrationId`, aber soweit geprüft nicht die Tabelle `calibration` | Methode und Referenz sind im Export nicht nachvollziehbar |

### A.2 Empfehlung: Differenz und Absolutwert entkoppeln

- **ΔL = L̄(Stufe) − L̄(Aus) auf `laeqDbfs`**, über alle Messungen mit demselben Formatschlüssel (Quelle, Rate, Encoding), unabhängig vom Kalibrierstatus. Ein konstanter Offset fällt in der Differenz heraus; die Kalibrierung kann ΔL weder verbessern noch verschlechtern. Damit bleibt die Schlagzeile stabil, auch wenn später kalibriert wird.
- **Absolutwert = L̄(dBFS) + Offset der gewählten Kalibrierung**, als zweite, nachrangige Zahl mit Kennzeichen der Aussagestufe.
- **Nachträgliches Kalibrieren ausdrücklich erlauben:** Die Empfindlichkeit ist eine Geräteeigenschaft. Eine spätere Klasse-2-Kalibrierung darf auf frühere Messungen mit gleichem Formatschlüssel und gleichem Betriebssystem-Build angewendet werden, gekennzeichnet als „nachträglich kalibriert (Kalibrierung vom …)“. Der eingefrorene Offset bleibt als Historie erhalten. Für Stefan heißt das: jetzt messen, später leihen, alte Reihen werden absolut.
- **Lüftungsanteil allein** (`backgroundCorrection`, energetischer Abzug) nur als Detailwert in Stufe B/C. Schlagzeile bleibt der direkte Unterschied, denn er ist das, was man hört, und er braucht keine Korrekturrechnung.

### A.3 Kalibrierwege und ehrliche Unsicherheit

Die Spannen sind **Einschätzungen des Beraters, keine Norm- oder Datenblattwerte**; sie gelten für A-bewertetes Breitbandrauschen im kalibrierten Pegelbereich.

| Weg | Realistisch? | Was man angeben kann | Aussagestufe |
|---|---|---|---|
| Geliehenes Klasse-2-Gerät, nebeneinander bei Rosa Rauschen 55–70 dB(A) | ja, empfohlen | Offset aus ≥ 3 Läufen mit Umsetzen; Unsicherheit = Gerätetoleranz laut Datenblatt **[zu prüfen]** plus Streuung der Offsets plus Positionsfehler. Vorschlag für die Anzeige: „± 3 dB“ im kalibrierten Bereich, darunter „extrapoliert“ | C |
| Zweites Handy oder Referenz-App | ja, aber schwach | Die Referenz ist selbst unkalibriert (Plan H11). Keine belegbare Zahl; als Größenordnung „± 5 bis ± 10 dB“ nennen oder besser gar keine Zahl, nur „grob“ | B |
| Pegelkalibrator (94 dB) | nein | passt mechanisch nicht auf die Mikrofonöffnung eines Handys (Plan H11, verworfen) | – |
| Rosa-Rausch-Quelle „mit bekanntem Pegel“ | kein eigener Weg | Der Pegel am Messpunkt ist nur bekannt, wenn ihn ein Referenzgerät gemessen hat. Lautsprecherdaten ergeben im Wohnraum keinen Schalldruck. Nutzen: **Kontrollquelle** (gleiche Datei, gleiche Lautstärke, gleiche Position), um später zu prüfen, ob sich die Empfindlichkeit geändert hat, z. B. nach einem Systemupdate | hält B/C aktuell, erzeugt keine |

Drei Grenzen gelten für jeden Weg und gehören in den Bericht:
1. **Pegelbereich.** Kalibriert wird bei 55–70 dB(A), gemessen wird viel leiser. Der Offset ist nach unten nur so gut wie die Linearität (Abschnitt C). Unterhalb des linearitätsgeprüften Bereichs ist der Absolutwert extrapoliert.
2. **Eigenrauschen.** Nahe am Systemgrundpegel ist der Absolutwert eine Obergrenze („≤“, `NEAR_FLOOR`). Auch Klasse-2-Geräte haben eine Messbereichsuntergrenze; Datenblatt des Leihgeräts lesen **[zu prüfen]**. Liegt die Schlafzimmer-Nacht darunter, liefert auch das Leihgerät dort keinen Wert.
3. **Spektrum.** Ein einzelner Breitband-Offset gilt für Geräusche mit ähnlichem Spektrum wie das Kalibriersignal. Lüftungslärm ist tieffrequent, Handy-Mikrofone fallen unter 100 Hz ab (Plan E5). Bandpegel werden deshalb nie als absolut ausgewiesen, außer das Referenzgerät liefert Terzpegel.

**Zusätzliche Empfehlung für das Leihwochenende:** Mit dem Klasse-2-Gerät an jedem Ort jede Stufe einmal direkt messen und als „Referenzmessung“ notieren. Das sind die besten Absolutwerte, die Stefan bekommen kann, und zugleich Kontrollpunkte dafür, ob Handy plus Offset im echten Pegelbereich stimmt. Abweichung an den Kontrollpunkten = ehrlichste Unsicherheitsangabe für Stufe C.

### A.4 Kalibrierergebnis speichern und ausweisen

Erweiterung von `Calibration` (Schema v3, zusammen mit den Änderungen aus dem Produktkonzept):

| Feld | Zweck |
|---|---|
| `offsetDb`, `method`, `reference`, `at`, Formatschlüssel | vorhanden |
| `referenceDevice` (Text: Hersteller, Typ, Seriennummer, Klasse, Datum der letzten Prüfung laut Verleiher) | Nachvollziehbarkeit für Dritte |
| `signal` (z. B. „Rosa Rauschen, Lautsprecher, 1 m“) und `positionNote` | Gültigkeit des Breitband-Offsets |
| `runs`, `offsetSpreadDb` (Streuung der Einzel-Offsets) | Kalibrierung aus ≥ 3 Läufen à 60 s mit Umsetzen statt 1 × 30 s |
| `uncertaintyDb` (angezeigte ±-Angabe, aus Tabelle A.3 und Streuung, nie kleiner als ein Mindestwert je Methode) | eine Zahl für Anzeige und Bericht |
| `validFromDbA`, `validToDbA` (Kalibrierpegel, erweitert um den linearitätsgeprüften Bereich) | „extrapoliert“ automatisch erkennen |
| `osBuild` (Build-Kennung des Geräts), `appVersion` | Systemupdate kann die Signalkette ändern, dann „Kalibrierung prüfen“ |
| `bandOffsetsJson` (optional) | nur wenn die Referenz Terzpegel liefert |
| `controlSourceDbfs` (optional, Pegel der Kontrollquelle direkt nach der Kalibrierung) | spätere Driftprüfung der Empfindlichkeit |

Gültigkeit: Vorschlag 12 Monate oder bis zum nächsten Systemupdate, danach Stufe C nur nach bestandener Kontrollquellen-Prüfung (Abweichung ≤ 1 dB, **Vorschlag**). Der Export muss die Tabelle `calibration` und das Ergebnis der Messkettenprüfung enthalten.

Je Messung wird ausgewiesen: Rohwert, angewendeter Offset, Kalibrier-ID mit Datum und Methode, „eingefroren“ oder „nachträglich“, Aussagestufe zum Zeitpunkt der Anzeige.

### A.5 Die drei Aussagestufen in Daten und Anzeige

Die Stufe wird **berechnet, nicht gespeichert** (sie kann sich durch eine spätere Prüfung ändern, die Rohdaten nicht):

| Stufe | Bedingung (alle müssen gelten) | Anzeige |
|---|---|---|
| A Vergleich | gleiche Position, gleicher Formatschlüssel, „Aus“ in derselben Sitzung | „+6 dB gegenüber Aus (± 1 dB)“, kein absoluter Pegel in der Schlagzeile |
| B grob | Offset vorhanden, aber Methode Referenz-App, oder Klasse 2 ohne Messkettenprüfung, oder Pegel außerhalb `validFrom..validTo` | „ca. 38 dB(A), grob“, ohne Nachkommastelle, ohne ±-Zahl |
| C abgeglichen | Methode Klasse 2, Kalibrierung gültig, Ruhemessung vorhanden, Messkettenprüfung bestanden, Pegel im gültigen Bereich und nicht `NEAR_FLOOR` | „38 dB(A) ± 3 dB (mit Klasse-2-Gerät abgeglichen am …)“ |

Regel: Fällt eine Bedingung weg, fällt der Wert sichtbar auf die niedrigere Stufe zurück. Ein Mittelwert über Messungen verschiedener Stufen bekommt die niedrigste.

## B. Messdauer, Wiederholungen, Auswertung

### B.1 Was die vorhandenen Daten über die Streuung sagen

Einzige Datenquelle im Repo ist der 120-s-Lauf vom 2026-12-19 (`device-defy.md`, 12 Blöcke à 10 s, Rosa Rauschen aus externem Lautsprecher, Abstand etwa 30 cm). Eigene Auswertung dieser 12 Werte:

| Größe | Wert |
|---|---|
| Streuung der 10-s-Blöcke (Stichprobe) | 0,75 dB; ohne den ersten Block 0,60 dB |
| Spannweite | 2,42 dB; ohne den ersten Block 1,8 dB |
| erste gegen zweite 60 s (energetisch) | −40,17 gegen −40,06 dBFS, Unterschied 0,11 dB |
| Streuung von vier 30-s-Mitteln | 0,44 dB |
| Autokorrelation benachbarter Blöcke | etwa −0,08, also kein Trend |
| daraus geschätzte Wiederholstreuung eines 60-s-Leq | etwa 0,3 dB (0,75/√6); für 120 s etwa 0,2 dB |

Einordnung:
- Für **Mittelwerte über 60 s** ist die Drift von 2,42 dB kein Hindernis: die beiden Hälften stimmen auf 0,1 dB überein. Die Verlängerung auf 120 s brächte rechnerisch nur etwa 0,1 dB.
- Die Schwankung ist aber **nicht statistisch erklärbar**. Für stationäres Breitbandrauschen wäre bei 1-s-Werten eine Streuung in der Größenordnung 0,1 dB zu erwarten, gemessen wurden 1,64 dB. Etwas hat sich wirklich geändert: Quelle, Raum (Bewegung bei 30 cm Abstand) oder die Signalverarbeitung im Gerät.
- Der **erste Block ist der lauteste** (−38,6 gegen im Mittel etwa −40,3 dBFS). Ein Absinken nach dem Einsetzen ist das typische Bild einer sich einregelnden Rauschunterdrückung. Das ist ein Indiz, kein Beweis; unbekannt ist, wann die Quelle relativ zum Log gestartet wurde.
- Die Schätzung 0,3 dB ist eine **Untergrenze**: ein Lauf, eine Position, kein Umsetzen, Lautsprecher statt Lüftung, kein schwankender Hintergrund. Echte Wiederholdaten (mehrere Messungen gleicher Stufe am selben Ort) gibt es im Repo nicht; Tests enthalten nur synthetische Signale. **[zu prüfen]** an der ersten echten Reihe.

### B.2 Dauer: 3 × 60 s

Empfehlung **60 s je Messung, 3 Wiederholungen je Stufe**. Begründung: (1) siehe B.1; (2) Tieftonbänder: Das 31,5-Hz-Band ist etwa 7,3 Hz breit (Plan H4), in 60 s ergibt das ein Bandbreite-Zeit-Produkt von etwa 440 und damit eine statistische Unsicherheit des Bandpegels von rund 0,2 dB, also genug; (3) drei kurze Messungen liefern eine Streuung, eine lange nicht; (4) kurze Messungen werden seltener durch Störgeräusche verdorben und lassen sich einzeln verwerfen. Die Abnahme-Checkliste im Plan (3 × 120 s) sollte entsprechend angepasst werden. 120 s nur für Ruhemessung und Messkettenprüfung.

### B.3 Reihenfolge

- **Standardreihe:** Aus (3) → Reduziert (3) → Normal (3) → Party (3) → Aus (3), nach jedem Stufenwechsel 2 min warten (die App kennt die Grenze bereits: `LEVEL_RECENTLY_CHANGED` unter 120 s). Dauer etwa 25 min.
- **Aus-Klammer als Prüfung, nicht als Rechenkorrektur.** Beide Aus-Gruppen werden gemeinsam als Hintergrund verwendet; das macht `CompareModel.backgroundFor` schon (alle „Aus“ innerhalb 60 min). Hat sich der Hintergrund verschoben, wächst die Streuung der Aus-Gruppe und damit die Unsicherheit von selbst. Zusätzlich ein Hinweis, wenn sich die beiden Aus-Mittel um mehr als 1 dB unterscheiden (**Vorschlag**): „Hintergrund hat sich während der Reihe geändert, Reihe wiederholen“. Eine zeitlich interpolierte Korrektur wäre rechnerisch möglich, täuscht aber Genauigkeit vor, solange nur zwei Stützpunkte da sind.
- **Keine Randomisierung innerhalb einer Reihe.** Jeder Stufenwechsel kostet 2 min Wartezeit und einen Gang zur Bedienung; volle Randomisierung verdreifacht die Dauer. Stattdessen: **zweite Reihe an einem anderen Tag in umgekehrter Folge** (Aus → Party → Normal → Reduziert → Aus). Das gleicht einen gleichmäßigen Gang des Hintergrunds aus und liefert die einzige echte Wiederholung.
- Zwischen den drei Wiederholungen das Handy **nicht** bewegen. Zwischen den Reihen neu aufstellen (nach Positionsnotiz), damit die Aufstellstreuung im Ergebnis enthalten ist.

### B.4 Hintergrundbedingung

Die Schwellen im Code (`backgroundCorrection`: unter 3 dB nicht bestimmbar, 3–10 dB energetischer Abzug, über 10 dB vernachlässigbar) bleiben. Ergänzungen:
- Die **Differenz ΔL selbst** ist aussagekräftig, sobald sie größer ist als ihre Unsicherheit U (B.5). Darunter lautet das Ergebnis „nicht von Aus unterscheidbar“; das ist eine vollwertige Aussage für den Bericht.
- Der **Lüftungsanteil allein** wird unter 3 dB Abstand nicht berechnet. Grund: Die Korrektur beträgt bei 3 dB Abstand bereits 3 dB und ändert sich um etwa 1 dB je 1 dB Fehler im Abstand; ab etwa 6 dB Abstand liegt sie bei gut 1 dB und ist unkritisch.
- Liegt „Aus“ am Systemgrundpegel (`NEAR_FLOOR`), ist ΔL eine **Untergrenze** („mindestens“, im Code `Bound.AT_LEAST`). Liegt die Stufe selbst dort, ist kein Unterschied nachweisbar.
- Messbar und hörbar trennen: Ein ΔL von 1,5 dB kann belastbar sein und bleibt trotzdem „kaum wahrnehmbar“ (Hörbarkeitsstufen sind Faustregeln, Plan E8).

### B.5 Differenz mit Unsicherheit

1. **Stufenmittel energetisch** (`energeticMean`, wie implementiert), weil Leq eine Energiegröße ist. Bei Streuungen unter 1 dB unterscheiden sich energetisches und arithmetisches Mittel um höchstens etwa 0,1 dB; die Wahl ist dann praktisch folgenlos.
2. **Streuung s arithmetisch in dB** über die Wiederholungen (`stdDev`, wie implementiert).
3. **Mindeststreuung:** s wird nach unten auf 0,5 dB begrenzt (**Vorschlag**, aus B.1 mit Sicherheitszuschlag). Drei Werte können zufällig fast gleich sein; ohne Untergrenze entstünde eine Scheingenauigkeit.
4. **u(ΔL) = sqrt(s1²/n1 + s2²/n2)**, erweiterte Unsicherheit **U = k·u**. Mit n = 3 je Gruppe ist k = 2 zu klein; der passende t-Faktor liegt bei 4 Freiheitsgraden bei etwa 2,8. Empfehlung: k aus der t-Verteilung nach den wirksamen Freiheitsgraden, U auf 0,5 dB aufrunden, **mindestens 1 dB** bei nur einer Reihe.
5. **„belastbar“** heißt: |ΔL| > U **und** keine Gruppe ist Obergrenze **und** Messkettenprüfung bestanden. Der Kommentar „≈ 95 %“ an `isRobust` sollte entfallen, solange nur eine Sitzung vorliegt.
6. **Mehrere Reihen:** ΔL je Reihe bilden, dann über die Reihen mitteln; die Streuung der Reihen-ΔL ist die ehrlichste Unsicherheit, weil sie Aufstellung und Tagesform enthält. Erst ab zwei Reihen darf im Bericht „wiederholt bestätigt“ stehen.

Satz für Laien (ein Satz, Zahl, Grundlage, Einschränkung):
- eine Reihe: „Am Messpunkt Schlafzimmer ist Stufe Normal 6 dB lauter als Aus (± 1 dB, drei Messungen an einem Abend).“
- zwei Reihen: „… 6 dB lauter als Aus (± 1 dB, an zwei Tagen bestätigt).“
- kein Unterschied: „Stufe Reduziert ist am Messpunkt Schlafzimmer mit diesem Handy nicht von Aus zu unterscheiden (Unterschied kleiner als 1 dB).“

## C. Voraussetzung für die Weitergabe: Messkettenprüfung (Rest T11)

Zu klären sind zwei systematische Fehler, die in keiner Streuung sichtbar werden: (1) dämpft die Signalkette stationäres Rauschen mit der Zeit (Rauschunterdrückung), (2) werden Pegelunterschiede gestaucht oder gedehnt (AGC, Kompression, Expansion). Beides würde ΔL selbst verfälschen, also auch Stufe A.

### C.1 Aufbau

- Lautsprecher mit Kabel an einem einfachen Verstärker oder Abspielgerät, Klangregler und „Loudness“ aus. Keine Bluetooth- oder Smart-Lautsprecher mit eigener Dynamikbearbeitung, sonst prüft man den Lautsprecher.
- Handy auf Stativ, etwa 1 m vor dem Lautsprecher (30 cm ist zu positionsempfindlich), Bildschirm an, entsperrt. Während der Messung bewegt sich niemand im Raum.
- **Die Pegelstufen stecken in der Datei, nicht im Lautstärkeknopf:** drei Rosa-Rausch-Dateien mit 0, −10 und −20 dB digitaler Dämpfung, je 5 min (das Skript `gen.py` aus T11 lag im Scratchpad und muss ggf. neu erzeugt werden). Der Lautstärkeknopf wird einmal eingestellt und dann nicht mehr berührt.
- Lautstärke so wählen, dass die lauteste Stufe nicht übersteuert (`CLIPPED`) und die leiseste noch mindestens 10 dB über dem Raum ohne Quelle liegt. Wenn der Raum es zulässt, eine vierte Stufe mit −30 dB ergänzen: die Lüftung ist leiser als jede Prüfstufe, und Rauschunterdrückung wirkt gerade unten.
- Gemessen wird mit **normalen Messungen der App** an einem eigens angelegten Ort „Messkette-Test“, nicht mit dem Diagnose-Screen. So liegen LAeq, 10-s-Blöcke (`blockLeqJson`) und Terzspektrum im Export vor, ohne Codeänderung.
- Wenn möglich läuft ein zweites Handy mit einer beliebigen Pegel-App daneben mit. Es dient nur zur Unterscheidung „Quelle schwankt“ gegen „Defy schwankt“.

### C.2 Ablauf (etwa 20 min)

| Schritt | Quelle | Messung |
|---|---|---|
| 1 | aus | 60 s (Raumhintergrund) |
| 2 | 0 dB, erst **nach** dem Countdown einschalten | 120 s (Einsetzverhalten sichtbar) |
| 3 | 0 dB, läuft weiter | 120 s |
| 4 | −10 dB | 120 s |
| 5 | −20 dB | 120 s |
| 6 | (−30 dB, optional) | 120 s |
| 7 | 0 dB | 60 s (Wiederholbarkeit) |

Danach „In Downloads speichern“ und die Dateien auswerten.

### C.3 Auswertung

| Prüfung | Rechnung | Bestanden, wenn |
|---|---|---|
| Stabilität | Spannweite der 10-s-Blöcke je Messung (Schritte 3–6) | ≤ 0,5 dB (Kriterium aus T11) |
| Einregeln | Schritt 2: erster voller Block nach dem Einschalten gegen Mittel der letzten 60 s; Schritte 3–6: Block 1 gegen Rest | Unterschied ≤ 0,5 dB, kein gleichgerichtetes Absinken (**Vorschlag**) |
| Linearität | LAeq(Schritt 3) − LAeq(4), LAeq(4) − LAeq(5), ggf. (5) − (6); liegt die leiseste Stufe weniger als 15 dB über Schritt 1, vorher den Hintergrund energetisch abziehen | je 10 ± 1 dB (Kriterium aus T11) |
| Frequenzselektivität | dieselben Differenzen je Terzband von 200 Hz bis 4 kHz | je 10 ± 1,5 dB (**Vorschlag**); einzelne abweichende Bänder deuten auf bandweise Rauschunterdrückung |
| Wiederholbarkeit | LAeq(Schritt 7) − LAeq(Schritt 3) | ≤ 0,5 dB |

Deutung:
- **Alles bestanden:** Messkette für Differenzen freigegeben, im Bericht steht der geprüfte Pegelbereich („Linearität geprüft über 20 dB“). Stufe C zusätzlich möglich, sobald kalibriert.
- **Stabilität nicht bestanden, zweites Handy zeigt dieselbe Schwankung:** Quelle oder Raum, Aufbau verbessern und wiederholen. Zeigt nur das Defy sie, oder sinkt der Pegel nach dem Einsetzen: Rauschunterdrückung wahrscheinlich.
- **Stufen kleiner als 10 dB** (Stauchung) oder **größer** (Dehnung, typisch wenn leises Rauschen stärker unterdrückt wird): ΔL-Werte sind systematisch falsch. Dann keine Weitergabe; Optionen sind ein anderes Handy oder ein externes Messmikrofon (neue Hardware, eigene Entscheidung). Eine rechnerische Korrektur wird nicht empfohlen.
- Ergebnis mit Datum, Build-Kennung und geprüftem Bereich in `docs/device-defy.md` festhalten; in der App als Zustand „Messkette geprüft“ hinterlegen (Produktkonzept F9).

Kostenlose Zusatzprüfung an vorhandenen und künftigen Messungen: über alle gespeicherten Messungen den ersten 10-s-Block mit dem Mittel der übrigen vergleichen. Liegt er systematisch höher, regelt etwas ein. Dann sollten die ersten 10 s statt nur 1 s verworfen werden (`discardSeconds`).

### C.4 Weitere Punkte vor der Weitergabe

- Ruhemessung nachts je Formatschlüssel vorhanden (sonst trägt jede Messung `NO_FLOOR_REFERENCE` und „an der Messgrenze“ ist nicht erkennbar).
- Je Ort mindestens eine vollständige Reihe mit Aus-Klammer; für „wiederholt bestätigt“ zwei.
- Der Bericht nennt Gerät, App-Version, Quelle (`VOICE_RECOGNITION`), Aussagestufe, Datum der Messkettenprüfung, Positionsnotiz und die Grenzen (kein geeichtes Messgerät, tiefe Frequenzen unsicher).
- Vergleich rechnet ΔL auf Rohwerten und mischt keine Offsets (A.1, A.2).

## D. Was die App nie behauptet

Nie, in keiner Aussagestufe:
- dass ein Grenz-, Norm- oder Vertragswert **eingehalten** oder **überschritten** ist; höchstens „liegt über dem selbst eingetragenen Zielwert (Orientierung)“ und nur in Stufe C,
- dass ein Wert „gemessen nach Norm“, „geeicht“, „kalibriert“ (ohne Angabe womit) oder ein „Nachweis“ bzw. „Gutachten“ ist,
- einen absoluten Pegel unterhalb des Systemgrundpegels oder außerhalb des geprüften Bereichs ohne „≤“ bzw. „extrapoliert“,
- eine Ursache oder Schuld („die Anlage ist mangelhaft“, „falsch eingestellt“),
- eine gesundheitliche Wirkung oder eine Aussage über das Empfinden anderer („unzumutbar“, „stört den Schlaf“),
- dass der Unterschied überall im Raum gilt; er gilt am Messpunkt.

Fünf Formulierungsregeln für Anzeigetexte:

1. **Jede Zahl nennt ihren Bezug.** Differenzen immer „gegenüber Aus am selben Messpunkt“, Absolutwerte immer mit Aussagestufe („grob“ oder „mit Klasse-2-Gerät abgeglichen am …“). Eine nackte dB-Zahl gibt es nicht; „dB(A)“ ohne Zusatz nur in Stufe C.
2. **Stellen und Unsicherheit passen zusammen.** Differenzen und Absolutwerte in ganzen dB mit ±-Angabe, Stufe B ohne ±-Zahl und mit „ca.“, Zehntel nur in der Detailansicht. Keine Prozentangaben zur Sicherheit.
3. **Beschreiben, nicht bewerten.** „gemessen wurde“, „liegt 6 dB über“, „nicht unterscheidbar“; keine Wörter wie „zu laut“, „mangelhaft“, „unzulässig“, „in Ordnung“. „Zu laut“ bleibt der Name der persönlichen Markierung und wird im Bericht als Empfinden gekennzeichnet.
4. **Grenzen der Messung sind Teil des Satzes, nicht der Fußnote.** „leiser, als dieses Handy messen kann“, „mindestens 4 dB“, „nur eine Reihe“, „tiefe Töne unter 100 Hz unsicher“ stehen direkt am Wert.
5. **Hörbarkeit ist eine Faustregel und heißt auch so.** „etwa: deutlich wahrnehmbar (Faustregel)“ statt „deutlich hörbar“; nie „doppelt so laut“ als Tatsache, nie aus einem Messwert auf das Empfinden einer bestimmten Person schließen.

## E. Offene Punkte

| Punkt | Wer | Status |
|---|---|---|
| Messkettenprüfung nach C am Defy | Stefan mit Schallquelle | offen, Voraussetzung für Berichte |
| Wiederholstreuung an echter Lüftung, Mindeststreuung 0,5 dB und Mindest-U 1 dB bestätigen | erste Messreihe | **[zu prüfen]** |
| Toleranz und Messbereichsuntergrenze des Leihgeräts | Datenblatt | **[zu prüfen]** |
| Schwellen „Vorschlag“ in B.3, C.3, A.4 | nach erster Prüfung festlegen | offen |
| Enthält der JSON-Export die Kalibriertabelle? | Code (`JsonExporter`) | **[zu prüfen]**, nach Sichtung nein |
| Bewertung des Diagnose-Logs (`leq1s_dbfs`, vermutlich unbewertet) | Code (`BlockMeter`) | **[zu prüfen]**, für C nicht nötig |
