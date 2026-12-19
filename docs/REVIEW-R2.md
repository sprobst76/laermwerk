# R2 – Abschluss-Review Lärmwerk (Spec + Standards/Sicherheit)

Stand: 2026-12-19, Basis `5e938e7`, nach den R2-Fixes `0ed3470`. Geprüft: `:dsp` und `:app` gegen die
Original-Spec (§3.1–3.5, §4, §6) und die verbindlichen Änderungen C1–C19 (Plan 1.3). Keine Gerätetests
(Defy PIN-gesperrt), keine HA-Verbindung.

Pfade relativ zu `app/src/main/kotlin/de/sprobst/laermwerk/` (App) bzw. `dsp/src/main/kotlin/de/sprobst/laermwerk/dsp/` (DSP).
Zeilennummern beziehen sich auf den Stand nach R2.

## 1. Anforderungen

Legende: **erfüllt** / **teilweise** / **fehlt**. "R2-Fix" = in diesem Review behoben.

### 1.1 Messablauf (Spec 3.1, C1, C4, 2.6)

| Anforderung | Status | Beleg |
|---|---|---|
| Ort wählen (Liste editierbar) | erfüllt | `ui/measure/MeasureSetupScreen.kt:41`, Orte bearbeiten `ui/settings/SettingsScreen.kt:151` |
| Ort "Grundgeräusch" entfällt, Hintergrund = Stufe "Aus" am selben Ort (C1) | erfüllt | Default-Orte `data/LaermwerkDatabase.kt:31`, Zuordnung `ui/compare/CompareModel.kt:114` |
| Freitext-Ort bei der Messung | teilweise | `positionNote` im Datenmodell (`data/Entities.kt:32`), aber kein Eingabefeld im Setup; neue Orte nur über Einstellungen |
| Stufe wählen inkl. "wie in HA", überschreibbar | erfüllt | `ui/measure/MeasureSetupViewModel.kt:52-80` |
| Countdown 5–30 s (Default 10), Dauer 30–300 s (Default 120) aus den Einstellungen | erfüllt (R2-Fix) | vorher fest 120/10 s; jetzt `ui/measure/MeasureSetupViewModel.kt:61-82`, `ui/nav/AppNavHost.kt` (settings-Flow) |
| Erste 1,0 s verworfen (C4) | erfüllt | `service/MeasurementController.kt:364`, `analysis/MeasurementAnalyzer.kt:38` |
| Countdown läuft im Service/Controller (übersteht Rotation) | erfüllt | `service/MeasurementController.kt:140` |
| Foreground-Service Typ microphone | erfüllt | Manifest `foregroundServiceType="microphone"`, `service/MeasurementService.kt:57` |
| Bildschirm bleibt an | erfüllt | `ui/measure/MeasuringScreen.kt:54` |
| Wake-Lock nur während Countdown/Messung/Auswertung | erfüllt | Erwerb `service/MeasurementService.kt:72` (Timeout Dauer+Countdown+61 s), Freigabe in `shutdown()` (:113) und `onDestroy()` (:119) |
| Abbruch (Notification, Zurück mit Rückfrage) | erfüllt | `service/MeasurementNotification.kt:73`, `ui/measure/MeasuringScreen.kt:55` |
| Entwurf (DRAFT) übersteht Prozesstod (E12) | teilweise | DRAFT wird vor `Finished` geschrieben (`service/MeasurementController.kt:197`), Result-Route lädt aus Room. Lücke: stirbt der Prozess zwischen `Finished` und Navigation, ist der Entwurf aus der UI nicht mehr erreichbar (Home zeigt nur SAVED, `ui/home/HomeViewModel.kt:32`) – siehe M1 |

### 1.2 Ergebnis (Spec 3.1.4, C5–C7, C11)

| Anforderung | Status | Beleg |
|---|---|---|
| LAeq, LAFmax, LAFmin, L95 | erfüllt | `ui/measure/ResultScreen.kt:180-200` |
| L95/LAFmin aus 100-ms-LAF, 10-s-Block-Leq (C5) | erfüllt | `level/LevelAccumulator.kt`, Flag UNSTABLE `analysis/MeasurementAnalyzer.kt:151` |
| Terzspektrum 25 Hz–10 kHz berechnet, 31,5 Hz–8 kHz angezeigt, Z gespeichert, A abgeleitet, < 100 Hz unsicher (C6) | erfüllt | `ui/measure/ResultModel.kt:20-23`, `ui/measure/SpectrumChart.kt` |
| Dominanter Ton: Schmalband-Peak + Prominenz | erfüllt | `ui/measure/ResultScreen.kt:131` |
| Terz-Tonalitätsflag (C7, Stufe 2) | erfüllt (R2-Fix) | war gespeichert, aber nie angezeigt; jetzt `ui/measure/ResultModel.kt:94`, `ui/measure/ResultScreen.kt:137` |
| HA-Zustand Start und Ende | erfüllt | Lesen `service/MeasurementController.kt:139/192`, Anzeige `ui/measure/ResultScreen.kt:145` |
| Speichern / Verwerfen / Wiederholen | erfüllt (R2-Fix Doppeltipp) | `ui/measure/ResultViewModel.kt` |
| Quelle und Effekt-Status sichtbar (Spec §4) | erfüllt | Details-Bereich `ui/measure/ResultScreen.kt` (`result_detail_*`) |

### 1.3 Ablehnung, Obergrenze, Flags (Spec 3.1.5, C8, C9, 2.4.6)

| Anforderung | Status | Beleg |
|---|---|---|
| Ablehnung bei Clipping | erfüllt | `analysis/MeasurementAnalyzer.kt:147`, kein Speichern-Button `ui/measure/ResultScreen.kt:149` |
| Ablehnung bei Digital-Stille / Silencing / Overrun / Abbruch | erfüllt | `analysis/MeasurementAnalyzer.kt:150`, `audio/AudioCapture.kt:175/223` |
| "Zu leise" nicht ablehnen, sondern Obergrenze "≤ X" (C8, E7) | erfüllt | `analysis/MeasurementAnalyzer.kt:158`, `ui/measure/ResultModel.kt:40` |
| Ruhemessung (Systemgrundpegel pro Quelle/Rate/Encoding) und Hinweis ohne Ruhemessung (C9) | erfüllt | `ui/calibration/CalibrationViewModel.kt:73`, Flag NO_FLOOR_REFERENCE `analysis/MeasurementAnalyzer.kt:156` |
| Flag-Bitmaske, Hilfetext für jedes Flag | erfüllt | `analysis/Validity.kt`, `ui/help/HelpScreen.kt:25` |
| HA_LEVEL_CHANGED, LEVEL_RECENTLY_CHANGED (< 120 s), HA_UNKNOWN, UNCALIBRATED | erfüllt | `service/MeasurementController.kt:244-252` |

### 1.4 "Zu laut"-Markierung (Spec 3.2)

| Anforderung | Status | Beleg |
|---|---|---|
| Zeitstempel, optional Ort, optional 1–5, HA-Zustand, kein Audio | erfüllt | `ui/loudmark/LoudMarkViewModel.kt:73-98` |
| Markierung geht beim Verlassen des Screens nicht verloren | erfüllt (R2-Fix) | HA-Lesen bis 8 s lief im `viewModelScope`; jetzt NonCancellable |
| "One-Tap" vom Home-Screen | teilweise | Home → Liste → Button → Dialog → Speichern (3 Taps); Zeitstempel = Speichern-Zeitpunkt, siehe L1 |

### 1.5 Vergleich (Spec 3.3, C1, C10)

| Anforderung | Status | Beleg |
|---|---|---|
| Tabelle + Balken, Gruppen Ort × Stufe, Mittel der Wiederholungen (energetisch), s, n | erfüllt | `ui/compare/CompareModel.kt:81`, `ui/compare/CompareScreen.kt` |
| Nur SAVED, nicht abgelehnt, ohne HA_LEVEL_CHANGED | erfüllt | `ui/compare/CompareModel.kt:60` |
| Schnellansicht "Stufe X: alle Orte" | erfüllt | `ui/compare/CompareModel.kt:140` |
| Differenz zum Hintergrund "Aus" desselben Orts, ≤ 60 min, sonst "veraltet" (C1) | erfüllt | `ui/compare/CompareModel.kt:57/114` |
| Energetischer Abzug mit ΔL-Regeln, Hörbarkeit 3/5/10 dB, "belastbar" (C10, E8) | erfüllt | `analysis/Comparison.kt:48/58/70`, `ui/compare/CompareModel.kt:132-135` |
| Hinweis n < 3 | erfüllt | `ui/compare/CompareModel.kt:35` |

### 1.6 Export und Home Assistant (Spec 3.4, §5, C13, C14, C18)

| Anforderung | Status | Beleg |
|---|---|---|
| Room als Quelle der Wahrheit | erfüllt | `data/LaermwerkDatabase.kt` |
| CSV- und JSON-Export über Share-Sheet | erfüllt (R2-Fix) | Exporter existierten (T20), waren aber nirgends aufrufbar; jetzt Home-Button "Export" → `export/ExportShare.kt:58`, `ui/nav/AppNavHost.kt:90` |
| Webhook optional, Toggle Default aus, best effort (C18) | erfüllt | `data/SettingsRepository.kt:31`, `ha/WebhookPusher.kt:140` |
| HA-Lesen mit Token, HA unerreichbar → Messung läuft mit HA_UNKNOWN | erfüllt | `ha/HaStateReader.kt`, `ha/HaClient.kt` |
| Token löschen (C14) | erfüllt | `ui/settings/SettingsScreen.kt:423` ("Löschen") |
| Temperatur-Entities lesen (Spec §5, optional) | fehlt | nur konfigurierbar und im Verbindungstest, nicht in der Messung gespeichert (L6) |

### 1.7 Einstellungen (Spec 3.5)

| Anforderung | Status | Beleg |
|---|---|---|
| HA-URL, Webhook-ID, Token (maskiert, Keystore) | erfüllt | `ui/settings/SettingsScreen.kt:282/343/442`, `data/SecretStore.kt` |
| Messdauer, Countdown | erfüllt (R2-Fix: wirkt jetzt) | siehe 1.1 |
| Kalibrieroffset | erfüllt (anders gelöst, C12) | Kalibrier-Ablauf statt Zahlenfeld, `ui/calibration/CalibrationModel.kt:24` |
| Ortsliste, Level-Mapping | erfüllt | `ui/settings/SettingsScreen.kt:151/307` |

### 1.8 Kalibrierung, Genauigkeit, Datenmodell (C11, C12, Spec §6)

| Anforderung | Status | Beleg |
|---|---|---|
| Ohne Kalibrierung "dB(A) relativ" | erfüllt (R2-Fix Home-Liste) | Ergebnis `ui/measure/ResultScreen.kt:185`, Messung, Vergleich; Home-Liste zeigte rohe dBFS, jetzt `ui/home/HomeScreen.kt` |
| Methoden Klasse-2 (empfohlen) / Referenz-App (grob, Warnung) | erfüllt | `ui/calibration/CalibrationScreens.kt:119/128` |
| Kalibrierung pro (Quelle, Rate, Encoding) | erfüllt | `data/Daos.kt` (`observeActive`), `service/MeasurementController.kt:222` |
| Rohwerte (dBFS) und Offset getrennt gespeichert (C11, E4) | erfüllt | `data/Entities.kt:42-49` |
| Genauigkeitsaussage im Hilfe-Screen (Spec §6) | erfüllt (R2-Fix) | vorher fehlten Gründe (Frequenzgang, Richtwirkung, Verarbeitung), "≈ 3 dB(A)", 25-dB(A)-Richtwert "vor Verwendung prüfen" und Klasse-2-Empfehlung; jetzt `res/values/strings.xml` `help_accuracy_text`, Test `HelpScreenTest.accuracyStatementCoversSpecSection6` |
| Messanleitung (C19), Hörbarkeitsstufen | erfüllt | `strings.xml` `help_guide_items`, `help_audibility_text` |

### 1.9 Technik (Spec §4, C2, C3, C13, C15, C16)

| Anforderung | Status | Beleg |
|---|---|---|
| FLOAT anfordern, Fallback 16 bit; 48 k, Fallback 44,1 k (C2) | erfüllt | `audio/AudioSourceSelector.kt:26` |
| UNPROCESSED nur bei Property "true", sonst VOICE_RECOGNITION (C3) | erfüllt | `audio/AudioSourceSelector.kt:42` |
| AGC/NS/AEC deaktivieren und Status speichern | erfüllt | `audio/AudioCapture.kt:94/153` |
| Zwei Module, `:dsp` ohne Android (C16) | erfüllt | `settings.gradle.kts`, `dsp/build.gradle.kts` |
| targetSdk 37, ACCESS_LOCAL_NETWORK zur Laufzeit (C15) | erfüllt | `app/build.gradle.kts`, `ui/settings/SettingsScreen.kt:100` |
| Room-Schema exportiert, konsistent | erfüllt | `app/schemas/.../1.json` bleibt nach Build unverändert |
| Exportschema (JSON) deckt alle Entity-Felder ab | erfüllt | `export/JsonExporter.kt:40-90`, CSV-Header `export/CsvExporter.kt:19` |

## 2. Befunde nach Schweregrad

### High

| # | Befund | Status |
|---|---|---|
| H1 | Einstellungen Messdauer/Countdown wirkungslos: Setup verwendete fest 120 s / 10 s | **behoben** (`ac77083`, Test `durationAndCountdownComeFromSettings`) |
| H2 | CSV/JSON-Export (Spec 3.4) nicht aus der UI erreichbar | **behoben** (`90ec62d`, Tests `ExportTest`, `HomeScreenTest.exportButtonTriggersExport`) |

### Medium

| # | Befund | Status |
|---|---|---|
| M1 | Verwaiste Entwürfe: Stirbt der Prozess nach `Finished`, bevor auf das Ergebnis navigiert wurde (z. B. Bildschirm gesperrt am Messende, FGS schon beendet), zeigt der Mess-Screen nach Neustart "Messung wird gestartet …" und der DRAFT ist nirgends sichtbar (Home filtert SAVED). Ruhe-/Kalibrier-Entwürfe sind zudem nicht von normalen unterscheidbar (kein `purpose` im Datenmodell) | **behoben** (`e83830f` purpose + Migration v2, `72038b4` Home-Hinweis und Entwurfsliste) |
| M2 | Doppeltipp auf "Speichern" konnte `markSaved` zweimal aufrufen (Crash) bzw. zweimal zurücknavigieren | **behoben** (`5ad0f0c`) |
| M3 | "Zu laut"-Markierung ging verloren, wenn man den Screen während des HA-Lesens verließ | **behoben** (`20a03fb`) |
| M4 | Diagnose-Intent (`screen=diagnostics`, `diag_autostart`) auch im Release: jede App konnte über die exportierte Launcher-Activity eine Mikrofon-Aufnahme starten | **behoben** (`835e5be`, nur noch bei `FLAG_DEBUGGABLE`) |
| M5 | Genauigkeitsaussage im Hilfe-Screen weicht von Spec §6 ab | **behoben** (`d8504a6`) |
| M6 | Terz-Tonalitätsflag (C7) berechnet, aber nicht angezeigt | **behoben** (`c5f878e`) |
| M7 | Device-to-Device-Transfer (Android 12+) ignoriert `allowBackup=false`; DB und verschlüsselte Secrets wären übertragen worden (C13) | **behoben** (`2d28764`, `data_extraction_rules.xml`) |

### Low

| # | Befund | Status |
|---|---|---|
| L1 | "Zu laut" ist kein One-Tap (Spec 3.2); Zeitstempel erst beim Speichern | behoben: Home-Button speichert sofort (Toast), Details nachträglich über Antippen in der Markierungsliste (Ort, Bewertung, Notiz) |
| L2 | UrlGuard: `http://010.1.1.1` galt als privat 10/8, inet_aton liest 010 aber oktal (= 8.1.1.1, öffentlich) | **behoben** (`65230ac`, Bypass-Tabelle) |
| L3 | Launcher-Label "Laermwerk" (ASCII-Ersatz) | **behoben** (`908c803`) |
| L4 | Home-Liste zeigte rohe dBFS statt kalibriert/relativ | **behoben** (`a7cc38a`) |
| L5 | HA-Wert "NaN"/"Infinity" für rel. Lüftung → ungültiges Webhook-JSON | **behoben** (`4e5d824`) |
| L6 | Temperatur-Entities werden nicht gespeichert | offen |
| L7 | Vergleich mittelt kalibrierte und unkalibrierte bzw. verschiedene Formate/Quellen in einer Gruppe | behoben (eigene Zeile je Kalibrierstatus, Hintergrund nur aus gleichem Status) |
| L8 | Wiederholen nutzt Default-Countdown (10 s) statt Einstellung | **behoben** (`7235e09`) |
| L9 | Viele deutsche UI-Texte hart im Kotlin-Code statt `strings.xml` (Settings, PermissionGate, Notification, Diagnose) | behoben für Settings, PermissionGate, Benachrichtigung (Diagnose-Screen bleibt bewusst hart, Entwickleransicht) |
| L10 | Ergebnis zeigt HA-Stufe/Status als Enum-Namen ("NORMAL", "DISABLED") | **behoben** (`56b1945`) |
| L11 | Einstellungen speichern `http://` zu öffentlichem Host ohne Warnung; Ablehnung erst beim Zugriff (INVALID_URL) | offen |
| L12 | POST_NOTIFICATIONS (API ≥ 33) blockiert den Messstart; nach Erteilen in den App-Einstellungen kein Neu-Check beim Zurückkehren | offen (Defy API 30 nicht betroffen) |
| L13 | Webhook prüft ACCESS_LOCAL_NETWORK nicht (API 37: Timeout statt klarer Meldung) | offen |
| L14 | Toter Platzhalter-Screen "In Arbeit" | **behoben** (`0ed3470`) |
| L15 | Quellen-Override aus Plan 2.3 nur im Diagnose-Screen, nicht in den Einstellungen | offen (bewusst, T11-Ergebnis) |

### Info (bewusst akzeptiert)

- `cleartextTrafficPermitted="true"` global (Lint InsecureBaseConfiguration): nötig, weil der HA-Host erst zur Laufzeit bekannt ist; UrlGuard begrenzt `http://` auf RFC1918/169.254/`.local`/`.home.arpa`.
- DNS-Rebinding (behoben, `UrlGuard.guardedDns`, in HaClient und WebhookPusher): Ein `*.local`/`*.home.arpa`-Name, der auf eine öffentliche IP auflöst, bekäme das Token im Klartext. Der Guard prüft nur den Namen, nicht die aufgelöste Adresse. Risiko gering (Nutzer gibt die URL selbst ein); Abhilfe wäre eine OkHttp-`Dns`-Prüfung der aufgelösten Adressen.
- IPv6 (auch ULA `fd00::/8`) ist mit `http://` nicht erlaubt (sicher, aber evtl. unbequem).
- Lint `DataExtractionRules` (fullBackupContent für API 30) ist mit `allowBackup="false"` gegenstandslos.

## 3. Sicherheits-Checks (Ergebnis)

| Prüfung | Ergebnis |
|---|---|
| Secrets im Repo (`git grep` nach Tokens/Webhook-Pfaden, getrackte `.env`/`local.properties`/Keystores) | nichts gefunden; `.gitignore` deckt `*.env*`, `local.properties`, `*.jks` ab |
| Logging | 7 `Log.*`-Aufrufe (`audio/AudioCapture.kt`, `service/MeasurementService.kt`, Diagnose); keiner enthält Token, Webhook-ID oder URL. Kein OkHttp-Logging-Interceptor |
| Secret-Speicher | AES-256-GCM im AndroidKeyStore, frische IV pro Schreibvorgang, Fehler → "nicht gesetzt" (`data/SecretStore.kt`) |
| Backup | `allowBackup=false` + Data-Extraction-Rules (R2) |
| Permissions | RECORD_AUDIO, FOREGROUND_SERVICE(+_MICROPHONE), POST_NOTIFICATIONS, WAKE_LOCK, INTERNET, ACCESS_LOCAL_NETWORK – minimal für den Zweck; kein Standort, kein Speicher |
| Exportierte Komponenten | nur `MainActivity` (Launcher); Service und FileProvider `exported=false` |
| Netzwerk | nur `ha/HaClient.kt` und `ha/WebhookPusher.kt`, beide hinter UrlGuard, `followRedirects(false)` |
| Service-Lifecycle | Wake-Lock in allen Endpfaden freigegeben; Abbruch während Countdown/Capture → `Failed(ABORTED)`, Session wird im `finally` gestoppt; Stall-Timeout 20 s |
| NaN/−Inf | Analyzer ersetzt nicht-endliche Samples (CAPTURE_ERROR); Room speichert −Inf; Exporte schreiben `null`/leer; UI zeigt "–" |
| Umlaute | keine ASCII-Ersatzschreibungen in UI-Texten (einzige Fundstelle Launcher-Label, behoben) |

## 4. Verifikation

`gradlew :dsp:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug` grün:
`:dsp` 70 Tests, `:app` 155 Tests, 0 Fehler; Lint 0 Fehler, 8 Warnungen (InsecureBaseConfiguration,
DataExtractionRules, InlinedApi, MissingApplicationIcon, MissingKeepAnnotation, 3× PluralsCandidate).
Instrumentierte Tests und Gerätetests nicht ausgeführt (Defy gesperrt) – bleiben für T25.
