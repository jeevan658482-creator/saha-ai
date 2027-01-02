# Saha AI validation checklist

Public signed development releases exist; emulator and native synthetic checks do not prove the permission, voice, overlay or trained-model experience on a physical phone. Check the [release readiness checkpoint](ROADMAP.md#release-readiness-checkpoint-january-2-2027) for the latest evidence.

## Physical Android testing (deferred until owner chooses)
Use a clean test profile with synthetic notes and no private messages. On an existing official Saha installation, open the in-app Check for updates control, review the version, and approve Android's update installer. No new manual APK download should be necessary. Do not uninstall the app to update it. For a fresh installation use the [official signed APK v0.9.30](https://github.com/jeevan658482-creator/saha-ai/releases/download/v0.9.30/Saha-AI.apk), not a ZIP; GitHub Actions debug artifacts or independently built packages are not interchangeable with it. Start with the no-model checks below.

### Optional local AI test (after no-model checks)

Open Dashboard → Local model setup, review the preselected Qwen2.5 model (about 0.92 GB), storage and network, then explicitly confirm only on an allowed network. Select the compatible runtime separately and ask a short known-answer English question using Ask local. Verify no remote fallback, and record answer correctness, cold response duration and sampled app PSS from the diagnostic. PSS describes the whole app process and may miss short-lived peaks; it is not model-only memory. Repeat only when device capacity allows; cancel if necessary. Do not upload private chat history, model files, or raw personal data when reporting results.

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
| Update official app with one synthetic saved note | New version installed via Android approval; note retained |
| Daily reminder and explicit Clock timer | Cancel the daily series; invalid timer starts nothing |
| Download review, then cancel | Model file unchanged; no download or activation |
| Local AI diagnostic after explicit compatible model setup | Known answer checked, cold timing and sampled app PSS recorded locally |

## Web development validation

Run the real authenticated local entry point from the repository root with Node 24:

```sh
node --test server/web-test/web-account.test.mjs
```

The [web testing guide](../web/ACCOUNT_WORKSPACE.md#tests) explains actual Chromium tests with and without the synthetic local AI fixture. Verify account sign-up/login/logout, cross-tab clearing, persistent and isolated workspace records, exact escape handling, explicit single-prompt loopback AI, refusal on provider failure, user-initiated JSON export, wrong password/confirmation rejection, workspace clearing and account deletion. Test only with synthetic accounts and data. Privacy tests passed six HTTP suites and both browser modes on the [feature branch](https://github.com/jeevan658482-creator/saha-ai/actions/runs/53319879138) and [combined main](https://github.com/jeevan658482-creator/saha-ai/actions/runs/53321005016). This is not real trained-model verification, a production TLS deployment, or proof of physical database erasure. The static interface preview cannot establish account security.

## Release gating
- Real Android permission, overlay, notification and battery/OEM validation.
- Kannada recognition and offline speech availability on target device.
- Confirm model/engine choice and hosted identity/consent design; no deployments or purchases until approved.
- Decide authenticated pairing and sync, Zoom OAuth setup, website telemetry, distribution and public release separately.

## Automated emulator smoke (GitHub Actions)

The public signed v0.9.30 (code 41) passed 803 qualification checks, public APK signature/artifact verification and the [actual signed in-app 40 → 41 test](https://github.com/jeevan658482-creator/saha-ai/actions/runs/53321005021) with retained notes and dated full-detail memory. v0.9.29's actual in-app upgrade also passed. Do not confuse build qualification with a live signed upgrade or a physical-phone test.
The separate Android emulator smoke workflow builds both application and platform instrumentation APKs, boots a fresh API 35 Google APIs emulator on a standard public-repository runner, and exercises app startup, note saving/readback, disabled AI/WhatsApp states, invalid reminder rejection and note persistence across activity restart. No real user account, app data, cloud AI, microphone recording or external communication is involved. This is a bounded 15-minute CI job; if emulator infrastructure cannot run, report that as a limitation rather than a passed test.

Android [Doze documentation](https://developer.android.com/training/monitoring-device-state/doze-standby#adapt_your_app_to_doze) describes throttling of exact-and-allow-while-idle alarms. Do not silently disable battery optimizations or promise minute-perfect timing.

The awake reminder smoke schedules a real synthetic alarm on an awake disposable emulator, checks that the notification appears after its target time, verifies the persisted record is removed and checks cancellation. It does not prove five-minute delivery in Doze or reboot recovery; separate forced-Doze and reboot emulator checks cover those paths, not physical OEM behavior.

Overlay smoke also grants microphone and overlay permissions on the disposable emulator, starts the actual floating service, checks the attached window and foreground stop notification, then stops and checks removal. No tap-to-record or real speech is attempted.

A separate idle/reboot diagnostic schedules the requested five-minute pair, enters forced Doze with the screen off, records observed versus target timestamps, and checks for delivery after leaving Doze. It also reboots the disposable emulator and observes a persisted reminder notification (which may be marked missed if overdue). It runs on workflow updates or manual dispatch, not every push.
