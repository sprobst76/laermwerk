# Laermwerk – Projektregeln

Android-Lärmmess-App (Kotlin, Compose) mit reinem DSP-Modul. Maßgeblich: `docs/ANALYSIS-AND-PLAN.md` (Architektur, Toolchain, Task-Briefings T00–Txx).

## Struktur
- `:dsp` – Kotlin/JVM, keine Android-Abhängigkeit, JUnit 5.
- `:app` – Android (AGP 9.5, built-in Kotlin, Compose, KSP), App-ID `de.sprobst.laermwerk`, minSdk 30, compile/targetSdk 37.
- Versionen nur in `gradle/libs.versions.toml`.

## Regeln
- Kommunikation Deutsch; Code, Kommentare, Commits Englisch.
- Dateien mit Write/Edit schreiben (kein Heredoc in Bash); absolute Pfade, `git -C <repo>`.
- Builds/Tests synchron: `./gradlew :dsp:test :app:assembleDebug`.
- Keine Secrets lesen/committen (`local.properties`, `.env*` sind ignoriert). Keine Home-Assistant-Änderungen.
- Keine neuen Dependencies außer den im Plan genannten.
- "Fertig" = Akzeptanzkriterien selbst ausgeführt und grün.
- Android-SDK: `/home/spro/Android` (`local.properties` lokal anlegen: `sdk.dir=...`).
- Build läuft mit JDK 17 (`org.gradle.java.home` in `gradle.properties`, maschinenspezifisch; das JDK 21 hier ist nur eine JRE). Robolectric-Tests laufen mit SDK 35.
- Parallele Agenten im selben Repo: Gradle-Läufe können sich stören (EOFException, build/-Kollision). Commits nur mit `git add <Pfade>`, nie `-A`; für Gerätebuilds neben laufender Arbeit einen sauberen `git worktree` verwenden.

## Stand (2026-12-19)
Umgesetzt und committet: T00–T10, T12–T23 inkl. T22b, Reviews R1 und R2 (`docs/REVIEW-R2.md`). Verifiziert: `:dsp:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug` grün, 241 Tests (dsp 70, app 171); danach F2–F5, L8, L10 und M1 behoben (Commits 69ce379…72038b4), Room-Schema v2 (`purpose`).
Danach: Export mit Ortsnamen/`purpose`/`exportInfo`, „In Downloads speichern“ (MediaStore; Wachwerk blockiert auf dem Defy das System-Share-Sheet), Migration v1→v2 auf dem Defy verifiziert (`docs/E2E-migration-export.md`).
Repo/CI/Release: https://github.com/sprobst76/laermwerk (öffentlich). `ci.yml` bei Push/PR, `release.yml` nur bei Tag `v*` (debug-signierte APK + SHA-256, Ablauf in `docs/RELEASE.md`). Release `v0.1.0` ist veröffentlicht, Prüfsumme der heruntergeladenen APK geprüft. Auf dem Runner nutzt der Build den vorinstallierten SDK-Manager (die Action `setup-android@v3` ist defekt) und überschreibt den JDK-Pfad per `-Dorg.gradle.java.home`. Lehre: Exit-Code von `gh run watch` nie hinter einer Pipe (`| tail`) lesen, sondern per Datei umleiten und `conclusion` abfragen. Action-Versionen sind veraltet gemeldet (setup-java@v5 u. a.), bei Gelegenheit anheben.
## Wiedereinstieg (Session-Ende 2026-12-19)
1. **CI auf `main` ist rot** (Commit `bdba1eb`, Action-Versionen auf checkout@v7/setup-java@v6/setup-gradle@v6/upload-artifact@v7 gehoben): `:dsp:test` scheitert an `MeasurementAnalyzerTest > realTimeFactor()` (MeasurementAnalyzerTest.kt:266, Echtzeitfaktor auf dem langsameren Runner zu knapp). Erst Ursache/Schwankung der Zeitmessung ansehen (Test robust machen, nicht nur Grenzwert lockern), dann pushen und `gh run watch <id> --exit-status > Datei` + `gh run view <id> --json conclusion` prüfen. Vorheriger Lauf (11f26a1, noch alte Action-Versionen) war grün; Release `v0.1.0` ist unberührt und geprüft.
2. **Defy** (ADB ZY32CVNR2B): PIN-Sperre kam immer wieder zurück, UI-Tests liefen ins Leere. Bildschirmsperre muss Stefan (PIN) für die Testphase auf „Keine“ stellen oder direkt vor dem Lauf entsperren; `svc power stayon true` als allererster Schritt. Dann: Release-APK `v0.1.0` (`gh release download v0.1.0`, SHA-256 prüfen) installieren, „In Downloads speichern“ am Gerät prüfen (Download/Laermwerk).
3. **Rauschunterdrückung (T11 Rest):** Stefan hat eine konstante Rosa-Rausch-Quelle bereit; 120 s-Läufe über den Diagnose-Screen, Leq-Drift über 10-s-Blöcke ≤ 0,5 dB (sonst NS im HAL), Linearität in 3 Pegelstufen (Lautstärke ändert Stefan). Ergebnis in `docs/device-defy.md`.
4. **T24 (Home Assistant)** nur mit ausdrücklichem Ja und Token von Stefan; in HA wird nichts ohne Freigabe angelegt; `.env` nicht lesen.
5. Aufgeräumt/erledigt in dieser Session: Export (Ortsnamen, `purpose`, `exportInfo`), „In Downloads speichern“, Room v2 (auf dem Defy verifiziert), CI/Release-Workflows, Release `v0.1.0`.

Offen:
- Defy: Auf dem Gerät läuft ein Build vor „In Downloads speichern“; neue APK installieren (Release `v0.1.0` oder lokaler Build) und den Downloads-Export am Gerät prüfen. Gerät muss entsperrt bleiben (Bildschirmsperre zeitweise auf „Keine“, nur Stefan mit PIN).
- T11 (nur VOICE_RECOGNITION gemessen; Rauschunterdrückung im HAL ungeprüft, siehe `docs/device-defy.md`) und T25 (End-to-End auf dem Defy mit Screenshots): brauchen ein entsperrtes Defy (`svc power stayon true`) und eine konstante Schallquelle (der PC hat keine Soundkarte). Wachwerk (Kindersicherung) hat Laermwerk freigegeben.
- T24 (HA-Seite: Entity-IDs lesend ermitteln, Automation-Entwurf): nur nach ausdrücklicher Freigabe von Stefan; in HA wird nichts angelegt.
- R2-Restpunkte (Low): L1 (Zu-laut kein One-Tap), L6 (Temperatur-Entities), L7 (Gruppen nach Kalibrierstatus), L9 (harte UI-Texte in Settings/PermissionGate/Notification), DNS-Rebinding-Hinweis beim UrlGuard. IME-Verhalten des Zu-laut-Dialogs (F3) nur am Gerät prüfbar (Robolectric kann keine Tastatur).
- Nur Stefan: Nacht-Ruhemessung je Raum, HA-Token anlegen, Kalibrierung gegen Referenz, Abnahme (Handy ans Gerät, eine Messung pro Stufe).
