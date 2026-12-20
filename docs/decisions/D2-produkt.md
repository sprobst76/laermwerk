# D2 – Produktentscheidungen: Roadmap, „Zu laut“-Kurzmessung, Bericht, Datenmodell

Stand 2026-12-20, Basis `af34ea3` (v0.1.2, Room v2). Entwurf zur Freigabe durch Stefan, nichts umgesetzt.
Grundlage: `docs/APP-CONCEPT.md` (K0–K6), `docs/UX-CONCEPT.md` (U1–U5), `docs/REVIEW-R2.md`, Code unter `app/src/main/kotlin/de/sprobst/laermwerk`.
Messmethodik (relativ/absolut, Messdauer, Wiederholungen, Wartezeit je Stufe) entscheidet **`docs/decisions/D1-messmethodik.md`**; dieses Papier legt dafür nur Speicherorte und Abläufe fest, keine Zahlen.
Vorgaben: Home Assistant nur als spätere Option (nichts daran ändern); der Bericht dient zum Anschauen **und** zur Weitergabe an Dritte.

Legende Aufwand: **S** ≤ 1 Tag, **M** 2–3 Tage, **L** > 3 Tage. **[zu prüfen]** = nicht am Gerät belegt.

## Am Code geprüfte Fakten, die die Entscheidungen tragen

| # | Befund | Stelle | Folge |
|---|---|---|---|
| C1 | `measurement.placeId` ist `NOT NULL` mit FK `RESTRICT` | `data/Entities.kt` | Eine Messung ohne Ort geht nur per Tabellen-Neubau; vermeiden |
| C2 | `CompareModel.isEligible` prüft `status`, Flags und Pegel, **nicht** `purpose` | `ui/compare/CompareModel.kt:60` | Heute harmlos (FLOOR/CALIBRATION bleiben DRAFT oder werden gelöscht), mit automatisch gespeicherten SPOT-Messungen wäre es ein Fehler |
| C3 | `MeasurementRequest.normalized()` klemmt den Countdown auf 5–30 s | `service/MeasurementState.kt`, `SettingsRepository.kt:48` | Kurzmessung ohne Countdown braucht eine Ausnahme je `purpose` |
| C4 | `MeasurementController.start()` liefert `false`, wenn schon eine Messung aktiv ist; ein Singleton für die ganze App | `service/MeasurementController.kt:106` | Konflikte (Reihe, Einzelmessung, Spontan) müssen **über** dem Controller entschieden werden |
| C5 | Navigation nach `Finished` richtet sich nach `controller.currentRequest.purpose` (NORMAL → Ergebnis, sonst Kalibrierung) | `ui/nav/AppNavHost.kt:159` | SPOT und Messreihe brauchen eigene Zweige, sonst springt die UI in den falschen Screen |
| C6 | Dienst ist `foregroundServiceType="microphone"`, wird aus der sichtbaren Activity gestartet, Wake-Lock nur für Messdauer + 60 s | `AndroidManifest.xml`, `service/MeasurementService.kt` | Grundlage für Kurzmessung ist vorhanden |
| C7 | `DownloadsWriter.write(name, mime, ByteArray)` (MediaStore) und FileProvider auf `cacheDir/exports/` existieren | `export/ExportDownloads.kt`, `res/xml/export_file_paths.xml` | PDF passt ohne neue Infrastruktur auf beide Wege |
| C8 | JSON-Export `FORMAT_VERSION = 1`; CSV-Kopfzeilen sind die Feldnamen | `export/JsonExporter.kt`, `export/CsvExporter.kt` | Neue Felder → Version 2, CSV-Spalten nur hinten anhängen |
| C9 | `MigrationTest` und exportierte Schemata `app/schemas/…/1.json, 2.json` vorhanden; `androidTest` läuft schon auf dem Defy | `app/src/test/.../data/MigrationTest.kt` | Migrationen und PDF sind automatisiert prüfbar |

## 1. Roadmap: endgültige Reihenfolge

### Entscheidung
**K1 → K2 (inkl. Schema v3 für K2 *und* K4) → K3 Bericht → K3b Auswerten → K4 Spontan → K5 Nacht → K6 HA.** K0 läuft parallel, sobald Stefan Zeit und Schallquelle hat; K0 blockiert nur den Zustand „Bericht ohne VORLÄUFIG-Kennzeichen“, nicht das Bauen.

Begründung:
- **Kleinste sinnvolle erste Auslieferung ist K1** (ohne Schema): Sie behebt die sichtbarsten UX-Mängel aus `UX-CONCEPT.md` §2, ohne Migrationsrisiko, und stellt die Differenz zu „Aus“ als Schlagzeile her, auf der alles Weitere aufbaut.
- **Eine einzige Migration v3** bündelt alles, was K2, K3b und K4 brauchen (Abschnitt 4). Das Defy muss so nur einmal migriert werden; jede CI-APK erzwingt dort ohnehin Sichern → Deinstallieren → Zurückspielen (`CLAUDE.md`).
- **Messreihe vor Bericht**, weil der Bericht nur mit n ≥ 3 je Ort × Stufe trägt und das ohne Reihe 15 Einzelbedienungen je Ort kostet. Der Bericht wird aber so gebaut, dass er **nicht** von `series` abhängt (er rechnet auf `CompareModel.rows` über einen Zeitraum). Will Stefan früher etwas zum Anschauen, lässt sich K3 vor K2 ziehen, ohne Umbau.
- **K4 nach dem Bericht**: Kurzmessungen gehen nie in den Stufenvergleich ein, liefern also keinen Beitrag zur Leitfrage; ihr Wert liegt in der Zuordnung Empfinden ↔ Pegel.
- **K5 nur mit v4** und erst nach K0, weil HAL-Rauschunterdrückung über Stunden am stärksten verfälscht.

### Abgrenzung zu U1–U5

| UI-Stufe | Landet in | Bemerkung |
|---|---|---|
| U1 Home, „Mehr“, Theme | K1 | Statuskarte in K1 = letzte Differenz zu „Aus“; „Stand der Beweisführung“ kommt mit K2. Ort „Gerät“ → „Lüftungsgerät“ (nur Anzeigename, keine Migration nötig: `builtIn`-Ort per Update umbenennen) |
| U2 Messscreen | K1 | keine absolute Pegelampel (APP-CONCEPT 2.3) |
| U5 Ergebnis (einzeln) | K1 | Satz = Differenz zu „Aus“ |
| U3 Bottom Sheet | K2 | erster Eintrag „Messreihe“ |
| U4 Navigationsleiste | K2 (Leiste), K3b (Matrix-Einstieg) | Tabs Messen · Auswerten · Mehr |

### Stufen mit Aufwand und Abnahmekriterium (je eines, selbst prüfbar)

| Stufe | Inhalt | Schema | Aufwand | Abnahmekriterium (automatisierbar) |
|---|---|---|---|---|
| **K0** Messkette | T11-Rest (Linearität, zweiter Drift-Lauf), Nacht-Ruhemessung; kleine Auswertung der Diagnose-Logs | – | S Code + ½ Tag mit Stefan | `docs/device-defy.md` enthält Drift- und Linearitätstabelle; Ergebnis als Einstellung `deviceCheck` gespeichert; JVM-Test der Auswertung (Drift über 10-s-Blöcke, Steigung je Pegelstufe) grün |
| **K1** Klare Startseite | U1, U2, U5 einzeln, Verlaufsliste (F6), Notiz-/Positionsfeld (F11), Vibration bei „Zu laut“ | – | M | Compose-/Robolectric-Test: Home enthält Knoten „Zu laut“ mit Höhe ≥ 64 dp; Ergebnis-Screen zeigt bei Fixture (Aus + Normal, gleicher Ort) „+N dB über Aus“ und keinen negativen „relativ“-Wert in der Schlagzeile. Auf dem Defy: `uiautomator dump` von Home enthält „Zu laut“ und „Lüftungsgerät“ |
| **K2** Messreihe + v3 | F1, F3, Navigationsleiste, Bottom Sheet; Migration v3 (Abschnitt 4); `isEligible` filtert `purpose == NORMAL` | v3 | L | `MigrationTest` 1→3 und 2→3 grün (Daten erhalten, Fremdschlüssel-/Indexprüfung durch Room). Controller-Test mit Fake-Capture: Reihe laut Plan erzeugt die erwartete Zahl SAVED-Messungen mit gleicher `seriesId`, eine abgelehnte wird wiederholt, Prozesstod in der Wartezeit → Reihe auf Home „fortsetzen“. Auf dem Defy: DB sichern, v3 installieren, DB zurück, Export JSON per `adb pull` zeigt `formatVersion: 2` und alte Messungen unverändert |
| **K3** Bericht | PDF (Abschnitt 3), Vorschau in der App, Downloads + Teilen | – | M | Instrumentierter Test auf dem Defy: Fixture → PDF, `PdfRenderer.pageCount` = erwartet, Seite 1 gerendert mit > 2 % nicht-weißen Pixeln; Host: `adb pull` aus `Download/Laermwerk`, `pdfinfo` zeigt A4 und Seitenzahl, `pdftotext` enthält „Aussagestufe“, „Methode“, Zeitraum, und **keines** der verbotenen Wörter (Abschnitt 3) |
| **K3b** Auswerten | Matrix Ort × Stufe als Einstieg, Änderungen (vorher/nachher, auch im Bericht), Messkette-Checkliste (F9), Zielwert (F8, nur Stufe C) | (v3) | M | JVM-Test: Matrix aus Fixture entspricht `CompareModel.rows`; Bericht mit einer `change` zeigt zwei Spalten „vorher/nachher“ (pdftotext) |
| **K4** Spontan | F5 Kurzmessung an der Markierung, Widget, Nachtansicht | (v3) | M | Auf dem Defy: `adb shell input tap` auf „Zu laut“, 40 s warten, Export JSON: Markierung mit `measurementId`, Messung `purpose = SPOT`, `status = SAVED`; Vergleichs-Zeilen vorher/nachher identisch (Test auf `CompareModel`). Widget-Pfad: `am start` der Widget-Activity im gesperrten/entsperrten Zustand, logcat ohne „Foreground service started from background can not have … microphone access“ |
| **K5** Nacht | F7, `night`, `night_sample` | v4 | L | 8-h-Lauf mit Bildschirm aus: ≥ 95 % der erwarteten Minutenwerte; Akkuverbrauch aus `dumpsys batterystats` dokumentiert; `MigrationTest` 3→4 grün |
| **K6** HA | T24 | – | offen | nur nach Stefans ausdrücklichem Ja |

## 2. „Zu laut“ mit automatischer Kurzmessung

### Machbarkeit auf Android 11 (Defy, API 30)
**Ja, sauber machbar, wenn der Dienst aus einer sichtbaren Activity startet** – genau wie heute.
- Seit Android 11 gilt „while-in-use“: Ein Vordergrunddienst, der **im Hintergrund erzeugt** wird, bekommt kein Mikrofon. Unter Android 14 wäre das eine Exception, unter Android 11 läuft der Dienst, liefert aber Stille (Logcat: „Foreground service started from background can not have location/camera/microphone access“). Ausnahmen laut Android-Doku (Restrictions on background starts, abgerufen 2026-12-20): Start durch Interaktion mit **App-Widget** oder **Benachrichtigung**, durch Systemkomponenten u. a.
- Das Hintergrund-Startverbot für Vordergrunddienste selbst greift erst bei targetSdk ≥ 31 auf Android ≥ 12, also auf dem Defy nicht – für andere Geräte aber schon (targetSdk 37).
- Stille wird heute schon als `CaptureFailure.SILENCED` erkannt; ein falscher Start produziert also keinen Scheinwert, sondern einen Fehler.

### Auslöser (Empfehlung)
1. **Home-Button „Zu laut“ (K1/K4, Hauptweg).** App ist sichtbar → Start zulässig auf allen Versionen.
2. **Homescreen-Widget 1×1 (K4).** Der Widget-Tipp öffnet per `PendingIntent.getActivity` eine kleine, transparente `LoudMarkActivity`, die Markierung speichert, vibriert, den Dienst startet und sich schließt. Begründung: Der Weg über eine sichtbare Activity ist unabhängig von Versionsdetails der Widget-Ausnahme und von Trampolin-Regeln (ab Android 12). Auf dem Sperrbildschirm: zuerst nur entsperrt; `showWhenLocked` erst, wenn Stefan es will **[zu prüfen: Verhalten unter Wachwerk]**.
3. **Keine Benachrichtigungs-Aktion.** Sie bräuchte eine Dauerbenachrichtigung (stört, nachts sichtbar). Ausnahme: Während einer laufenden Messreihe/Nacht wäre eine Aktion „Zu laut“ in der vorhandenen Messbenachrichtigung sinnvoll – dort aber **ohne** Kurzmessung (Mikrofon ist belegt), nur Markierung.
4. **Schnelleinstellungs-Kachel: zurückgestellt.** Sie steht nicht in der Ausnahmeliste; nur als Activity-Start denkbar **[zu prüfen]**.

### Ablauf
1. Tipp → **sofort** `LoudMark` speichern (Zeit zuerst, wie heute in `LoudMarkViewModel.save`), Vibration (kurz), kein Toast in der Nachtansicht.
2. Ist die Einstellung „Kurzmessung“ an (Standard an), RECORD_AUDIO erteilt und das Mikrofon frei: `MeasurementRequest(purpose = SPOT, countdownS = 0, durationS = 30)`. Dafür erlaubt `normalized()` bei SPOT den Countdown 0 (C3).
3. Ort der Kurzmessung: Einstellung **„Ort für Spontanmessungen“, Standard „Schlafzimmer“** (R1 spielt im Bett). Er wird auch an die Markierung geschrieben und bleibt nachträglich änderbar; eine Änderung zieht die verknüpfte Messung mit. So bleibt `measurement.placeId NOT NULL` (C1) ohne Tabellen-Neubau. Verworfen: `placeId` nullable machen (Neubau der Haupttabelle, höchstes Migrationsrisiko) und ein versteckter Pseudo-Ort.
4. Ende: Messung wird **direkt SAVED** (kein DRAFT-Banner, kein Ergebnis-Screen; C5 braucht einen SPOT-Zweig, der auf Home bleibt), `loud_mark.measurementId` gesetzt, zweite kurze Vibration. Ablehnende Flags bleiben gespeichert und werden angezeigt.
5. Zuordnung: Ein `MicArbiter` über dem Controller (eine Klasse, ein Besitzer: SINGLE / SERIES / SPOT / NIGHT) entscheidet, wer das Mikrofon bekommt. Die Reihe meldet sich dort auch in ihren Wartezeiten als Besitzer.

### Fehlerfälle

| Fall | Verhalten | `spotOutcome` |
|---|---|---|
| RECORD_AUDIO fehlt | Markierung gespeichert, einmaliger Hinweis mit Knopf zur Berechtigung | `NO_PERMISSION` |
| Einzelmessung, Reihe oder Nacht läuft | Markierung gespeichert, keine Kurzmessung; Auswertung zeigt „während Messung …“ über die Zeit (keine eigene Verknüpfung nötig) | `BUSY` |
| Anruf / Mikrofon von anderer App belegt | Capture meldet SILENCED; Markierung bleibt | `SILENCED` |
| Abbruch (Nutzer, Prozess, Fehler) | Markierung bleibt, keine Messzeile | `FAILED` |
| Kurzmessung abgeschaltet | nur Markierung | `OFF` |

**Akku:** 30 s Aufnahme mit dem bestehenden Wake-Lock (Messdauer + 60 s) sind vernachlässigbar; Bildschirm darf in der Nachtansicht sofort dunkel werden. **Datenschutz:** unverändert kein Audio; gespeichert werden nur Kennwerte und das gemittelte Terzspektrum. Hinweistext im Einstellungsschalter: „misst 30 s den Pegel, nimmt nichts auf“.
**Anzeige:** Markierung im Verlauf mit „+N dB über Aus (Schlafzimmer, Vergleich ungenau: Position unkontrolliert)“, sofern ein „Aus“ desselben Orts existiert; sonst nur Pegel mit Aussagestufe. **Auswertung:** SPOT geht nie in `CompareModel` (Filter C2); im Bericht eigener Abschnitt „Spontane Markierungen“ mit Anzahl, Uhrzeiten und Spanne der Differenzen.

## 3. Bericht als PDF

### Entscheidung
Ein Dokument für beide Zwecke, erzeugt mit `android.graphics.pdf.PdfDocument` (A4, 595 × 842 pt). Trennung in **`ReportModel`** (reines Kotlin: Auswahl, Zahlen, alle Sätze, testbar auf der JVM) und **`ReportRenderer`** (nur Zeichnen). Vorschau in der App per `PdfRenderer` (Framework), damit „Anschauen“ nicht vom blockierten Share-Sheet oder einem PDF-Betrachter abhängt.

### Seitenstruktur
1. **Kernaussagen** – Titel „Messprotokoll Lüftungsgeräusche“, frei eintragbare Bezeichnung (Standard „Wohnung“, wird nicht gespeichert), Zeitraum, Orte, **Aussagestufe groß** (A/B/C aus APP-CONCEPT 2.2), Matrix Ort × Stufe mit ΔL in ganzen dB, Hörbarkeitswort und „belastbar / innerhalb der Streuung / zu wenige Wiederholungen“; je Ort ein Satz. Ohne passendes „Aus“: „kein Vergleich möglich“.
2. **Methode und Grenzen** – Gerät (`deviceModel`), Mikrofonquelle und Format, App-Version, Kalibrierstatus (keine / grob per Referenz-App / Klasse-2-Gerät, mit Datum), Messkette (Ruhemessung, Linearität, Rauschunterdrückung: je geprüft/offen), Ablauf und Messdauer (Werte aus D1 bzw. den Daten), Definition der Hörbarkeitswörter als Faustregel, Pflichtsätze: „Relative Vergleichsmessung mit einem Smartphone; kein Gutachten, kein Nachweis der Einhaltung oder Überschreitung von Grenzwerten.“ und, solange Linearität offen, „Differenzen über 10 dB sind auf diesem Gerät nicht überprüft.“
3. **Einzelwerte (Anhang)** – Tabelle je Ort × Stufe: Datum/Uhrzeit, n, ΔL, Streuung, Kurzflags (Messgrenze, instabil, Ton). Optional ein Terzspektrum je Ort (Aus vs. lauteste Stufe) mit Textzeile zur Tonspitze.
4. **Spontane Markierungen / vorher–nachher** – nur wenn Daten vorhanden (K4 bzw. K3b).
Fußzeile jeder Seite: „Seite x von y · erstellt am … · Lärmwerk vX.Y“.

**VORLÄUFIG-Kennzeichen:** Solange K0 offen ist, trägt jede Seite oben „Vorläufig – Messkette nicht vollständig geprüft“. Kein Sperren: Stefan soll den Bericht jederzeit ansehen können; Dritte sehen den Status ehrlich.

### Was nicht hineingehört
Absolute Pegel in Stufe A, negative dBFS-Zahlen (bleiben in CSV/JSON), Grenzwerte und Normzahlen (APP-CONCEPT 5.6), die Wörter „Nachweis“, „Gutachten“, „normgerecht“, „mangelhaft“, „überschreitet“ (außer Stufe C gegen den selbst gesetzten Zielwert, dann mit „Orientierung“), Freitext-Notizen von Messungen und Markierungen (können Namen enthalten; Schalter „Notizen aufnehmen“, Standard aus), HA-URL, Entity-IDs, Tokens, Geräteseriennummer, interne IDs, Audio (gibt es nicht). Ortsnamen sind Nutzertext: Vorschau zeigt sie, Hinweis „Ortsnamen erscheinen im Bericht“. Keine Adresse, kein Name des Erstellers in der App; das gehört in die Begleit-Mail.

### Teilen
- **Hauptweg: „In Downloads speichern“** über `MediaStoreDownloadsWriter` mit `application/pdf` nach `Download/Laermwerk` (vorhanden, C7; auf dem Defy der einzige freie Weg).
- **Zweitweg: Teilen** über den vorhandenen FileProvider (`cacheDir/exports/`), `ACTION_SEND` mit `FLAG_GRANT_READ_URI_PERMISSION`; scheitert das Share-Sheet (Wachwerk), Snackbar mit Verweis auf Downloads – wie beim CSV-Export.
- Dateiname `laermwerk-bericht-<Zeitstempel>.pdf`, keine Ortsnamen im Dateinamen.

### Testbarkeit
- **JVM:** `ReportModel` aus Fixtures: Sätze, Stufenwahl, VORLÄUFIG-Logik, Verbotsliste (Test sucht die verbotenen Wörter in allen erzeugten Texten), Seitenumbruch-Plan (Zeilen pro Seite).
- **Instrumentiert (Defy, `androidTest` existiert):** PDF erzeugen, `PdfRenderer` öffnen, `pageCount`, Seitengröße, Seite 1 als Bitmap mit Mindestanteil nicht-weißer Pixel; Bitmap als Screenshot ablegen.
- **Host:** `adb pull` → `pdfinfo` (Seiten, A4) und `pdftotext` (Pflichttexte vorhanden, Verbotsliste leer). Ob Skia-PDF auf dem Defy durchsuchbaren Text schreibt, ist **[zu prüfen]** am ersten Build; falls nicht, bleibt der Textnachweis beim JVM-Test des Modells.

## 4. Datenmodell (Migration v3, später v4)

### v3 – eine Migration für K2, K3b und K4
```
CREATE TABLE series (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, placeId INTEGER NOT NULL
  REFERENCES place(id) ON DELETE RESTRICT, startedAt INTEGER NOT NULL, endedAt INTEGER,
  state TEXT NOT NULL,            -- RUNNING | DONE | ABORTED
  planJson TEXT NOT NULL,         -- Schritte (Stufe, Wiederholungen, Dauer, Wartezeit) laut D1
  positionNote TEXT, note TEXT);  -- Index auf placeId, startedAt
ALTER TABLE measurement ADD COLUMN seriesId INTEGER;      -- Index, ohne FK
ALTER TABLE measurement ADD COLUMN seriesStep INTEGER;    -- Position im Plan
ALTER TABLE loud_mark  ADD COLUMN measurementId INTEGER;  -- Index, ohne FK
ALTER TABLE loud_mark  ADD COLUMN spotOutcome TEXT;       -- s. Abschnitt 2
CREATE TABLE change (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, at INTEGER NOT NULL, text TEXT NOT NULL);
```
- `MeasurementPurpose.SPOT` ist nur ein neuer Enum-Wert in einer TEXT-Spalte, keine Spaltenänderung.
- **Keine Fremdschlüssel auf den neuen Spalten**: SQLite kann Constraints nicht per `ALTER` nachrüsten, ein Neubau von `measurement` ist das größte Risiko für Bestandsdaten. Konsistenz sichern die Repositories in Transaktionen (Messung löschen → `loud_mark.measurementId = NULL`; Reihe wird nicht gelöscht, nur `ABORTED`).
- Der Fortschritt einer Reihe ergibt sich aus `planJson` plus den Messungen mit `seriesId`/`seriesStep`; dadurch überlebt er einen Prozesstod ohne zusätzlichen Zustand.
- Gerätevertrauen (K0) und „Ort für Spontanmessungen“ in den DataStore-Einstellungen, nicht in Room.
- Migrationsstrategie: `MIGRATION_2_3` explizit, `exportSchema` liefert `3.json`; Tests 1→3 und 2→3 mit Fixture-Zeilen in jeder Tabelle; weiter kein destruktiver Fallback. Auf dem Defy nach dem üblichen Sichern/Zurückspielen genau einmal prüfen (Protokoll wie `docs/E2E-migration-export.md`).

### v4 – nur für K5
`night` (id, placeId, startedAt, endedAt, audioSource, sampleRate, encoding, calibrationOffsetDb, flags) und `night_sample` (nightId FK CASCADE, at, laeqDbfs, l95Dbfs, lafmaxDbfs, haLevel), Index (nightId, at). Neue Tabellen, keine Änderung an Bestandstabellen.

### Exportauswirkung
- **JSON `formatVersion` 2** (v3): Messungen mit `seriesId`, `seriesStep`; Markierungen mit `measurementId`, `spotOutcome`; neue Listen `series` und `changes` auf oberster Ebene; `EXPORT_NOTE` um „purpose SPOT = Spontanmessung, nicht im Stufenvergleich“ ergänzen. Version 3 mit `nights` erst bei v4 (Minutenwerte nur im JSON).
- **CSV:** neue Spalten **nur hinten anhängen** (`seriesId`, `seriesStep` bzw. `measurementId`, `spotOutcome`), damit bestehende Auswertungen nicht brechen. Weiterhin drei Dateien; Reihen und Änderungen nur im JSON.
- `ExportTest` um Rundlauf `export → parse` für Version 2 erweitern.

## 5. Top-3-Risiken

| # | Risiko | Gegenmaßnahme |
|---|---|---|
| 1 | **Messkette ungeklärt** (HAL-Rauschunterdrückung, Linearität): Differenzen könnten verfälscht sein, ein weitergegebener Bericht wäre angreifbar | K0 als parallele Aufgabe mit festem Termin; bis dahin VORLÄUFIG-Kennzeichen auf jeder Berichtsseite und Pflichtsatz zu > 10 dB; Ergebnis von K0 in `deviceCheck` speichern, damit der Bericht den Status automatisch übernimmt |
| 2 | **Datenverlust bei Migration v3 auf dem Defy**, verschärft durch wechselnde Debug-Signatur der CI-APKs (Neuinstallation nötig) | Eine gebündelte Migration ohne Neubau von Bestandstabellen; `MigrationTest` 1→3/2→3; vor jedem Update Export nach Downloads plus `run-as`-Sicherung; Entscheidung „fester Keystore als GitHub-Secret“ vor K2 treffen (`docs/RELEASE.md`) |
| 3 | **Nebenläufigkeit am Mikrofon**: Reihe, Einzelmessung, Kurzmessung und später Nacht teilen einen Controller; die Navigation hängt an `currentRequest.purpose` (C4, C5) → falscher Screen, verlorene Kurzmessung, Race wie bei `abortWhileRunningStopsCapture` | `MicArbiter` mit genau einem Besitzer und explizitem Zustand, UI routet nach Besitzer statt nach `currentRequest`; Tests für alle Paare (Reihe × Spontan, Einzel × Spontan, Abbruch in Wartezeit) und diese unter CPU-Last mehrfach laufen lassen (Flaky-Lehre aus `CLAUDE.md`) |

## 6. Entscheidungen auf einen Blick (zur Freigabe)
1. Reihenfolge K1 → K2(+v3) → K3 → K3b → K4 → K5 → K6, K0 parallel. **Empfohlen.**
2. „Zu laut“: Markierung sofort, Kurzmessung 30 s standardmäßig an, nur aus sichtbarer Activity (Home-Button, Widget über transparente Activity); keine Dauerbenachrichtigung, Kachel zurückgestellt. **Empfohlen.**
3. Kurzmessung am Einstellungs-Ort (Standard Schlafzimmer) statt `placeId` nullable. **Empfohlen.**
4. Ein Bericht für beide Zwecke, VORLÄUFIG statt Sperre, Notizen standardmäßig nicht im PDF, Downloads als Hauptweg. **Empfohlen.**
5. v3 ohne neue Fremdschlüssel auf bestehenden Tabellen; JSON v2, CSV-Spalten hinten anhängen. **Empfohlen.**
