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
Offen:
- T11 (nur VOICE_RECOGNITION gemessen; Rauschunterdrückung im HAL ungeprüft, siehe `docs/device-defy.md`) und T25 (End-to-End auf dem Defy mit Screenshots): brauchen ein entsperrtes Defy (`svc power stayon true`) und eine konstante Schallquelle (der PC hat keine Soundkarte). Wachwerk (Kindersicherung) hat Laermwerk freigegeben.
- T24 (HA-Seite: Entity-IDs lesend ermitteln, Automation-Entwurf): nur nach ausdrücklicher Freigabe von Stefan; in HA wird nichts angelegt.
- R2-Restpunkte (Low): L1 (Zu-laut kein One-Tap), L6 (Temperatur-Entities), L7 (Gruppen nach Kalibrierstatus), L9 (harte UI-Texte in Settings/PermissionGate/Notification), DNS-Rebinding-Hinweis beim UrlGuard. IME-Verhalten des Zu-laut-Dialogs (F3) nur am Gerät prüfbar (Robolectric kann keine Tastatur).
- Nur Stefan: Nacht-Ruhemessung je Raum, HA-Token anlegen, Kalibrierung gegen Referenz, Abnahme (Handy ans Gerät, eine Messung pro Stufe).
