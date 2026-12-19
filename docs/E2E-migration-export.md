# E2E: Room migration v1 to v2 and data export (Defy ZY32CVNR2B)

Status: DONE with one gap. Migration, measurement, save and export file contents verified. The share sheet itself was not seen on screen: Wachwerk showed "App gesperrt" over the app right after tapping Export (not bypassed). The export files were created in the app cache before that.

| Step | Result |
|---|---|
| Device check | Lockscreen false at start. Not bypassed. |
| 1. Before state | user_version 1, table measurement 7 rows (5 DRAFT, 2 SAVED), loud_mark 1 row. |
| 2. Install | `adb install -r` of debug APK (HEAD 2ae2908): Success, data kept. |
| 3a. Migration | user_version 2, column `purpose` added, all 7 rows kept with purpose NORMAL, loud_mark still 1, content hash unchanged. `logcat -b crash` empty. |
| 3b. Home/drafts | Home shows "5 unbestätigte Messungen". Draft list shows 5 entries, each with date/time, place and LAeq, plus "Löschen" (tap opens). Nothing deleted. |
| 4. New 30 s measurement | Defaults already 30 s / 5 s countdown. Place Gerät, level Normal. Foreground notification id 1001 (channel measurement, "Abbrechen" action), service isForeground=true. Result screen with LAeq/LAFmax/LAFmin/L95, third spectrum, hints, saved via "Speichern"; draft count stays 5, new entry in "Letzte Messungen". logcat: no "enqueue rate"/"shedding" messages. |
| 5. Export | Tapping Export created three files in cache/exports (json, measurements csv, loud-mark csv). Share sheet NOT observed: "App gesperrt" (Wachwerk) took over the screen; not bypassed, nothing sent. |
| 6. File checks | CSV: UTF-8 BOM, `;` separator, decimal comma (no dot decimals), 41 columns on all rows, `purpose` (col 3) after `status`, `placeName` (col 8) after `placeId`, "Gerät" decoded correctly. 8 data rows = 8 rows in DB table measurement (5 DRAFT, 3 SAVED; DRAFTs included). No Inf/NaN literals; missing values empty (CSV) / null (JSON). JSON: exportInfo {appVersion, exportedAt, formatVersion 1, note}, 8 measurements, spectrumZ parses with 27 bands. loud-mark CSV: BOM, header + 1 row. |
| Cleanup | `svc power stayon false` reset. App left in background. |

Open: look at the share sheet once with the device (Wachwerk must allow the app at that moment).
