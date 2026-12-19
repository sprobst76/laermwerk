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
