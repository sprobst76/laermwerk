# E2E: Room migration v1 to v2 and data export (Defy ZY32CVNR2B)

Status: PARTIAL. Migration verified; UI steps and export blocked (device lock screen).

| Step | Result |
|---|---|
| Device check | Lockscreen false at start; the screen timed out and the PIN lock came back right after install (the app start was sent before that). Not bypassed. |
| 1. Before state | user_version 1, Room identity 160502f1..., table measurement 7 rows (ids 1-4 and 8 DRAFT, 5 and 6 SAVED), loud_mark 1 row. 5 drafts. |
| 2. Install | `adb install -r` of freshly built debug APK (HEAD 2ae2908): Success, data kept. |
| 3a. Migration | App process started, DB migrated: user_version 2, identity hash d352af38..., column `purpose` added, all 7 rows kept with purpose NORMAL, loud_mark still 1, hash over id/laeq/lafmax/l90/spectrum/placeId/levelChosen identical before and after. `logcat -b crash`: empty. |
| 3b. Home/draft screenshots | NOT DONE (lock screen). Expected: "5 unconfirmed measurements". |
| 4. New 30 s measurement | NOT DONE (lock screen). |
| 5. Export (share sheet, cache/exports) | NOT DONE. |
| 6. CSV/JSON checks | NOT DONE. |
| Cleanup | `svc power stayon false` set (stayon was not enabled). |

Next: unlock the device once, then repeat steps 3b to 6.
