# Device probe: Motorola Defy (Android 11, API 30, ADB ZY32CVNR2B)

Status 2026-12-19: **partial**. Only series (1) was measured, and only for `VOICE_RECOGNITION`.
Series (2) and (3) could not be run, series (4) belongs to Stefan. Details under "Not measurable".

## Method

- Build: clean worktree at commit 77e33f9 (`:app:assembleDebug`), installed with `adb install -r`, RECORD_AUDIO granted via `pm grant`.
- Diagnostics screen started with
  `am start -n de.sprobst.laermwerk/.MainActivity --es screen diagnostics --es diag_source <SRC> --ez diag_autostart true`.
  The screen was visible (Wachwerk parental control had released the app).
- Screenshot: `/tmp/claude-1000/s/831161586909/scratchpad/diag_vr.png` (VOICE_RECOGNITION running).

## Series 1: property, format, effects

| Item | Value |
|---|---|
| `PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED` | **false** |
| Source used | VOICE_RECOGNITION |
| Format actually opened | 48000 Hz, FLOAT, buffer 96000 B |
| Device format / client format | 48000 Hz, encoding 4 (FLOAT), channelMask 16 (mono) for both |
| AGC | not available |
| NS | available, created, `enabled=false` after `setEnabled(false)` |
| AEC | available, created, `enabled=false` after `setEnabled(false)` |
| Client/device effects (`activeRecordingConfigurations`) | both lists empty |
| Input device | built-in mic (type 15), `builtin_mic_1`, silenced=false |
| Raw level, quiet room, 5 s | leq1s about -54 dBFS (first second), live display -51 dBFS then -73 dBFS (room noise varies) |

Consequence: the plan's rule 2.3 (UNPROCESSED only if the property is "true") selects
`VOICE_RECOGNITION` on this device automatically. The NS/AEC objects can be created and disabled
(framework level). The empty effect lists show that no framework effect is active; they do **not**
prove that the vendor HAL/DSP applies no noise suppression (see H3 in the plan: same ACDB ID
as `SPEAKER_MIC_NS`, indication only).

## Series 2 (NS drift, 120 s pink noise) and 3 (linearity): NOT measured

- The PC has no playback hardware: `aplay -l` reports "no soundcards found", PipeWire only has a
  dummy sink ("Schein-Ausgabe"), `pactl`/`paplay` are not installed. A speaker-to-microphone
  test with the PC is therefore impossible.
- Fallback attempt: play the pink-noise WAV on the phone itself (split screen with a music app).
  `tinyplay` is denied for the shell user; the app route was abandoned because it changes the
  stimulus into phone-speaker-to-own-mic (non-flat, near field, speaker limiter), which would not
  answer the NS/linearity question and would have been mislabelled as such.
- Ambient-noise run (120 s per source, UNPROCESSED and VOICE_RECOGNITION) was started, but the
  device screen timed out and the **PIN lock screen engaged**. The app was suspended (only the
  2 logcat lines of the first seconds exist). The lock screen was not bypassed. Ambient noise
  is also not a constant stimulus, so a drift value from it would have had little meaning anyway.
- Prepared and reusable: `/tmp/claude-1000/s/831161586909/scratchpad/gen.py` (numpy; writes
  `pink120.wav` and `lin.wav`, 3 x 30 s at 0/-10/-20 dB; may be cleared by cleanup).
  Neither WAV was played.

## Recommendation

- **Source: VOICE_RECOGNITION** (automatic, because the UNPROCESSED property is false; matches 2.3).
  Format 48 kHz FLOAT works. Effects are disabled in the framework.
- UNPROCESSED can still be forced in the diagnostics override, but without the property the OS
  falls back silently (plan H3), so it gives no extra information.
- NS suspicion by the HAL cannot be confirmed or excluded with this data.

## Open points

1. NS drift and linearity for VOICE_RECOGNITION (and UNPROCESSED override) remain open, needing
   either a PC with a speaker (30 cm, pink noise, 120 s, then 3 steps of -10 dB) or an external
   sound source. Per plan: no NS verdict for either source yet, treat NS as "suspected, unverified".
2. Quiet-room night measurement (series 4) is Stefan's TODO.
3. For unattended probes: the phone must stay unlocked (e.g. `svc power stayon true` after one
   manual unlock, or longer screen timeout), otherwise runs end in the PIN lock screen.

## NS-Drift-Messung 2026-12-19

- Source: pink noise played by Stefan from an external speaker (constant), phone about 30 cm in front.
  Level not controlled, no reference SPL.
- Conditions: diagnostics screen, VOICE_RECOGNITION, 48 kHz FLOAT, device unlocked (`stayon true`),
  120 s from log (`LaermwerkDiag leq1s_dbfs`, 129 values logged, first 120 used). The installed app was
  the earlier local debug build, not the v0.1.0 release APK (see below).
- Leq per 10 s block (dBFS): -38.6, -40.8, -40.0, -40.5, -40.5, -41.1, -40.9, -40.1, -39.8, -40.9, -39.3, -39.6.
- Mean level (energetic): -40.1 dBFS. Std of block Leq 0.71 dB, std of 1 s values 1.64 dB.
  First 60 s vs last 60 s: -40.16 vs -40.04 dBFS.
- Drift (max-min of 12 blocks): **2.42 dB**. By the criterion (<= 0.5 dB) this is "NS suspected".
- Assessment: criterion formally failed. But the series has no monotonic trend (halves equal within
  0.12 dB), the largest deviation is the first block (-38.6), the rest fluctuates by about +-1 dB.
  This pattern fits an uncontrolled source/room (speaker pink noise, 1 s values with 1.6 dB std)
  at least as well as adaptive suppression. Neither confirmed nor excluded.
- Limits: single run, source not verified to be stationary (no reference mic), no frozen-level
  check, no second source (UNPROCESSED falls back anyway). Linearity (3 steps of -10 dB) not
  done, only Stefan changes the volume. A repeat with a steadier source or longer run would be needed.
- v0.1.0 release APK: sha256 OK, but `adb install -r` failed with `INSTALL_FAILED_UPDATE_INCOMPATIBLE`
  (signature differs from the installed debug build). Not uninstalled (data kept), so the Downloads
  export ("In Downloads speichern") could not be checked; the installed build only has the share
  sheet export.

## Limits of this evidence

Single device, single 5 s sample at a quiet room level, no acoustic reference, no SPL calibration.
Only the framework state and formats are established, not the signal path behaviour.

## Downloads export on release v0.1.0 (2026-12-19, later)

- Backed up app data via `run-as ... tar`, uninstalled the debug-signed build (CI and local debug keystores differ),
  installed release APK `v0.1.0` (sha256 OK), restored `databases/` and `files/datastore/`. Data intact (3 recent
  measurements, "5 unbestätigte Messungen" shown).
- "In Downloads speichern": toast "3 Dateien in Download/Laermwerk gespeichert"; files on device:
  `laermwerk-<ts>.json`, `laermwerk-messungen-<ts>.csv`, `laermwerk-markierungen-<ts>.csv`. CSV has `purpose`,
  `placeName`; JSON has `exportInfo` (appVersion 0.1.0). Result: **passed**.
- Note (corrected below): CI-signed APKs do NOT update each other in place, see v0.1.1.

## Release v0.1.1 on the Defy (2026-12-19)

- `adb install -r` of v0.1.1 failed with `INSTALL_FAILED_UPDATE_INCOMPATIBLE`: the runner generates a new debug keystore per
  run, so every CI APK has its own signature. Same procedure as for v0.1.0 (backup via `run-as tar`, uninstall, install,
  restore); data intact.
- One-tap "Zu laut" on Home (R2 L1): toast shown, mark appears at once as "ohne Ort"; tapping the entry opens the dialog,
  Schlafzimmer + rating 3 saved, timestamp unchanged. Result: **passed**. The test mark (20:52) remains in the app data.
- Lasting fix: a fixed signing keystore as GitHub secret (see `docs/RELEASE.md`); needs Stefan's decision.

## Release v0.1.2: live spectrogram (2026-12-19)

- Installed via backup / uninstall / install / restore (see v0.1.1). A 30 s measurement at the Defy shows the scrolling
  third-octave "Soundteppich" (31.5 Hz .. 8 kHz, newest column right, colour relative to the loudest cell): after 16 s about
  half the width is filled, low frequencies dominate the room noise. The measurement ends normally and the draft result is
  shown (LAeq -46.5 dB(A) relative); this test draft remains among the unconfirmed measurements.
- Not checked yet: look with a real signal (tone/pink noise) and in landscape.



## v0.2.0 / v0.2.1 (K1) auf dem Defy, 2026-12-20
- Installiert über Sichern, Deinstallieren, Installieren, Zurückspielen (CI-APK hat neue Signatur); danach `pm grant android.permission.RECORD_AUDIO`.
- Home (uiautomator + Screenshot): Statuskarte „Lüftungsgerät · Normal, 1 dB unter „Aus““, großes „Zu laut“, „Messung starten“, Verlauf mit Differenzen; Ort „Gerät“ heißt jetzt „Lüftungsgerät“ (Umbenennung beim Öffnen der DB, Daten blieben erhalten).
- Messscreen: ganze dB mit Hinweis „Vergleichswert (dB, unkalibriert)“, Soundteppich 200 dp mit Farbskala.
- Ergebnis: Notizfelder da, „Position“ getippt und mit Speichern übernommen. Fehler in v0.2.0: ein Entwurf bekam keine Differenz („Noch kein Vergleich“, obwohl ein gespeichertes „Aus“ existierte); in v0.2.1 behoben und am Gerät bestätigt („2 dB unter „Aus““ bei Aus/Normal ohne echte Stufenänderung, also nur Rauschen).

## v0.3.0 (K2: Messreihe, Room v3) auf dem Defy, 2026-12-20
- Gleicher Weg (Sichern, Deinstallieren, Installieren, Zurückspielen, `pm grant RECORD_AUDIO`). Migration 2 -> 3 auf echten Daten: `PRAGMA user_version` = 3, Tabellen `series` und `change` vorhanden, alle 13 alten Messungen unverändert (`seriesId` NULL), Home zeigt den Verlauf wie vorher.
- Messreihe: Setup-Screen (Ort, Position, umgekehrte Reihenfolge, „15 Messungen, etwa 15 Minuten“), Start zeigt „0 von 15“ mit dem Hinweis, die Lüftung auf „Aus“ zu stellen; Countdown, „Messung läuft: 24 von 60 s“, danach automatisch gespeichert („1 von 15“, „Messung 2 von 3“, kein Stufenwechsel-Hinweis). Nach `am force-stop` und Neustart bietet Home „Messreihe fortsetzen“ mit demselben Stand an. „Reihe beenden“ setzt den Zustand ABORTED, die gespeicherte Messung bleibt im Verlauf.
- Export nach Downloads (`adb pull`): `formatVersion` 2, `appVersion` 0.3.0, Messung mit `seriesId` 1 und `seriesStep` 0 (SAVED), `series` mit Zustand ABORTED, Ort, Position „Test K2“ und 5 Planschritten. Leere Listen werden erst ab dem Folgecommit immer geschrieben (`encodeDefaults`).
- Nicht geprüft: ganze Reihe über alle Stufen (nur der erste Lauf), Stufenwechsel-Hinweis auf dem Gerät, abgelehnter Lauf auf dem Gerät (nur per Test), Querformat.
- Testdaten von mir auf dem Defy: eine gespeicherte Aus-Messung aus der Reihe (20.12., 10:54, Position „Test K2“) und die abgebrochene Reihe.


## v0.3.1 (Pegel und Soundteppich im Reihen-Screen) auf dem Defy, 2026-12-20

- Installation per Sichern, Deinstallieren, Installieren, Zurueckspielen; SHA-256 der Release-APK geprueft, `versionName` 0.3.1, Datenbank erhalten.
- Reihe gestartet, Lauf 1 (Aus, 60 s) gefahren: der Screen zeigt waehrend des Laufs die grosse Zahl (unkalibriert beschriftet), den Soundteppich mit Farbskala und den Lauffortschritt. Lauf wurde automatisch gespeichert (1 von 15), Reihe danach beendet (ABORTED).
- Nicht geprueft: weitere Laeufe, Stufenwechsel, Querformat. Es gibt zwei Fortschrittsbalken (Reihe und Lauf) ohne Beschriftung.

## v0.4.0 (K3: PDF-Bericht) auf dem Defy, 2026-12-20

- Installation per Sichern, Deinstallieren, Installieren, Zurueckspielen; SHA-256 geprueft, Daten erhalten.
- Mehr > Bericht zeigt Vorschau (Zeitraum, Aussagestufe A, Satz je Ort, Pflichtsaetze, VORLAEUFIG-Hinweis). Speichern legt `Download/Laermwerk/laermwerk-bericht-<Zeitstempel>.pdf` ab.
- Per `adb pull` geprueft: `pdfinfo` = 1 Seite, 595 x 842 pts (A4), Producer Skia/PDF; `pdftotext` liefert den vollstaendigen Text (Skia schreibt durchsuchbaren Text, damit ist die offene Frage aus D2 beantwortet). Wort „Gutachten“ steht nur im Pflichtsatz. Keine negativen dBFS-Zahlen, keine Notizen, keine IDs.
- Nicht geprueft: mehrseitiger Bericht (nur 1 Seite Testdaten), PdfRenderer-Vorschau (gibt es noch nicht), Teilen, Querformat.

## v0.4.1 (Bericht-Vorschau per PdfRenderer) auf dem Defy, 2026-12-21

- Das Defy ist jetzt unter `192.168.0.122:5555` erreichbar (vorher ID ZY32CVNR2B). Beim ersten Versuch war das Backup 0 Bytes gross, weil die alte ID nicht mehr existierte; deshalb wurde nichts deinstalliert, das Backup wurde wiederholt (330 KB, DB enthalten) und erst dann neu installiert.
- Installation per Sichern, Deinstallieren, Installieren, Zurueckspielen; SHA-256 geprueft, `versionName` 0.4.1, Daten erhalten.
- Mehr > Bericht zeigt die gerenderte PDF-Seite (Screenshot geprueft): Satz „unterscheidet sich nicht von Aus“, Methode, Pflichtsaetze, Anhang, Fusszeile „Seite 1 von 1“.
- Nicht geprueft: mehrseitige Vorschau am Geraet (Seitenaufteilung nur per JVM-Test), Speichern aus v0.4.1 (Speichern wurde mit v0.4.0 geprueft), Teilen.

## v0.5.0 (K3b: Aenderungen, Vorher/nachher) auf dem Defy, 2026-12-21

- Defy per WLAN-ADB `192.168.0.122:5555`; Backup 330 KB mit DB geprueft, SHA-256 geprueft, Daten nach der Neuinstallation erhalten.
- Mehr > Aenderungen: Eintrag „Schalldaempfer_eingebaut“ (adb input text ersetzt Leerzeichen durch Unterstriche) gespeichert, Feld wird geleert, Eintrag steht mit Datum in der Liste.
- Nach 17:04 zwei Messungen (Aus und Normal, je 30 s) gefahren und gespeichert. Bericht zeigt den Abschnitt „Vorher / nachher“ („vorher ±0 dB, nachher −18 dB, Aenderung −18 dB“), im gespeicherten PDF per `pdftotext` bestaetigt (1 Seite A4).
- Die Zahlen sind Testunsinn: Die „Normal“-Messung war nur Raumrauschen und leiser als die „Aus“-Messung (Streuung der Aus-Gruppe ±9,8 dB, weil meine Testmessungen verschieden laut waren). Der Bericht nennt das trotzdem „nicht wahrnehmbar“; siehe CLAUDE.md (negative ΔL).
- Nicht geprueft: Aenderung ohne Messungen auf einer Seite (nur per Modelltest), mehrere Aenderungen, Loeschen/Bearbeiten (gibt es nicht).

## v0.5.1 (Loeschen, negative Delta) auf dem Defy, 2026-12-21

- Backup 446 KB mit DB geprueft, SHA-256 geprueft, Neuinstallation und Rueckspielen, `versionName` 0.5.1, Daten erhalten.
- Mehr > Aenderungen: „Loeschen“ fragt nach („Aenderung loeschen?“); nach Bestaetigung steht „Noch keine Aenderung eingetragen.“
- Verlauf (Alle Messungen): „Loeschen“ je Zeile mit Rueckfrage („Messung loeschen?“); die Messung 17:06 verschwand aus der Liste.
- Nicht am Geraet geprueft: negative ΔL im PDF (nur per Modelltest), der Keystore-Workflow (braucht das Secret von Stefan).
- Testdaten: Die Aenderung „Schalldaempfer_eingebaut“ und die Messung vom 21.12. 17:06 wurden geloescht; die uebrigen Testmessungen (20.12. und 21.12. 17:05) liegen noch auf dem Geraet.

