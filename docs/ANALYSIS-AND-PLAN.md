# Lärmwerk – Analyse, technische Entscheidungen und Umsetzungsplan

Stand: 2026-12-19. Grundlage: Build-Spec "Ventilation noise measurement app (Android)" (Entwurf 2026-12-19).
Dieses Dokument ist **verbindlich** für die Umsetzung; wo es der Spec widerspricht, gilt dieses Dokument (Abschnitt 1.3).
Unsicheres ist mit **[unsicher]** markiert, Quellen in eckigen Klammern (Liste am Ende).

---

## 1. Bewertung der Spec

### 1.1 Geprüfte Hypothesen

| # | Hypothese | Urteil | Befund / Quelle |
|---|---|---|---|
| H1 | Handy-Mikros haben ca. 25–35 dB(A) Eigenrauschen, 25 dB(A) evtl. nicht messbar | **Bestätigt** (typ. 28–34 dB(A)) | MEMS-SNR ist per Definition auf 94 dB SPL @ 1 kHz bezogen, A-bewertet: Eigenrauschen = 94 − SNR. Typische Handy-MEMS haben SNR 60–66 dB → 28–34 dB(A) [Herstellerangaben, für das Defy **unsicher**]. Kardous/Shaw haben Apps nur 65–95 dB SPL geprüft [S9] – Genauigkeit bei 25 dB ist nirgends belegt. Folge: Schlafzimmerwerte um 25 dB(A) liegen am oder unter dem Systemgrundpegel. Erkennung siehe 2.4.6 ("Ruhemessung" + Obergrenzen-Anzeige statt Ablehnung). |
| H2 | "16 bit PCM float" ist widersprüchlich | **Bestätigt** | `ENCODING_PCM_16BIT` und `ENCODING_PCM_FLOAT` sind verschiedene Formate. CDD 5.4.1 garantiert nur 16-bit [S1]. Das Defy-HAL bietet am `primary input` `PCM_16_BIT` **und** `PCM_8_24_BIT` bei 48 kHz (per adb aus `/vendor/etc/audio_policy_configuration.xml` gelesen). Rechnung: Bei CDD-Empfindlichkeit für VOICE_RECOGNITION (90 dB SPL → RMS 2500/32768 = −22,4 dBFS [S1]) liegen 25 dB SPL bei −87 dBFS, 16-bit-Quantisierungsrauschen bei −101 dBFS → 16 bit reicht mit ~14 dB Reserve. Entscheidung: Float anfordern, 16 bit als Fallback; tatsächliche Auflösung messen (2.4.2). |
| H3 | AGC/NS/AEC nicht überall abschaltbar; UNPROCESSED-Verfügbarkeit prüfen | **Bestätigt, präzisiert** | CDD 5.4.2: VOICE_RECOGNITION MUSS NS und AGC standardmäßig deaktiviert haben, Frequenzgang SOLL ±3 dB 100 Hz–4 kHz [S1]. `UNPROCESSED` "behaves like DEFAULT otherwise" [S2] – der Fallback passiert **stillschweigend im OS**, die App merkt ihn nicht → vor Nutzung `AudioManager.getProperty(PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED) == "true"` prüfen. Defy (Snapdragon "bengal", Android 11): Framework-Preprocessing (AEC, NS) nur für `voice_communication` konfiguriert (`/vendor/etc/audio_effects.xml`); HAL kennt `SND_DEVICE_IN_UNPROCESSED_MIC`, aber mit derselben ACDB-ID (11) wie `SPEAKER_MIC_NS` → **Indiz** für DSP-seitige Rauschunterdrückung auch bei UNPROCESSED **[unsicher]**. Stationäres Lüftungsrauschen ist genau das, was NS entfernt → empirischer Stabilitäts-/Linearitätstest pro Quelle ist Pflicht (T11). Laufzeit-Nachweis über `AudioRecordingConfiguration.getClientEffects()/getEffects()` (API 29) [S3]. |
| H4 | Tiefe Terzbänder brauchen Filterbank statt kurzer FFT; Fast vs. Bandmittelung | **Teilweise widerlegt** | Kurze FFT reicht nicht (31,5-Hz-Band ist nur 7,3 Hz breit), aber eine **lange** FFT reicht: Welch mit N = 65536 bei 48 kHz → Δf = 0,73 Hz → ~10 Bins im 31,5-Hz-Band, ~175 Mittelungen in 120 s. Für stationäres Geräusch über 120 s ist das einfacher und testbarer als eine Multirate-IIR-Filterbank. Bandpegel sind Leq über die Messdauer – **keine** Fast-Bewertung pro Band nötig; Fast nur für den Summenpegel (LAFmax/min/L95). Einschränkung: FFT-Bänder sind ideale Rechteckfilter, nicht IEC-61260-Filterformen – für Vergleichszwecke unkritisch. |
| H5 | Bilineare A-Bewertung bei 48 kHz weicht nahe 8 kHz+ ab; Klasse-2-Toleranz | **Bestätigt, aber unkritisch** | Selbst nachgerechnet (scipy, 2.4.3): Fehler 48 kHz: −0,03 dB @4 kHz, −0,22 @6,3 kHz, −0,54 @8 kHz, −1,21 @10 kHz, −2,67 @12,5 kHz; 44,1 kHz: −0,66 @8 kHz. Rimell et al.: bilinearer Entwurf erfüllt Klasse 2 ab fs ≥ 20 kHz, Klasse 1 ab 35 kHz [S8]. Klasse-2-Toleranzwerte aus IEC 61672-1:2013 Tabelle 3 konnten nicht aus Primärquelle bestätigt werden (Norm kostenpflichtig) **[unsicher]**; sie sind für den Filtertest ohnehin falsch gewählt: die Toleranz gilt für das ganze Instrument, nicht für das Digitalfilter. Test daher gegen die exakte analytische Kurve mit engen Grenzen (2.4.3). |
| H6 | FOREGROUND_SERVICE_MICROPHONE erst ab API 34; Android-11-Regeln; targetSdk | **Bestätigt + erweitert** | Ab Android 14 Typ + `FOREGROUND_SERVICE_MICROPHONE` Pflicht [S4]. Android 11: Typ `microphone` im Manifest Pflicht, und ein FGS, der aus dem Hintergrund gestartet wurde, bekommt kein Mikro (while-in-use) [S5]. Unsere Startsequenz (Tap im Vordergrund → FGS) ist zulässig. Aktuelles SDK: AGP 9.5 unterstützt max. API 37 [S6]. **Neu:** Mit targetSdk 37 greift auf Android-17-Geräten Local Network Protection: `ACCESS_LOCAL_NETWORK` (Gruppe NEARBY_DEVICES) muss deklariert **und zur Laufzeit angefragt** werden, sonst ist HA im LAN unerreichbar (TCP-Timeout) [S7]. Auf dem Defy (API 30) ohne Wirkung. Weitere targetSdk-Folgen: Edge-to-Edge erzwungen (≥35), Predictive Back (≥36), `POST_NOTIFICATIONS` Laufzeit (≥33). |
| H7 | Cleartext-HTTP zu HA braucht networkSecurityConfig | **Bestätigt** | Cleartext ist seit targetSdk 28 standardmäßig aus. Da die HA-URL erst zur Laufzeit eingegeben wird, kann `domain-config` den Host nicht kennen → `base-config cleartextTrafficPermitted="true"` plus **In-App-Guard**: `http://` nur für RFC1918/Link-Local/`*.local`/`*.home.arpa`, sonst nur `https://`. |
| H8 | EncryptedSharedPreferences deprecated; Alternative | **Bestätigt** | `androidx.security:security-crypto` ab 1.1.0-alpha07 (April 2025) deprecated; Google empfiehlt SharedPreferences/DataStore + eigener Schlüssel via `KeyGenerator` im `AndroidKeyStore` [S10]. Entscheidung: AES-256-GCM-Key im AndroidKeyStore, Ciphertext in DataStore (2.7). Tink nicht nötig. |
| H9 | Webhook unauthentifiziert; Token-Lebenszyklus widersprüchlich | **Bestätigt + verschärft** | HA-Doku: "A webhook doesn't need a password or a token", ID wie Passwort behandeln; `local_only` Default true, Methoden POST/PUT; HA antwortet immer gleich, damit niemand die Existenz einer ID erkennen kann → **App kann Zustellung nicht bestätigen** [S11]. **Neu:** Ein Nicht-Admin-User ist in HA **kein** Read-only-Zugang – HA hat kein echtes RBAC, Nicht-Admin-Tokens können laut Dev-Doku/Community weiterhin Services aufrufen/States setzen [S12, Community-Berichte, **teils unsicher**]. Das Token auf dem Handy ist also ein starkes Credential. Lebenszyklus-Widerspruch ("am Ende löschen" vs. Dauerbetrieb/Langzeitideen) aufgelöst in 1.3 (C14). |
| H10 | Messmethodik: Abstand/Ausrichtung, Streuung, Gültigkeit Grundgeräusch | **Bestätigt + erweitert** | (a) "Grundgeräusch" ist in der Spec ein **Ort**, gehört aber als Stufe "Aus" an **denselben** Ort und in dieselbe Sitzung (Hintergrund schwankt). (b) Differenz zum Hintergrund muss **energetisch** abgezogen werden, gültig erst ab ΔL ≥ 3 dB (ISO 1996-2-Praxis [unsicher, Sekundärwissen]). (c) Wiederholungen: n ≥ 3, Std-Abw. ausweisen, Unterschied nur "belastbar", wenn größer als die Streuung (2.4.7). (d) Mikro nicht in den Luftstrahl eines Ventils halten (Windgeräusch erzeugt Schein-Tieffrequenz). (e) Nach Stufenwechsel Einschwingzeit des Lüfters abwarten (HA `last_changed` prüfen). (f) Tieffrequente Bänder sind positionsabhängig (Raummoden) → markierte feste Positionen, Stativ. |
| H11 | Referenz-App-Kalibrierung ist unkalibriert; Pegelkalibrator 94 dB | **Bestätigt, Kalibrator verworfen** | Android-Apps sind selbst unkalibriert; selbst die besten iOS-Apps nur im Bereich 65–95 dB SPL geprüft [S9]. Ein 94-dB-Kalibrator passt mechanisch auf ½"-Messmikros, **nicht** auf eine Handy-Mikroöffnung → praktisch unbrauchbar. Besser: geliehenes/gemietetes Klasse-2-Messgerät nebeneinander bei Rosa Rauschen 55–70 dB(A) (gutes SNR). Kernpunkt: Für den eigentlichen Zweck (Vergleich, gleiches Handy, gleiche Quelle) ist **keine** Kalibrierung nötig. |

### 1.2 Eigene Funde

| # | Fund | Folge |
|---|---|---|
| E1 | **Testfehler in Spec §7.1:** "white noise spectrum flat in 1/3 octaves within 1 dB" ist falsch. Weißes Rauschen ist pro Hz flach und steigt in Terzbändern um +1 dB/Band (+3 dB/Oktave). Flach in Terzen ist **Rosa** Rauschen. | Test: Rosa Rauschen flach ±1 dB; Weiß: Bandpegel = 10·lg(B·2σ²/fs) ±0,5 dB. |
| E2 | Mikrofon-Stummschaltung durch das Framework (Anruf, Assistant, anderes Capture) liefert **Nullen statt Fehler** (`isClientSilenced()`, API 29) [S3]. | Recording-Callback überwachen + Digital-Stille-Erkennung → Messung verwerfen. |
| E3 | `AudioRecord` hat keinen Overrun-Zähler. | Overrun über `AudioRecord.getTimestamp()` (Frame-Position vs. Monotonic-Zeit) und Lese-Lücken erkennen. |
| E4 | Spec speichert vermutlich kalibrierte Werte. Dann ist Nachkalibrieren unmöglich. | Rohwerte in dBFS + Offset getrennt speichern; Anzeige = roh + Offset. |
| E5 | Bänder < 100 Hz: Handy-MEMS haben Hochpass, CDD-Flachheit nur 100 Hz–4 kHz [S1]. | Bänder < 100 Hz im Diagramm als "unsicher" schraffieren; Brummen kann unterschätzt werden. |
| E6 | HA-Stufe kann sich während der Messung ändern (Zeitplan!). | Start-/End-State vergleichen; bei Wechsel Flag, aus Gruppierung ausschließen. |
| E7 | Werte am Systemgrundpegel sind keine Messfehler, sondern Information ("Gerät leiser als X"). | Statt Ablehnung: Anzeige als Obergrenze "≤ X dB(A)". Ablehnen nur bei Clipping/Stille/Overrun. |
| E8 | "≥ 3 dB = deutlich hörbar" ist überzogen. Faustregel: ~1 dB Labor-Unterschiedsschwelle, 3 dB wahrnehmbar, 5 dB deutlich, 10 dB doppelt so laut [Faustregel, **unsicher**]. | Stufen: ≥3 "wahrnehmbar", ≥5 "deutlich", ≥10 "dominant". |
| E9 | Projektpfad enthält "ä" (`Lärmwerk`). AGPs Nicht-ASCII-Pfadprüfung betrifft nach Kenntnis nur Windows **[unsicher]**. | T00 baut sofort; bei Problemen Repo-Ordner `laermwerk` verwenden. |
| E10 | Lokale Maschine hat Android-SDK (`~/Android`, Plattformen bis android-35, Build-Tools 36.0.0), JDK 21, und das Defy hängt per USB an (`ZY32CVNR2B`). | Lokal bauen statt Homeserver (Entscheidung D1); `platforms;android-37` nachinstallieren. |
| E11 | Spec "single module" verhindert nicht, dass DSP versehentlich Android-APIs importiert. | Zwei Gradle-Module: `:dsp` (reines Kotlin/JVM) + `:app`. Schnelle JVM-Tests, keine Android-Abhängigkeit erzwungen. |
| E12 | Ergebnis liegt bis "Speichern" nur im Speicher → Prozesstod (Screen aus, Speicherdruck) verliert die Messung. | Ergebnis sofort als `DRAFT` in Room; Speichern = Status `SAVED`, Verwerfen = löschen. |

### 1.3 Verbindliche Spec-Änderungen

- **C1** Ort "Grundgeräusch" entfällt. Hintergrund = Stufe **"Aus"** am selben Ort. Vergleich nutzt die zeitlich nächste "Aus"-Messung desselben Orts (≤ 60 min, sonst Hinweis "Hintergrund veraltet").
- **C2** Audioformat: `ENCODING_PCM_FLOAT` anfordern, Fallback `ENCODING_PCM_16BIT`; 48 kHz, Fallback 44,1 kHz; mono. Gespeichert: Quelle, Rate, Encoding, effektive Bit-Auflösung.
- **C3** Quellenwahl: `UNPROCESSED` nur wenn Property `"true"`, sonst `VOICE_RECOGNITION`. Nie `MIC`/`DEFAULT`/`VOICE_COMMUNICATION`. Kalibrierung und Systemgrundpegel gelten pro (Quelle, Rate, Encoding).
- **C4** Messdauer 30–300 s (Default 120 s), Countdown 5–30 s (Default 10 s). Erste 1,0 s nach Start werden verworfen (Einschwingen Filter/Detektor).
- **C5** L95/LAFmin aus LAF-Werten im 100-ms-Raster (statt 1-s-Blöcken). Zusätzlich 10-s-Block-Leq für Stabilitätsprüfung.
- **C6** Terzspektrum: 25 Hz–10 kHz berechnen (n = −16…10), 31,5 Hz–8 kHz anzeigen; Z-bewertete Band-Leq speichern, A-bewertete abgeleitet; Bänder < 100 Hz als "unsicher" markiert.
- **C7** Tonanzeige zweistufig: Schmalband-Peak (Frequenz, Prominenz) + Terz-Tonalitätsflag (2.4.5).
- **C8** Ablehnen nur bei Clipping, Digital-Stille/Silencing, Overrun, Abbruch. "Zu leise" wird **nicht** abgelehnt, sondern als Obergrenze ausgewiesen (E7).
- **C9** Neuer Ablauf "Ruhemessung" (Systemgrundpegel pro Quelle) und Hinweis, solange keine existiert.
- **C10** Hintergrundabzug energetisch mit ΔL-Regeln, Hörbarkeitsstufen nach E8; Unterschiede nur "belastbar" bei Signifikanz (2.4.7).
- **C11** Datenmodell nach 2.5 (Rohwerte + Offset, Start-/End-HA-State, Flags, Status DRAFT/SAVED, Geräte-/Formatinfos).
- **C12** Kalibrierung: optional; Methoden "Klasse-2-Gerät" (empfohlen) oder "Referenz-App" (als grob gekennzeichnet); bei 55–70 dB(A) mit Rosa Rauschen, nicht im leisen Bereich. Ohne Kalibrierung: Anzeige "dB(A) relativ".
- **C13** Secrets (Token, Webhook-ID) per AndroidKeyStore-AES-GCM verschlüsselt in DataStore; aus Backups ausgeschlossen; nie geloggt.
- **C14** Token-Lebenszyklus: gilt für die Dauer der Messkampagne; App hat "Token löschen"; Stefan widerruft das Token in HA am Kampagnenende bzw. sofort bei Handyverlust. Langzeit-Logging (Spec §10) braucht dann ein neues Token.
- **C15** targetSdk/compileSdk 37 inkl. `ACCESS_LOCAL_NETWORK` (Laufzeitanfrage nur auf API ≥ 37).
- **C16** Zwei Gradle-Module `:dsp` + `:app` (E11).
- **C17** Spec §7.1-Testfall weißes Rauschen ersetzt (E1).
- **C18** Webhook-Push ist "best effort"; Zustellung wird in HA (Logbuch) verifiziert, nicht in der App.
- **C19** Mess-Hilfe in der App: Stativ, feste markierte Positionen, ≥ 1 m Wandabstand, nicht in den Luftstrahl, Türen/Fenster zu, Störquellen aus, nach Stufenwechsel ≥ 2 min warten, Reihenfolge Aus → Stufen → Aus.

---

## 2. Technische Entscheidungen

### 2.1 Architektur

```
:dsp  (Kotlin/JVM, keine Android-Abhängigkeit)
  fft/  Fft.kt (radix-2, DoubleArray)       filter/  Biquad.kt, SosCascade.kt, AWeighting.kt
  level/ FastDetector.kt, LevelAccumulator.kt, Percentiles.kt
  spectrum/ ThirdOctaveBands.kt, WelchAccumulator.kt, ToneDetector.kt
  analysis/ MeasurementAnalyzer.kt, MeasurementResult.kt, Validity.kt, Comparison.kt
  testsignals/ (nur testFixtures/test) Sine, WhiteNoise, PinkNoise (seeded)
:app  (Android, Compose)
  audio/    AudioSourceSelector, AudioCapture, EffectsReport
  service/  MeasurementService (FGS microphone), MeasurementController (StateFlow)
  data/     Room (entities, dao, db), SettingsRepository (DataStore), SecretStore (Keystore)
  ha/       HaClient (OkHttp), HaStateReader, WebhookPusher, UrlGuard
  ui/       home, measure, result, compare, loudmark, calibration, settings, help, diagnostics
  export/   CsvExporter, JsonExporter, ShareHelper (FileProvider)
  AppContainer.kt (manuelle DI, keine Hilt)
```

- Single-Activity, Navigation Compose (typsichere Routen via kotlinx.serialization), ViewModels pro Screen.
- Manuelle DI über `AppContainer` in `Application` – weniger Build-Komplexität, für kleine Modelle leichter.
- Diagramme mit Compose `Canvas` (keine Chart-Library).
- Package/App-ID: `de.sprobst.laermwerk` (änderbar).

### 2.2 Toolchain und Libraries (Stand 2026-12-19, in T00 gegen Release-Seiten verifizieren)

| Komponente | Version | Quelle/Anmerkung |
|---|---|---|
| AGP | 9.5.3 | [S6]; max API 37; built-in Kotlin (kein `kotlin-android`-Plugin) [S13] |
| Gradle | 9.6.0 | Minimum für AGP 9.5 [S6] |
| JDK | 17+ (lokal 21 vorhanden) | |
| Kotlin (KGP) | 2.4.x (aktuellstes stabiles Patch-Release) | 2.4.0 am 2026-06-03 [S14]; AGP 9.5 bringt KGP 2.2.10 als Minimum mit, wird über das Compose-Compiler-Plugin auf die deklarierte Version ausgerichtet [S13] |
| Compose Compiler | `org.jetbrains.kotlin.plugin.compose` = Kotlin-Version | |
| Compose BOM | 2026.12.00 | [S15] |
| KSP | 2.3.x (neueste) | seit 2.3.0 nicht mehr an Kotlin-Version gekoppelt; 2.3.13 hatte Regression bei paralleler Ausführung → neueste Version nach 2.3.13 wählen [S16] |
| Room | 2.8.5 (stabil) | [S17]; Room 3.0 nur Alpha mit neuem Paket `androidx.room3` → **nicht** verwenden |
| DataStore Preferences, Lifecycle/ViewModel-Compose, Navigation Compose, Activity Compose, Core-KTX | jeweils neueste stabile | bei T00 aus Release-Seiten |
| kotlinx-serialization-json, kotlinx-coroutines | neueste stabile | |
| OkHttp + MockWebServer | neueste stabile 5.x | nur HA |
| Tests | JUnit 5 (`:dsp`), JUnit 4 + Robolectric (`:app`-JVM), AndroidX Test + UiAutomator (Gerät) | |
| SDK | compileSdk 37, targetSdk 37, minSdk 30 | `sdkmanager "platforms;android-37"` lokal nachinstallieren |

### 2.3 Audio-Pipeline

1. **Quellenwahl** (`AudioSourceSelector`): `UNPROCESSED` wenn `AudioManager.getProperty(PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED) == "true"`, sonst `VOICE_RECOGNITION`. Override in den Einstellungen (Diagnose).
2. **Format**: Versuche in dieser Reihenfolge (48000, FLOAT), (48000, 16BIT), (44100, FLOAT), (44100, 16BIT); erste Kombination, bei der `getMinBufferSize > 0` und `AudioRecord.state == STATE_INITIALIZED`. Puffer = max(minBuf × 4, 0,5 s).
3. **Effekte**: Für die Session-ID jeweils `AutomaticGainControl`, `NoiseSuppressor`, `AcousticEchoCanceler`: `isAvailable()` → `create()` → `setEnabled(false)` → Status merken → `release()` nach Messende. Zusätzlich nach Start `AudioManager.activeRecordingConfigurations` auswerten: `getClientEffects()`, `getEffects()`, `getFormat()` (tatsächliches Device-Format) → als `effectsJson` speichern.
4. **Lesen**: dedizierter Thread (`THREAD_PRIORITY_AUDIO`), `read(..., READ_BLOCKING)` in 4800-Frame-Blöcken (100 ms). Verarbeitung inline (Kosten: 3 Biquads/Sample + alle 0,68 s eine FFT 65536 – auf Snapdragon 662 unkritisch); Live-Wert per `StateFlow` 10 Hz.
5. **Überwachung**: `registerAudioRecordingCallback` → `isClientSilenced()` ⇒ Abbruch `SILENCED`. `getTimestamp(TIMEBASE_MONOTONIC)` alle 1 s: Abweichung Frames-gelesen vs. Zeit > 50 ms ⇒ `OVERRUN`. Rückgabe < 0 von `read()` ⇒ `CAPTURE_ERROR`.
6. **Effektive Auflösung** (bei FLOAT): Anteil Samples, deren `x × 32768` nicht ganzzahlig ist; > 1 % ⇒ "> 16 bit", sonst "16 bit (konvertiert)". Speichern.

### 2.4 DSP-Design (`:dsp`)

#### 2.4.1 Konventionen
- Alle Berechnungen in `Double`. Eingang normiert auf ±1,0 (16 bit: `s / 32768.0`).
- Pegel: `L = 10·log10(mean(x²))` in **dBFS(RMS)**; Vollaussteuerungs-Sinus = −3,01 dBFS. (AES17 würde +3,01 setzen; der Kalibrieroffset absorbiert das.) Sinus Amplitude A → `20·log10(A/√2)`.
- Angezeigter Pegel = dBFS + Kalibrieroffset (falls vorhanden).

#### 2.4.2 Clipping / Stille
- 16 bit: Sample == 32767 oder −32768 ⇒ geclippt. Float: |x| ≥ 0,999 ⇒ geclippt. Ein geclipptes Sample im Messfenster ⇒ `CLIPPED` (Ablehnung).
- Digital-Stille: Block-RMS < −120 dBFS über ≥ 1 s **oder** > 50 % exakte Nullen ⇒ `DIGITAL_SILENCE` (Ablehnung).

#### 2.4.3 A-Bewertung (IEC 61672-1 analytisch, bilinear)
Analoge Übertragungsfunktion mit f1 = 20,598997 Hz, f2 = 107,65265 Hz, f3 = 737,86223 Hz, f4 = 12194,217 Hz, A1000 = 1,9997 dB:

```
A(f) [dB] = 20·log10( f4²·f⁴ / ((f²+f1²)·sqrt((f²+f2²)(f²+f3²))·(f²+f4²)) ) + A1000
H(s) = k·s⁴ / ((s+ω1)²(s+ω4)²(s+ω2)(s+ω3)),  ωi = 2π·fi,  k = ω4²·10^(A1000/20)
```
Bilinear (ohne Prewarping) → 3 Biquads. Referenz-Koeffizienten (scipy `bilinear_zpk` + `zpk2sos`, als Testorakel; Format `[b0,b1,b2,a0,a1,a2]`):

```
fs = 48000
[2.3430179229951345e-01, 4.6860358459902690e-01, 2.3430179229951345e-01, 1.0, -2.2455845805977914e-01, 1.2606625271546396e-02]
[1.0, -2.0, 1.0, 1.0, -1.8938704947230707e+00, 8.9515976909466166e-01]
[1.0, -2.0, 1.0, 1.0, -1.9946144559930215e+00, 9.9462170701408426e-01]
fs = 44100
[2.5574112520425774e-01, 5.1148225040851547e-01, 2.5574112520425774e-01, 1.0, -1.4053608242071078e-01, 4.9375976155402032e-03]
[1.0, -2.0, 1.0, 1.0, -1.8849012174287920e+00, 8.8642147181616737e-01]
[1.0, -2.0, 1.0, 1.0, -1.9941388812663283e+00, 9.9414746944453092e-01]
```
Pole bei 0,9946 → zwingend `Double`, Direktform II transponiert. Implementierung: allgemeine Funktion `designAWeighting(fs)` (bilinear aus Pol/Nullstellen), Test vergleicht mit obigen Koeffizienten (rel. 1e-9) und mit `A(f)`.
Testgrenzen (Filter allein): |Fehler| ≤ 0,05 dB für 20 Hz–4 kHz; ≤ 0,3 dB @ 6,3 kHz; ≤ 0,6 dB @ 8 kHz (48 k) bzw. ≤ 0,7 dB (44,1 k). Erwartete Ist-Fehler siehe H5.

#### 2.4.4 Zeitbewertung, Kennwerte
- Fast: `y[n] = y[n−1] + α·(xA[n]² − y[n−1])`, `α = 1 − exp(−1/(fs·τ))`, τ = 0,125 s (α = 1,66653e−4 @48 k; 1,81389e−4 @44,1 k).
- LAF-Abtastung alle 100 ms nach Verwerfen der ersten 1,0 s. LAFmax/LAFmin = Max/Min, **L95** = 5. Perzentil (lineare Interpolation) dieser Werte, zusätzlich L10/L90 (billig).
- LAeq = 10·lg(Σ xA² / N) über das Messfenster (ohne erste 1 s).
- 10-s-Block-LAeq; `UNSTABLE`-Warnung wenn max − min > 3 dB.
- Fast-Abklingrate als Test: 10·lg(e)/τ = 34,7 dB/s.

#### 2.4.5 Terzbänder (Welch) und Ton
- Mitten (Basis 10, IEC 61260-1): `fm = 1000·10^(n/10)`, n = −16…10; Grenzen `fm·10^(±1/20)`. Nominal: 25, 31.5, 40, 50, 63, 80, 100, 125, 160, 200, 250, 315, 400, 500, 630, 800, 1k, 1.25k, 1.6k, 2k, 2.5k, 3.15k, 4k, 5k, 6.3k, 8k, 10k.
- Welch: N = 65536, Hann, Hop N/2, auf dem **unbewerteten** Signal. `P_k = c·|X_k|² / (fs·Σw²)`, c = 2 außer k = 0 und k = N/2. Bandleistung = Σ P_k·Δf·Überlappungsanteil(Bin [k−½, k+½]·Δf mit Bandgrenzen). `L_Z,band = 10·lg(Bandleistung)` dBFS. A-Band = Z-Band + A(fm exakt).
- A-Korrekturen an exakten Mitten (dB): n=−16: −44.70, −15: −39.44, −14: −34.63, −13: −30.23, −12: −26.19, −11: −22.50, −10: −19.14, −9: −16.10, −8: −13.35, −7: −10.87, −6: −8.63, −5: −6.61, −4: −4.81, −3: −3.23, −2: −1.90, −1: −0.82, 0: 0.00, 1: +0.59, 2: +0.98, 3: +1.20, 4: +1.27, 5: +1.20, 6: +0.97, 7: +0.55, 8: −0.12, 9: −1.11, 10: −2.49.
- **Schmalband-Peak**: auf der gemittelten PSD (log). Kandidat k = lokales Maximum; Prominenz = 10·lg(P_k) − Median(10·lg P) im Fenster ±⅓ Oktave um k ohne ±3 Bins. Frequenz per parabolischer Interpolation über log-PSD (k−1, k, k+1). Suchbereich 25 Hz–8 kHz; gemeldet wird der Peak mit höchster Prominenz, wenn ≥ 6 dB.
- **Terz-Tonalitätsflag**: Band überragt **beide** Nachbarn um ≥ 15 dB (25–125 Hz), ≥ 8 dB (160–400 Hz), ≥ 5 dB (500 Hz–10 kHz) – Verfahren nach ISO 1996-2 (informativer Anhang) [Werte aus Sekundärwissen, **unsicher**; als Konstanten zentral, leicht änderbar].

#### 2.4.6 Systemgrundpegel und Gültigkeit
- "Ruhemessung": Quelle/Rate/Encoding-spezifisch, nachts, Lüftung aus, Fenster zu; gespeichert als `SystemFloor` (LAeq + Z-Bandpegel). Das ist eine **Obergrenze** des Systemrauschens.
- Pro Messung: `ΔF = LAeq − L_floor`. ΔF < 3 dB ⇒ `NEAR_FLOOR`: Anzeige "≤ L_floor + 3 dB(A) (an der Messgrenze)", in Vergleichen als Obergrenze. Bänder mit Z-Band − Floor-Band < 3 dB grau.
- Ohne Ruhemessung ⇒ `NO_FLOOR_REFERENCE` (Hinweis-Banner).
- Flags (Bitmaske): `CLIPPED`, `DIGITAL_SILENCE`, `SILENCED`, `OVERRUN`, `CAPTURE_ERROR`, `ABORTED` (Ablehnung) | `NEAR_FLOOR`, `NO_FLOOR_REFERENCE`, `UNSTABLE`, `HA_LEVEL_CHANGED`, `HA_UNKNOWN`, `LEVEL_RECENTLY_CHANGED`, `UNCALIBRATED` (Warnung).

#### 2.4.7 Vergleichsstatistik (`Comparison.kt`)
- Gruppenmittel energetisch: `L̄ = 10·lg((1/n)·Σ 10^(Li/10))`; Streuung `s` = Stichproben-Std-Abw. der Li (dB); n und s immer anzeigen; n < 3 ⇒ Hinweis "zu wenige Wiederholungen".
- Hintergrundabzug: `ΔL = L_tot − L_bg`. ΔL < 3 dB ⇒ "Gerätanteil nicht bestimmbar (≤ L_tot − 3 dB)"; 3 ≤ ΔL ≤ 10 ⇒ `L_dev = 10·lg(10^(L_tot/10) − 10^(L_bg/10))`; ΔL > 10 ⇒ `L_dev ≈ L_tot`.
- Hörbarkeitsstufen auf ΔL: ≥ 3 "wahrnehmbar", ≥ 5 "deutlich", ≥ 10 "dominant".
- "Belastbar" nur, wenn |ΔL| ≥ 2·sqrt(s1²/n1 + s2²/n2) (≈95 %); sonst "innerhalb der Streuung".

### 2.5 Datenmodell (Room 2.8.5, `exportSchema = true`, Schema unter `app/schemas/`)

```
Measurement(id PK, status [DRAFT|SAVED], startedAt, endedAt, durationS (effektiv),
  placeId, positionNote?, levelChosen, haStatus [OK|UNKNOWN|UNAUTHORIZED|TIMEOUT|UNREACHABLE|DISABLED],
  haLevelStart?, haLevelEnd?, relVentStart?, relVentEnd?, bypassStart?, bypassEnd?, haLevelLastChanged?,
  laeqDbfs, lafmaxDbfs, lafminDbfs, l10Dbfs, l90Dbfs, l95Dbfs, calibrationOffsetDb?, calibrationId?,
  spectrumZJson (Array<Double> n=-16..10), blockLeqJson, peakHz?, peakProminenceDb?, tonalBandsJson,
  floorLaeqDbfs?, flags (Int), audioSource, sampleRate, encoding, effectiveBits, effectsJson,
  deviceModel, appVersion, note?)
LoudMark(id, at, placeId?, rating? 1..5, haStatus, haLevel?, relVent?, bypass?, note?)
Place(id, name, sortOrder, builtIn)          // Defaults: Gerät, Zuluft-Ventil, Abluft-Ventil, Schlafzimmer
Calibration(id, audioSource, sampleRate, encoding, offsetDb, method [CLASS2_METER|REFERENCE_APP], reference, at, active)
SystemFloor(id, audioSource, sampleRate, encoding, laeqDbfs, spectrumZJson, at, measurementId)
```
Migrationen: ab Version 1 explizit (`AutoMigration` wo möglich), kein `fallbackToDestructiveMigration`.

### 2.6 Service-Lifecycle

- **Start**: Tap "Messung starten" (Activity im Vordergrund) → Permission-Check `RECORD_AUDIO` (und `POST_NOTIFICATIONS` ab 33) → `ContextCompat.startForegroundService()` → in `onStartCommand` sofort `ServiceCompat.startForeground(id, notif, FOREGROUND_SERVICE_TYPE_MICROPHONE)`. Countdown läuft **im Service** (übersteht Rotation/Activity-Neuaufbau).
- HA-State-Abfrage (Start) parallel zum Countdown; AudioRecord startet beim Countdown-Ende (kein Mikro-Zugriff vorher nötig).
- **Zustand**: `MeasurementController` (App-Singleton im `AppContainer`) mit `StateFlow<MeasurementState>`: `Idle | Countdown(sLeft) | Running(elapsedS, liveLafDb) | Finished(measurementId) | Failed(reason)`. ViewModels sammeln nur; kein Bound Service.
- **Wake-Lock**: `PARTIAL_WAKE_LOCK` mit Timeout = Dauer + Countdown + 60 s, nur Countdown/Running. Bildschirm: `keepScreenOn` in der Compose-View während Countdown/Running.
- **Ende**: Analyzer `finish()` → HA-State (Ende) → Insert `DRAFT` → `Finished(id)` → `stopForeground(REMOVE)` + `stopSelf()`. Ergebnis-Screen lädt aus Room (übersteht Prozesstod).
- **Abbruch**: Notification-Action "Abbrechen", Zurück-Button im Mess-Screen mit Rückfrage, Silencing/Overrun → `Failed`.
- Manifest: `<service android:name=".service.MeasurementService" android:exported="false" android:foregroundServiceType="microphone"/>`; Permissions `RECORD_AUDIO`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MICROPHONE`, `POST_NOTIFICATIONS`, `WAKE_LOCK`, `INTERNET`, `ACCESS_LOCAL_NETWORK`.

### 2.7 Home Assistant und Secrets

- **Lesen**: `GET {base}/api/states/{entity_id}`, Header `Authorization: Bearer <token>`; 200 → `state`, `attributes`, `last_changed`; 401 → `UNAUTHORIZED`; 404 → Entity falsch (in "Verbindung testen" anzeigen); Timeouts connect 3 s / read 5 s → `TIMEOUT`/`UNREACHABLE` [S18]. Messung läuft immer weiter (`HA_UNKNOWN`).
- Konfigurierbar: Entity für Stufe, rel. Lüftung %, Bypass, optional Temperaturen; Level-Mapping (HA-State-String → Aus/Reduziert/Normal/Party). Echte Entity-IDs bestätigt Stefan bzw. ein HA-Agent nach Freigabe (T24).
- **Webhook** (optional, Toggle, Default aus): `POST {base}/api/webhook/{id}`, `Content-Type: application/json`, Body `{type, at, place, level, laeq, lamax, peak_hz, rel_vent, calibrated, valid}`. Ergebnis nur "gesendet/Netzwerkfehler" (C18).
- **UrlGuard**: `http://` nur für 10/8, 172.16/12, 192.168/16, 169.254/16, `*.local`, `*.home.arpa`; sonst `https://` erzwingen. `res/xml/network_security_config.xml`: `base-config cleartextTrafficPermitted="true"` (Begründung: Host erst zur Laufzeit bekannt; Guard ersetzt die Domain-Liste).
- **Android 17**: `ACCESS_LOCAL_NETWORK` vor dem ersten HA-Zugriff anfragen (nur API ≥ 37); bei Ablehnung HA deaktivieren mit Hinweis.
- **SecretStore**: `KeyGenParameterSpec("laermwerk_secrets", PURPOSE_ENCRYPT|PURPOSE_DECRYPT)`, `BLOCK_MODE_GCM`, `ENCRYPTION_PADDING_NONE`, 256 bit, ohne User-Auth. Gespeichert: Base64(IV ‖ Ciphertext) in DataStore. Bei `AEADBadTagException`/fehlendem Key (z. B. nach Restore) → Secret als "nicht gesetzt" behandeln. `android:allowBackup="false"` (einfachste Lösung, Daten sind exportierbar). Token/ID nie loggen, im UI nur maskiert.

---

## 3. Umsetzungsplan

### 3.0 Gemeinsame Präambel (jedem Briefing voranstellen)

```
Repo: /home/spro/development/Lärmwerk (Git). Plan: docs/ANALYSIS-AND-PLAN.md – lies nur die im Briefing genannten Abschnitte.
Regeln: Code/Kommentare/Commits Englisch. Dateien nur mit Write/Edit (kein Heredoc/cat >). Absolute Pfade,
`git -C /home/spro/development/Lärmwerk ...` statt cd-Ketten. Builds/Tests synchron: `/home/spro/development/Lärmwerk/gradlew -p /home/spro/development/Lärmwerk <task>`.
Keine Secrets lesen/schreiben, keine Home-Assistant-Änderungen, keine neuen Dependencies außer den im Briefing genannten.
Fertig = Akzeptanzkriterien selbst ausgeführt und grün. Danach ein Commit pro Task (Message: "<Task-ID>: <summary>").
Rückmeldung (max. 10 Zeilen): geänderte Dateien, Testergebnis, Abweichungen vom Plan.
```

### 3.1 Taskliste

Legende Modell: **H** = haiku, **S** = sonnet, **O** = opus.

| ID | Task | Abh. | Modell |
|---|---|---|---|
| T00 | Projektgerüst, Toolchain, CLAUDE.md, settings | – | S |
| T01 | DSP-Basis: FFT, Biquad/SOS, Testsignale | T00 | S |
| T02 | A-Bewertung | T01 | S |
| T03 | Zeitbewertung & Kennwerte, Clipping/Stille | T02 | S |
| T04 | Terzbänder via Welch | T01 | **O** |
| T05 | Tonerkennung | T04 | S |
| T06 | MeasurementAnalyzer + Validity | T03, T05 | **O** |
| T07 | Vergleichsstatistik | T01 | H |
| R1 | Review `:dsp` | T06, T07 | **O** |
| T08 | Audio-Capture + Quellenwahl + Diagnose-Ausgabe | T00 | **O** |
| T09 | MeasurementService + Controller | T06, T08, T12 | **O** |
| T10 | Manifest, Permissions, Network-Security, Backup | T00 | S |
| T11 | Geräte-Probe Defy (Quelle/NS/Linearität) | T08, T10 | S |
| T12 | Room-Datenschicht | T00 | H |
| T13a | SecretStore (Keystore) | T00 | S |
| T13b | Settings (DataStore + Screen) | T13a, T12 | H |
| T14 | App-Shell: Theme, Navigation, Home, Mess-Setup | T12 | H |
| T15 | Mess- und Ergebnis-Screen inkl. Spektrum | T09, T14 | S |
| T16 | "Zu laut"-Markierung | T14 | H |
| T17 | Ruhemessung + Kalibrierung | T15 | S |
| T18 | Hilfe-/Genauigkeits-Screen | T14 | H |
| T19 | Vergleichs-Screen | T07, T15 | S |
| T20 | Export CSV/JSON | T12 | H |
| T21 | HaClient + UrlGuard | T13a | S |
| T22 | HA-Integration (Messung, Mark, Settings-Test) | T21, T15, T16 | S |
| T23 | Webhook-Push | T21 | H |
| T24 | HA-Seite: Entity-IDs + Automation-Entwurf (nach Freigabe) | Freigabe Stefan | S |
| T25 | E2E auf dem Defy + Bericht | alle App-Tasks | S |
| R2 | Abschluss-Review (Standards + Spec) | T25 | **O** |

Parallelisierbar nach T00: Strang A (T01–T07, R1), Strang B (T08, T10, T12, T13a). T11 früh einplanen – sein Ergebnis kann die Quellenwahl ändern.

### 3.2 Task-Briefings

**T00 – Projektgerüst (S)** – *Begründung: Versionsabgleich AGP 9.5/built-in Kotlin/KSP ist fehleranfällig.*
Ziel: Baubares Leerprojekt. Lies 2.1, 2.2. `git init`; Gradle-Wrapper 9.6.0; `gradle/libs.versions.toml`; Module `:dsp` (`org.jetbrains.kotlin.jvm`, JUnit 5) und `:app` (AGP 9.5.x, kein `kotlin-android`-Plugin, Compose-Plugin, KSP, compileSdk/targetSdk 37, minSdk 30, App-ID `de.sprobst.laermwerk`, leere `MainActivity` mit Compose-Text). Versionen gegen developer.android.com/kotlinlang/GitHub-KSP-Releases prüfen. `sdkmanager "platforms;android-37"` falls fehlend (`/home/spro/Android`). Dateien: `CLAUDE.md` (Projektregeln, Verweis auf diesen Plan), `.claude/settings.json` (allow: `./gradlew *`, `adb devices`, `adb shell getprop *`, `adb shell dumpsys *`, `adb exec-out screencap *`, `adb install *`), `.gitignore` (inkl. `local.properties`, `*.env*`).
Akzeptanz: `gradlew :dsp:test :app:assembleDebug` grün; `gradlew --version` zeigt 9.6.0; `git status` sauber nach Commit.

**T01 – DSP-Basis (S)**
Ziel: `:dsp` Grundbausteine. Lies 2.4.1. Dateien: `fft/Fft.kt` (iterative radix-2 complex FFT, In-place auf zwei `DoubleArray`, N Zweierpotenz; `realForward(x): Pair<re,im>`), `filter/Biquad.kt` (DF-II-transponiert, Double), `filter/SosCascade.kt`, `util/Db.kt` (`powerToDb`, `dbToPower`, `rmsDb`), Testsignal-Generatoren unter `src/test` (Sinus, Weiß seeded `java.util.Random`, Rosa via FFT-Formung 1/√f, normiert auf Ziel-RMS).
Akzeptanz (`gradlew :dsp:test`): FFT vs. naive DFT N=1024 max. Abs.-Fehler < 1e-9; Parseval (Σx² = Σ|X|²/N) rel. < 1e-12; Biquad-Identität (b=[1,0,0]) liefert Eingang; Sinus A=1 → −3,010 dB ±0,001; Rosa-Generator: Steigung der PSD −10 dB/Dekade ±0,5.

**T02 – A-Bewertung (S)**
Ziel: `filter/AWeighting.kt`: `designAWeighting(fs: Int): SosCascade` (Pole/Nullstellen aus 2.4.3, bilinear ohne Prewarp, Gain auf erste Sektion), `aWeightingDb(f: Double)` (analytisch). Lies 2.4.3 vollständig (enthält Referenzkoeffizienten).
Akzeptanz: Koeffizienten für 48 k/44,1 k stimmen mit den Referenzwerten auf rel. 1e-9 (Paarung der Sektionen beachten: Sektion mit Nullstellen bei z=−1 zuerst); Frequenzgang (aus Koeffizienten an 31,5/63/100/1k/4k/6,3k/8k Hz) innerhalb der Grenzen aus 2.4.3; 1-kHz-Sinus durch Filter (nach 0,5 s Einschwingen) ändert Pegel um < 0,02 dB.

**T03 – Zeitbewertung & Kennwerte (S)**
Ziel: `level/FastDetector.kt`, `level/LevelAccumulator.kt` (LAeq, 10-s-Blöcke), `level/Percentiles.kt`, `level/SignalGuards.kt` (Clipping 16 bit/Float, Digital-Stille). Lies 2.4.2, 2.4.4.
Akzeptanz: Sinus 1 kHz A=0,1 → LAeq = −23,01 ±0,05 dB; Signal 60 s bei −20 dB + 60 s bei −40 dB → LAeq = 10·lg((10^−2+10^−4)/2) ±0,05; Fast-Abklingen nach Abschalten 34,7 ±1 dB/s; Fast-Anstieg auf Sprung erreicht −1 dB nach τ·ln(1/(1−10^−0,1)) = 0,197 s ±0,01; L95 einer bekannten Verteilung (Rampe) korrekt; ein Sample 32767 → `CLIPPED`; 2 s Nullen → `DIGITAL_SILENCE`.

**T04 – Terzbänder via Welch (O)** – *Begründung: Skalierung, Bin-Gewichtung an Bandgrenzen und Leakage sind subtil; Fehler hier verfälschen still alle Spektren.*
Ziel: `spectrum/ThirdOctaveBands.kt` (n=−16…10, exakte Mitten/Grenzen, Nominalnamen, A-Korrekturen aus 2.4.5), `spectrum/WelchAccumulator.kt` (Streaming: `push(samples)`, N=65536 Hann, Hop N/2, `psd(): DoubleArray`, `bandLevelsZ(): DoubleArray`). Lies 2.4.1, 2.4.5.
Akzeptanz: Parseval: Summe aller Binleistungen vs. Zeitbereichs-RMS (Weiß, 30 s) ±0,1 dB; Rosa Rauschen 120 s: Bänder 31,5 Hz–8 kHz flach ±1 dB; Weiß: jedes Band = 10·lg(B·2σ²/fs) ±0,5 dB; Sinus 1 kHz A=0,1: 1-kHz-Band = −23,01 ±0,1 dB, Nachbarbänder ≥ 25 dB tiefer; Sinus 31,5 Hz landet im 31,5-Hz-Band ±0,2 dB; Summe A-Bänder (Rosa) vs. LAeq aus T03 ±0,5 dB; 120 s @48 k verarbeiten < 5 s auf JVM.

**T05 – Tonerkennung (S)**
Ziel: `spectrum/ToneDetector.kt`: Schmalband-Peak + Terz-Tonalitätsflag gemäß 2.4.5 (Schwellen als Konstanten).
Akzeptanz: Rosa Rauschen + 120-Hz-Sinus (+20 dB über PSD-Niveau) → peakHz 120 ±0,5, Prominenz ≥ 15 dB, Flag für 125-Hz-Band nur wenn Terzbedingung erfüllt; reines Rosa → kein Peak ≥ 6 dB, kein Flag; zwei Töne (120 Hz, 1 kHz) → stärkerer gemeldet, beide in Liste.

**T06 – MeasurementAnalyzer (O)** – *Begründung: Integrationskern, definiert Gültigkeitssemantik für App und Vergleich.*
Ziel: `analysis/MeasurementAnalyzer.kt` (Konstruktor: fs, encoding, floor?: SystemFloorRef; `process(FloatArray, count)` und `process(ShortArray, count)`; `liveLafDb()`; `finish(): MeasurementResult`), `MeasurementResult.kt` (alle Felder aus 2.5, die DSP liefert), `Validity.kt` (Flags-Bitmaske aus 2.4.6, `isRejected`). Verwirft erste 1,0 s; berechnet effektive Bit-Auflösung (2.3 Pkt. 6).
Akzeptanz: synthetische 120-s-Szenarien → erwartete Werte/Flags: (1) Rosa −40 dBFS: LAeq plausibel ±0,2 vs. Einzelmodule, kein Flag; (2) mit einem Clip-Sample → `CLIPPED`, `isRejected`; (3) Pegel 1 dB über Floor → `NEAR_FLOOR`; (4) Pegelsprung 10 dB nach 60 s → `UNSTABLE`; (5) Short- und Float-Pfad liefern identische Ergebnisse (±0,01 dB) für dieselben Daten; (6) Echtzeitfaktor: 120 s Audio in < 3 s JVM.

**T07 – Vergleichsstatistik (H)** – *Begründung: reine Formeln aus 2.4.7, gut testbar.*
Ziel: `analysis/Comparison.kt`: `energeticMean(levels)`, `stdDev(levels)`, `backgroundCorrection(lTot, lBg): Correction` (sealed: NotDeterminable(upperBound) / Corrected(lDev) / Negligible(lTot)), `audibility(deltaL)`, `isRobust(m1,s1,n1,m2,s2,n2)`. Lies 2.4.7.
Akzeptanz: energeticMean(30, 40) = 37,40 ±0,01; backgroundCorrection(35, 33) → NotDeterminable(32); (40, 35) → Corrected(38,35 ±0,01); (50, 35) → Negligible; audibility-Grenzen 2,99/3,0/5,0/10,0; isRobust-Fälle mit s=0 und s=2.

**R1 – Review `:dsp` (O)**
Ziel: Unabhängige Prüfung von `:dsp` gegen 2.4 (Formeln, Skalierung, Tests prüfen wirklich das Behauptete, Double-Präzision, Streaming-Grenzfälle Blockgrenzen). Nur Befundliste + kleine Fixes mit Test.
Akzeptanz: `gradlew :dsp:test` grün; Befundliste in Commit-Message bzw. Rückmeldung.

**T08 – Audio-Capture (O)** – *Begründung: Geräteabhängiges Verhalten, Threads, Effekte, Silencing/Overrun.*
Ziel: `audio/AudioSourceSelector.kt`, `audio/AudioCapture.kt` (Thread, Formatfallback, Effekte deaktivieren, Recording-Callback, Timestamp-Overrun-Check, liefert Blöcke per Callback/Channel), `audio/EffectsReport.kt` (serialisierbar), `ui/diagnostics/DiagnosticsScreen.kt` minimal (Text: Property UNPROCESSED, gewählte Quelle/Format, Effekte, `getFormat()` Device-Format, Mikrofon-Infos via `AudioManager.microphones`, Live-dBFS). Lies 2.3 vollständig.
Akzeptanz: `gradlew :app:assembleDebug` + Robolectric-/Unit-Tests für Selector-Logik (Property true/null, Formatfallback-Reihenfolge mit gefakter Probe-Funktion); auf dem Defy: Diagnose-Screen per adb screencap zeigt Quelle/Format/Effekte; Logcat ohne Exceptions.

**T09 – MeasurementService + Controller (O)** – *Begründung: FGS-Regeln, Lifecycle, Prozesstod-Robustheit.*
Ziel: `service/MeasurementService.kt`, `service/MeasurementController.kt`, `service/MeasurementNotification.kt`; Integration Analyzer (T06) + Capture (T08) + Insert DRAFT (T12). HA zunächst über Interface `HaStateSource` mit No-op-Implementierung (T22 ersetzt). Lies 2.6, 2.4.6.
Akzeptanz: Unit-Tests Controller-State-Maschine (Fake-Capture, Fake-Clock): Countdown→Running→Finished, Abbruch, Silencing→Failed; Gerät (Defy, adb): 30-s-Messung starten, nach 5 s `adb shell input keyevent 26` (Screen aus), Messung endet, DRAFT in DB (`adb shell run-as de.sprobst.laermwerk ls databases`), Notification sichtbar während Lauf (`adb shell dumpsys notification | grep laermwerk`), Rotation während Countdown bricht nicht ab.

**T10 – Manifest/Permissions/Netz (S)**
Ziel: Manifest-Permissions/Service gemäß 2.6; `res/xml/network_security_config.xml` (2.7); `allowBackup=false`; `ui/permissions/PermissionGate.kt` (Compose: RECORD_AUDIO mit Erklärung + Link zu App-Einstellungen bei dauerhafter Ablehnung; POST_NOTIFICATIONS ab 33; ACCESS_LOCAL_NETWORK nur ab 37, ausgelöst erst bei HA-Nutzung).
Akzeptanz: `gradlew :app:lintDebug` ohne Errors; `aapt2 dump xmltree` bzw. `apkanalyzer manifest print` zeigt Permissions/Service-Typ; Robolectric-Test: Gate zeigt Erklärung, wenn Permission fehlt.

**T11 – Geräte-Probe Defy (S)** – *Agent führt Messreihen per adb aus, keine App-Logik.*
Ziel: Faktenbasis für Quellenwahl. Mit Diagnose-Screen/Debug-Intent: (1) UNPROCESSED-Property, Formate, Effekte notieren; (2) PC-Lautsprecher spielt Rosa Rauschen (`uv run` + numpy erzeugt WAV im Scratchpad, Wiedergabe `paplay`) 120 s konstant, Handy 30 cm davor, je Quelle UNPROCESSED/VOICE_RECOGNITION: 10-s-Block-Leq-Drift ≤ 0,5 dB (sonst NS-Verdacht); (3) Linearität: 3 Stufen à −10 dB → gemessene Differenzen 10 ±1 dB; (4) Ruhemessung nachts ist Stefans Teil (TODO). Ergebnis `docs/device-defy.md` + Empfehlung Quelle.
Akzeptanz: Datei mit Messtabellen und klarer Empfehlung; bei NS-Verdacht für beide Quellen Eintrag in "Offene Punkte".

**T12 – Room-Datenschicht (H)** – *Begründung: Schema vollständig vorgegeben, Boilerplate.*
Ziel: Entities/DAOs/`LaermwerkDatabase` (Version 1, `exportSchema=true`, `room { schemaDirectory("$projectDir/schemas") }`), TypeConverter für Enums, Repository-Klassen mit `Flow`-Abfragen (Measurements nach Ort/Stufe, LoudMarks, Places, aktive Calibration/SystemFloor pro (Quelle, Rate, Encoding)). Default-Places beim Erstellen einfügen. Lies 2.5.
Akzeptanz: Robolectric-DAO-Tests (In-Memory): Insert/Update DRAFT→SAVED, Löschen, Flow emittiert nach Insert, Default-Places vorhanden; `app/schemas/.../1.json` existiert und ist committet.

**T13a – SecretStore (S)** – *Begründung: Kryptodetails (GCM-IV, Fehlerpfade) dürfen nicht falsch sein.*
Ziel: `data/SecretStore.kt` (Interface + `KeystoreSecretStore`), Keys `HA_TOKEN`, `WEBHOOK_ID`; set/get/clear; Fehlerbehandlung nach 2.7.
Akzeptanz: Instrumentierter Test auf dem Defy (`connectedDebugAndroidTest --tests *SecretStore*`): Roundtrip, zwei Schreibvorgänge erzeugen verschiedene IVs, korrumpierter Ciphertext → `null` statt Crash, clear entfernt; Unit-Test mit Fake-Cipher für die Base64/IV-Kodierung.

**T13b – Settings (H)**
Ziel: `data/SettingsRepository.kt` (DataStore: HA-URL, Entities, Level-Mapping, Dauer 30–300, Countdown 5–30, Webhook-Toggle), `ui/settings/SettingsScreen.kt` (Felder, Token/Webhook-ID maskiert mit "Ändern"/"Löschen" über SecretStore, Orte bearbeiten via Place-DAO).
Akzeptanz: Unit-Tests für Bereichsgrenzen (Dauer 29 → abgelehnt); Robolectric-Compose-Test: Token-Feld zeigt nie Klartext; App startet, Settings-Screen per adb screencap.

**T14 – App-Shell (H)**
Ziel: Material-3-Theme, Navigation (Routen: Home, MeasureSetup, Measuring, Result/{id}, Compare, LoudMark, Calibration, Settings, Help, Diagnostics), Home (Buttons "Messung", "Zu laut", "Vergleich", letzte Messungen), MeasureSetup (Ort-Auswahl, Stufe-Auswahl inkl. "wie in HA" mit Platzhalter, Dauer-Anzeige, Start). Deutsche Strings in `strings.xml`. Edge-to-Edge (`enableEdgeToEdge()`, Scaffold-Insets).
Akzeptanz: Build grün; Compose-UI-Test (Robolectric): Navigation Home→Setup→zurück; Screenshot Home auf dem Defy.

**T15 – Mess- und Ergebnis-Screen (S)**
Ziel: Measuring-Screen (Countdown groß, laufender LAF-Wert, Restzeit, Abbrechen, `keepScreenOn`), Result-Screen (LAeq/LAFmax/LAFmin/L95 mit "relativ"/"kalibriert"-Label, Validitäts-Banner gemäß Flags, Obergrenzen-Darstellung bei NEAR_FLOOR, Terzbalken Canvas 31,5 Hz–8 kHz mit Z/A-Umschalter, <100 Hz schraffiert, Floor-graue Bänder, Peak-Hinweis, HA-State Start/Ende, Quelle/Format/Effekte einklappbar; Buttons Speichern/Verwerfen/Wiederholen). Lies 2.4.6, 2.5, 2.6.
Akzeptanz: Compose-Tests mit Fake-Results für jede Flag-Kombination (Ablehnung zeigt Fehlertext und keinen Speichern-Button); auf dem Defy: echte 30-s-Messung, Screenshots von Measuring und Result.

**T16 – "Zu laut"-Markierung (H)**
Ziel: Dialog vom Home: optional Ort, optional Bewertung 1–5, Notiz; speichert `LoudMark` (HA-State via `HaStateSource`, zunächst No-op). Liste der Markierungen.
Akzeptanz: Robolectric-Test: Speichern ohne Optionen erzeugt Eintrag mit Zeitstempel; Liste zeigt ihn.

**T17 – Ruhemessung + Kalibrierung (S)**
Ziel: Calibration-Screen mit zwei Abläufen: (a) "Ruhemessung" = normale Messung mit Marker → `SystemFloor` für aktuelle (Quelle, Rate, Encoding); (b) "Kalibrieren": 30-s-Messung bei Rosa Rauschen, Eingabe Referenz-dB(A) + Methode → `offset = ref − LAeq_dBFS`; Anzeige aktiver Kalibrierung, Warnung bei Methode REFERENCE_APP. Lies 1.3 C9/C12, 2.4.6.
Akzeptanz: Unit-Test Offset-Rechnung; Kalibrierung gilt nur für passende (Quelle, Rate, Encoding); Ergebnis-Screen wechselt von "relativ" auf "kalibriert" (Compose-Test).

**T18 – Hilfe-Screen (H)**
Ziel: Statischer Text: Genauigkeitsaussage (Spec §6, angepasst: Vergleich ja, Grenzwertnachweis nein, Messgrenze ~28–34 dB(A) typisch), Messanleitung C19, Bedeutung der Flags und Hörbarkeitsstufen.
Akzeptanz: Build grün; Screenshot; alle Flags aus 2.4.6 im Text erklärt (Unit-Test prüft, dass jeder Flag-Name einen String-Eintrag hat).

**T19 – Vergleichs-Screen (S)**
Ziel: Tabelle + Balken: Gruppen (Ort × Stufe) nur SAVED & nicht abgelehnt & ohne HA_LEVEL_CHANGED; je Gruppe L̄, s, n; ΔL zum passenden "Aus" (C1), Gerätanteil, Hörbarkeitsstufe, "belastbar"-Markierung; Schnellansicht "Stufe X: alle Orte". Nutzt `Comparison.kt`. Lies 2.4.7, 1.3 C1/C10.
Akzeptanz: ViewModel-Unit-Tests mit Fake-Repository (Gruppierung, Ausschlüsse, Hintergrund-Zuordnung ≤ 60 min, Obergrenzen bei NEAR_FLOOR); Screenshot mit Testdaten auf dem Defy (Debug-Menü "Testdaten einfügen", nur Debug-Build).

**T20 – Export (H)**
Ziel: `export/CsvExporter.kt` (`;`-getrennt, Dezimalkomma, ISO-8601, UTF-8 mit BOM; Measurements und LoudMarks getrennt), `export/JsonExporter.kt` (kotlinx.serialization, Punkt-Dezimal, alle Felder inkl. Spektrum), Teilen via `FileProvider` + `Intent.ACTION_SEND`.
Akzeptanz: Unit-Tests: Header-Zeile exakt, Escaping von `;`/Anführungszeichen in Notizen, JSON-Roundtrip; Share-Intent per Robolectric geprüft.

**T21 – HaClient + UrlGuard (S)**
Ziel: `ha/UrlGuard.kt`, `ha/HaClient.kt` (OkHttp; `getState(entityId): HaResult`), Fehler-Mapping (2.7). Lies 2.7.
Akzeptanz: MockWebServer-Tests: 200 parst state/attributes/last_changed; 401 → UNAUTHORIZED; 404 → ENTITY_NOT_FOUND; Verzögerung > Timeout → TIMEOUT; Verbindung verweigert → UNREACHABLE; UrlGuard-Tabelle (http://192.168.1.5 ok, http://example.com abgelehnt, https://example.com ok, http://ha.local ok).

**T22 – HA-Integration (S)**
Ziel: `ha/HaStateReader.kt` implementiert `HaStateSource` (Stufe, rel. %, Bypass, last_changed; Level-Mapping), eingebunden in Service (Start parallel zum Countdown, Ende), LoudMark, MeasureSetup ("wie in HA" zeigt aktuellen Wert), Settings "Verbindung testen"; Flags `HA_LEVEL_CHANGED`, `LEVEL_RECENTLY_CHANGED` (< 120 s), `HA_UNKNOWN`; ACCESS_LOCAL_NETWORK-Anfrage ab API 37.
Akzeptanz: Unit-Tests mit Fake-Client (Stufenwechsel → Flag; HA aus → Messung trotzdem gespeichert mit HA_UNKNOWN); Gerät: Messung mit absichtlich falscher URL und falschem Token läuft durch, Banner sichtbar (Screenshot).

**T23 – Webhook-Push (H)**
Ziel: `ha/WebhookPusher.kt`: nach Speichern bzw. LoudMark, nur wenn Toggle an; Payload nach 2.7; Status "gesendet/fehlgeschlagen" am Datensatz (kein Retry-Queue).
Akzeptanz: MockWebServer: Pfad `/api/webhook/<id>`, Methode POST, Content-Type JSON, Payload-Felder exakt; Toggle aus → kein Request.

**T24 – HA-Seite (S, erst nach Freigabe durch Stefan)** – *nutzt Skill `home-assistant-skills:home-assistant-best-practices`.*
Ziel: Echte Entity-IDs ermitteln (lesend), Vorschlag Webhook-Automation (Logbuch-Eintrag + Counter-Helper, `local_only: true`, nur POST, Payload-Validierung per Condition) als Dokument `docs/ha-automation-proposal.md`; Anlage in HA **nur** nach expliziter Freigabe.
Akzeptanz: Dokument mit Entity-Tabelle; nach Freigabe: Test-POST erzeugt Logbuch-Eintrag (von Stefan/Agent im HA-Logbuch geprüft).

**T25 – E2E Defy + Bericht (S)**
Ziel: Skript `scripts/e2e-defy.sh` (Gerätecheck via `~/development/WorkflowAnalyser/scripts/adb-device-check.sh`, `gradlew :app:installDebug`, `adb shell pm grant` für RECORD_AUDIO/POST_NOTIFICATIONS, Start via `am start`, UiAutomator-Instrumented-Tests für Flow Messung 30 s → Speichern → Vergleich, Screen-off, Rotation, HA unerreichbar/Token falsch, Screenshots via `adb-device-check.sh --screencap`). Bericht `docs/verification-report.md` mit Screenshots und offenen Punkten.
Akzeptanz: Skript läuft end-to-end mit Exit 0; Bericht enthält alle Punkte aus Abschnitt 4.1.

**R2 – Abschluss-Review (O)**
Ziel: Skill `code-review` gegen Basis-Commit von T00; Spec-Abgleich gegen 1.3 und Abschnitt 4. Nur Befunde + Fix-Tasks (an H/S delegierbar).
Akzeptanz: Befundliste ohne offene "High".

**Zählung:** haiku 8 (T07, T12, T13b, T14, T16, T18, T20, T23) · sonnet 15 (T00, T01, T02, T03, T05, T10, T11, T13a, T15, T17, T19, T21, T22, T24, T25) · opus 6 (T04, T06, T08, T09, R1, R2).

---

## 4. Verifikationsplan

### 4.1 Automatisiert (vom Agenten)
- `gradlew :dsp:test` – alle DSP-Akzeptanztests (T01–T07), inkl. korrigiertem Weiß-/Rosa-Test (E1).
- `gradlew :app:testDebugUnitTest` (Robolectric: DAO, ViewModels, Compose-UI, Exporter, HaClient mit MockWebServer), `gradlew :app:lintDebug`.
- Gerät Defy (USB `ZY32CVNR2B` oder WiFi-ADB): vorher `~/development/WorkflowAnalyser/scripts/adb-device-check.sh [addr]` (Sperrzustand!); `gradlew :app:connectedDebugAndroidTest` (SecretStore, Service-Lifecycle, UiAutomator-Flow); Screenshots `adb exec-out screencap -p > file.png` bzw. `adb-device-check.sh --screencap <file>`.
- Service-Lifecycle: Start, Screen aus (`input keyevent 26`), Rotation (`settings put system accelerometer_rotation 0; settings put system user_rotation 1`), Abbruch per Notification, Prozess-Kill während Ergebnis (`am kill` nach Ende → DRAFT noch da).
- Akustische Gerätetests mit PC-Lautsprecher (T11): NS-Drift, Linearität, Clipping-Erkennung (laut), "Zu leise"-Pfad (Lautsprecher aus → NEAR_FLOOR erst nach Ruhemessung).
- HA-Fehlerpfade: falsche URL, falsches Token, Timeout (MockWebServer + Gerät mit ungültiger IP).

### 4.2 Nur Stefan (TODO-Liste, nicht blockierend)
1. HA: Nicht-Admin-User `laermwerk` anlegen, Long-Lived-Token erzeugen, in der App eintragen (bewusst: nicht read-only, H9); am Kampagnenende Token widerrufen.
2. HA: Webhook-Automation (T24) freigeben; danach einen Test-Push im Logbuch prüfen.
3. Ruhemessung nachts (Lüftung aus, Fenster zu) je Raum einmal – legt den Systemgrundpegel fest.
4. Kalibrierung: Klasse-2-Gerät leihen/mieten **oder** Referenz-App-Vergleich (grob) – siehe D3.
5. Abnahme-Checkliste (kurz): pro Ort (Gerät, Zuluft-, Abluft-Ventil, Schlafzimmer) Folge Aus → Reduziert → Normal → Party → Aus mit je 3 × 120 s auf Stativ; Vergleichs-Screen ansehen; ein "Zu laut"-Tap; ein CSV-Export auf den PC.

---

## 5. Offene Entscheidungen für Stefan

| # | Frage | Optionen | **Empfehlung** |
|---|---|---|---|
| D1 | Wo bauen? | (a) lokal auf diesem PC (SDK, JDK 21, Defy per USB vorhanden), Push zu Gitea/GitHub; (b) Homeserver wie in Spec | **(a) lokal** – Gerät hängt hier, kürzester Testzyklus; Homeserver nur als Remote. |
| D2 | HA-Zustand lesen? | (a) Token eines Nicht-Admin-Users in der App (nicht read-only!); (b) nur Webhook-Push, HA hängt State beim Empfang selbst an, App zeigt keinen HA-State | **(a)** mit Kampagnen-Lebenszyklus (C14) – Korrelation direkt in der App ist der Hauptnutzen; Risiko durch Keystore, kein Backup, Widerruf begrenzt. |
| D3 | Kalibrierreferenz | (a) Klasse-2-Gerät leihen/mieten; (b) Referenz-App; (c) keine, nur relativ | **(c) für den Start, (a) falls absolute Werte gebraucht werden** – der Vergleichszweck braucht keine Kalibrierung; (b) nur als "grob". |
| D4 | HA-URL | (a) `http://<LAN-IP>:8123` mit In-App-Guard; (b) interne HTTPS-URL | **(a)**, außer es existiert bereits eine interne HTTPS-URL. |
| D5 | Umfang v1 | (a) inkl. Webhook-Push (T23/T24); (b) Push und HA-Dashboard-Kachel später | **(a) Push in v1 (Toggle, Default aus), Dashboard-Kachel später.** |

---

## Quellen
- [S1] Android CDD 11, 5.4 Audio Recording (5.4.1 Raw, 5.4.2 Voice Recognition): https://android.googlesource.com/platform/compatibility/cdd/+/refs/tags/android-11.0.0_r19/5_multimedia/5_4_audio-recording.md
- [S2] MediaRecorder.AudioSource (UNPROCESSED "behaves like DEFAULT otherwise"): https://developer.android.com/reference/android/media/MediaRecorder.AudioSource
- [S3] AudioRecordingConfiguration (`isClientSilenced`, `getClientEffects`, `getEffects`, API 29): https://developer.android.com/reference/android/media/AudioRecordingConfiguration
- [S4] Foreground service types (microphone, while-in-use): https://developer.android.com/develop/background-work/services/fgs/service-types
- [S5] Android 11 FGS camera/microphone: https://developer.android.com/about/versions/11/privacy/foreground-services
- [S6] AGP 9.5 Release Notes (Gradle 9.6.0, max API 37, 9.5.3): https://developer.android.com/build/releases/gradle-plugin
- [S7] Local network permission (Android 17, ACCESS_LOCAL_NETWORK): https://developer.android.com/privacy-and-security/local-network-permission
- [S8] Rimell, Mansfield, Paddan: Design of digital filters for frequency weightings (A and C), Ind Health 2015;53(1):21–27: https://pmc.ncbi.nlm.nih.gov/articles/PMC4331191/
- [S9] Kardous, Shaw: Evaluation of smartphone sound measurement applications, JASA 2014;135(4):EL186: https://pubmed.ncbi.nlm.nih.gov/25236152/ , NIOSH-Blog: https://cdc.gov/niosh/bulletin/2014/sound-app.html
- [S10] androidx.security.crypto (deprecated, Empfehlung KeyStore): https://developer.android.com/reference/androidx/security/crypto/package-summary
- [S11] HA Webhook-Trigger: https://www.home-assistant.io/triggers/webhook/
- [S12] HA Auth-Permissions (Dev-Doku): https://developers.home-assistant.io/docs/auth_permissions ; Community "Read-only access to API": https://community.home-assistant.io/t/read-only-access-to-api/522340
- [S13] Migrate to built-in Kotlin (AGP 9): https://developer.android.com/build/migrate-to-built-in-kotlin
- [S14] Kotlin 2.4.0 released: https://blog.jetbrains.com/kotlin/2026/06/kotlin-2-4-0-released/
- [S15] Compose BOM mapping: https://developer.android.com/develop/ui/compose/bom/bom-mapping
- [S16] KSP Releases: https://github.com/google/ksp/releases
- [S17] Room Release Notes: https://developer.android.com/jetpack/androidx/releases/room
- [S18] HA REST API: https://developers.home-assistant.io/docs/api/rest/
- Geräteeigene Fakten (Defy): per `adb shell` gelesen am 2026-12-19: `ro.board.platform=bengal`, `/vendor/etc/audio_policy_configuration.xml`, `/vendor/etc/audio_effects.xml`, `/vendor/etc/audio_platform_info.xml`.
- Eigene Rechnung A-Filter: scipy `bilinear_zpk`/`zpk2sos`/`sosfreqz` (Skript im Session-Scratchpad, Werte in 2.4.3).
