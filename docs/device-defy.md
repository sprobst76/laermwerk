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

## Limits of this evidence

Single device, single 5 s sample at a quiet room level, no acoustic reference, no SPL calibration.
Only the framework state and formats are established, not the signal path behaviour.
