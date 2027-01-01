# Saha AI validation checklist

Development builds are not yet a verified release. Automated tests cover deterministic routing, reminder time calculations, command safety and mock server policy. The Android compiler and signing checks do not prove the permission, voice or overlay experience on a real device.

## Physical Android testing (deferred until owner chooses)
Use a clean test profile with no private messages. Install the same-signer dev APK from the project owner or extract the ZIP. GitHub Actions artifacts use a runner debug key and may require a fresh install, so do not replace an installed app with a differently signed build.

| Test | Expected result |
| --- | --- |
| Open setup, deny overlay or microphone | Floating service does not start, clear message |
| Grant overlay + microphone, start | Small floating S button, visible stop notification |
| Tap once, drag, tap again, long press | Listen only on tap; drag does not start recording; tap cancels; long press stops |
| Select supported English/Kannada voice | On-device speech and offline TTS only; typed command remains if voice unavailable |
| Say/type note and shopping command | Save exact text and quantity; repeat back; reopen app and recall |
| Schedule two future reminder times, five minutes apart | Both saved with the chosen date; observe actual delivery awake and in forced Doze (may be delayed under Android battery saving) |
| Schedule tomorrow and an explicit future date | Full dates and times are correct; an invalid date is rejected |
| Reboot before scheduled time | Pending records restore; past time shows missed when allowed |
| Read reminders, cancel a distinct time | Matching reminder scheduled at that time is removed; duplicates are not silently removed |
| Deny notification or exact alarm permission | No false confirmation |
| Clock alarm request at a definite time | System Clock opens with the requested time; verify date and alarm status manually |
| Kannada explicit numeric reminder | Kannada digits and multiple times parsed; unclear times rejected |
| Calendar draft | Native event screen opens with title/times; no event until user saves |
| WhatsApp draft | Recipient selection and draft; no automatic Send |
| Notification access disabled | Read WhatsApp explains permission is unavailable |
| Enable optional notification access, use a test notification | Only current WhatsApp message notifications are read on explicit request; no chat history or other app data |
| Disconnect AI endpoint | Questions report not connected; notes/reminders still work |
| Use test HTTPS endpoint with synthetic input | Only explicit ask AI text sent; secrets encrypted; no automatic history |
| Provider quota error or timeout | Explain limit/error, no fallback |
| Clear local notes and shopping | Explicit confirmation before removal, reminders untouched |

## Release gating
- Real Android permission, overlay, notification and battery/OEM validation.
- Kannada recognition and offline speech availability on target device.
- Confirm model/engine choice and hosted identity/consent design; no deployments or purchases until approved.
- Decide authenticated pairing and sync, Zoom OAuth setup, website telemetry, distribution and public release separately.

## Automated emulator smoke (GitHub Actions)
The separate Android emulator smoke workflow builds both application and platform instrumentation APKs, boots a fresh API 35 Google APIs emulator on a standard public-repository runner, and exercises app startup, note saving/readback, disabled AI/WhatsApp states, invalid reminder rejection and note persistence across activity restart. No real user account, app data, cloud AI, microphone recording or external communication is involved. This is a bounded 15-minute CI job; if emulator infrastructure cannot run, report that as a limitation rather than a passed test.

Android [Doze documentation](https://developer.android.com/training/monitoring-device-state/doze-standby#adapt_your_app_to_doze) describes throttling of exact-and-allow-while-idle alarms. Do not silently disable battery optimizations or promise minute-perfect timing.

The next smoke run also schedules a real synthetic alarm on an awake disposable emulator, checks that the notification appears after its target time, verifies the persisted record is removed and checks cancellation. It does not prove five-minute delivery in Doze or reboot recovery.

Overlay smoke also grants microphone and overlay permissions on the disposable emulator, starts the actual floating service, checks the attached window and foreground stop notification, then stops and checks removal. No tap-to-record or real speech is attempted.

A separate idle/reboot diagnostic schedules the requested five-minute pair, enters forced Doze with the screen off, records observed versus target timestamps, and checks for delivery after leaving Doze. It also reboots the disposable emulator and observes a persisted reminder notification (which may be marked missed if overdue). It runs on workflow updates or manual dispatch, not every push.
