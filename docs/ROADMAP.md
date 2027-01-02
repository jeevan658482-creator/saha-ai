# Agreed vision and work boundary

- Independent project, not an Orbit module. Complete Android product first; no mock feature claims.
- Personal notes, shopping quantities, voice confirmation and accurate multi-time reminders; device-local data by default.
- Permission-based integrations later: calendar/alarms, WhatsApp read and draft only (user sends), then Zoom link creation and a draft in the chosen group. No background spying or unrestricted database access.
- Self-hosted/open-source edition: separately select models on each device; optional explicit paired-device memory sync.
- Managed edition: cloud model, database and memory for an account across devices; automatic eligible engine/edition routing disclosed to user, no silent leakage between modes. Initial private cloud use constrained to Cloudflare Workers AI free account-wide daily allowance. No payment, subscriptions or paid cloud resources now; expansion only when approved/funded. Public user access not enabled.
- Website later: free hosting, aggregate visits, downloads, first opens and returning users if users consent. Never log notes, recordings or message content.
- Before Codex OSS application: working demo, tested releases, honest usage and maintenance. No fabricated impact.

## Decisions to discuss before implementation
- Voice recognition with reliable Kannada/English mixing and offline privacy; platform speech provider behavior varies.
- First actual AI engine, secure authentication and server-side usage caps. No client-side provider secret.
- Consent and storage model for cross-device sync; exact-alarm persistence across reboots and scheduling ambiguity.
- Design, logo, distribution and public usage privacy.
- Android notification visibility on lock screen and OEM battery handling, phone test.

## Release readiness checkpoint (January 2, 2027)

### Latest development releases

- **v0.9.30 (code 41):** public signed APK published after 803 automated qualification checks. Public release signature and artifact verified; actual signed in-app 40 → 41 [regression passed](https://github.com/jeevan658482-creator/saha-ai/actions/runs/53321005021), retaining saved data. [Official APK](https://github.com/jeevan658482-creator/saha-ai/releases/download/v0.9.30/Saha-AI.apk).
- **v0.9.29 (code 40):** actual signed live in-app upgrade passed on emulator, retaining saved test data. Physical Android testing remains deferred.

- **v0.9.28 (code 39):** public signed APK published; 762 automated qualification checks passed, including synthetic local inference and diagnostics. The app measures cold response time and sampled whole-process PSS (not model-only RAM or an exact peak); the physical-phone result is still unmeasured. The [signed live v0.9.27 → v0.9.28 regression](https://github.com/jeevan658482-creator/saha-ai/actions/runs/53299906369) passed on an emulator, retaining saved notes.
- **v0.9.27 (code 38):** 744 qualification checks and actual signed in-app upgrade passed; saved data retained. An independent local build script supports arm64 or x86_64, with a separate package and signing identity, no official keys or bundled weights.
- **v0.9.23–26:** confirmed in-app model downloads (Qwen2.5 preselected, no silent activation), recurring reminders, direct dashboard model setup, safe Clock timer handoff, and signed live upgrades verified on emulator. The original v0.8.1 signed APK also upgraded directly to v0.9.25 with saved test notes/list/reminder retained.

### Web source readiness

- Shared website design and native Java Android UI use the same navigation and theme, independent runtimes, and one MIT GitHub repository. The static design preview simulates sign-in only; the real self-hosted Node 24 account server implements hashed passwords, sessions and per-user persistent SQLite notes, chats, shopping and reminder plans. See [web setup](../web/ACCOUNT_WORKSPACE.md).
- Optional explicit loopback web AI adapter is disabled by default. HTTP and actual Chromium browser tests passed with a synthetic provider; no real trained model or cloud service validated. No automatic history or saved memory is sent.
- Password-confirmed workspace clearing/account deletion and private JSON export passed isolated HTTP/browser tests ([feature branch CI](https://github.com/jeevan658482-creator/saha-ai/actions/runs/53319879138)); [Combined-main web CI](https://github.com/jeevan658482-creator/saha-ai/actions/runs/53321005016) passed all six HTTP suites and both Chromium browser modes. Deletion is logical, not guaranteed physical removal from WAL/backups. No account recovery or production security claims.
- The managed website is not hosted or publicly launched; no Cloudflare deployment. The managed configuration label does not connect live identity, cloud inference or sync. Independent review, actual TLS deployment, account recovery and backup policy remain necessary.

### Remaining launch gates

1. Test the existing official app on a physical Android phone: upgrade, voice, overlay, reminder delivery and reboot, plus manual calendar/WhatsApp drafts. See [test plan](TEST_PLAN.md).
2. Only after an explicit model download and runtime selection, measure actual phone English quality, response time and sampled app PSS. The primary Qwen2.5 candidate is not an activated default; LiteRT-LM/MLC are not validated trained Android engines.
3. Validate peer Wi-Fi on two consenting devices; separately review real external integrations and any new account scopes before enabling them. No automatic sending or unrestricted access.
4. Review feedback and fix confirmed usability issues before production/public store claims. Website and managed service deployment remain separate.

### Earlier verified checkpoint

The GitHub repository is public, MIT licensed, and signed development APKs are available through the in-app update flow. The first self-updating APK was v0.8.1. Android requires approval in the system update installer; Saha does not silently install or remove software.

- **Earlier verified release:** v0.9.19 passed 585 automated core/server/emulator/upgrade/native fixture checks and the signed actual in-app update from v0.9.18, retaining notes and shopping reminder data. Reminder editing rescheduled and delivered the new alarm; actual UI selected and edited the exact record. v0.9.18 introduced a conservative RAM safety check and v0.9.17 added import storage preflight and actual file fingerprinting. The original v0.8.1 directly updated to v0.9.13 on the emulator. These are development/emulator results, not evidence of a physical-device test. v0.9.20 passed 592 checks, including actual five-minute snooze delivery and its signed in-app upgrade 30→31; physical-device testing remains pending.
- **Working development features:** dashboard and recent AI chat history, explicit local/HTTPS chat, private notes and shopping lists, private memory search, dated multi-time reminders and direct management, floating commands, opt-in editable text dictation, calendar/clock/native handoff and read-only WhatsApp notifications with unsent drafts. No unrestricted screen control, silent provider fallback, or automatic messaging.
- **Local AI model selection:** English-first evaluation, quality/accuracy then speed/RAM, three distinct budget targets (1–2, 3–4, 5–7 GB estimated extra app RAM). Model file and engine choice are separate; advanced is a planning target while 2 GiB import limit applies. Standard signed APK contains pinned llama.cpp on 64-bit Android and no trained weights. LiteRT-LM trial adapter and MLC LLM evaluation option remain. Synthetic fixture verifies runtime plumbing; desktop trained model screening favored SmolLM3-3B Q4_K_M (11/12 semantically correct, 8/12 exact, peak 3.45 GB, cold median 8.36 s), but no Android trained inference or final engine winner. See [English benchmark](MODEL_BENCHMARK_ENGLISH_2027-01-02.md). LiteRT desktop startup failed; MLC untested.
- **Privacy and connections:** optional explicit HTTPS provider; local AI and personal memory excluded from HTTPS prompts by default and local context opt-in per request. Independent pair verification, encrypted user-driven note/list file and private Wi-Fi transfer implemented; real peer networking remains unverified. No managed cloud sync, deployed website, Cloudflare deployment or live connected external accounts. Zoom is manual app/draft handoff, not authenticated meeting creation.
- **Next:** verify real updater and memory-safe generation, then test tangible reminder and command usability. Physical Realme end-to-end checks for speech, reminders under OEM battery restrictions, actual model answer quality/performance and peer Wi-Fi remain essential. Larger-file support and final model choice require real validation. Review permissions, backups, accessibility and privacy before calling the app production-ready.

The entries below are historical development checkpoints; earlier pending items may now be resolved as described above.

## Historical initial status
Implemented: initial native Android source, foreground floating control, deterministic local command core, note persistence, exact-alarm scheduling path, MIT license and core test harness. Not yet verified on phone; no deployed cloud/site, billing, WhatsApp or Zoom connection.

## January 1, 2027 validation
- 23 deterministic command checks passed (notes, recall, shopping, exact IST timestamps, unsupported commands and failures).
- Android API 35 source compilation, resource link, DEX packaging and debug signing completed using official Android SDK platform/build-tools 35; APK v2 and v3 signatures verified.
- Gradle CI configuration is included but the Gradle workflow has not run yet. No physical phone or emulator runtime test has been performed.
- GitHub publishing is blocked pending owner sign-in. Local commits preserved; app not yet publicly released.

### Development build 0.2.0
- Multi-time reminder command supports up to ten explicit future times today, validates all times first, deduplicates, and reports partial scheduling failures honestly.
- Private reminder records are now persisted and rearmed on boot, app update, exact-alarm permission restoration, and setup-screen resume; overdue records notify as missed when notifications are available.
- 30 pure Java core checks passed; Android SDK 35 compilation, resource link, dex and debug APK signature verified. No physical-device validation yet; Android/OEM background and permission behavior remains to be tested.

### Development build 0.3.0
- Reminder query and unambiguous cancellation by time; extra Kannada note/shopping aliases.
- WhatsApp draft and calendar event draft through native app intents; user must select recipient and send, or review and save. No WhatsApp reading or direct group selection at this stage.
- Explicit HTTPS AI endpoint configuration with encrypted token storage, separate self-hosted/managed edition flags, no redirect/fallback. Only "ask AI ..." sends the requested text. No notes or conversation history automatically sent.
- Managed endpoint scaffold with owner-token check, request body limits, serialized daily request quota and model allowlist. Disabled by default; no provider selected, deployed or used. Free compute allocation must be enforced by account configuration as well.
- 48 Android core checks, 10 server tests and Android debug APK packaging/signature checks passed. GitHub CI uploads an APK artifact; CI debug signing keys may differ between runners, so use the private same-key test APK for upgrades or a CI APK only for a fresh install.
- Physical-device runtime testing, WhatsApp read access, Zoom link creation, cross-device sync, managed backend deployment, subscriptions and website remain pending; do not claim completion.

### Development build 0.4.0
- Draggable floating bubble, local language selector (system/English/Kannada), offline TTS selection, app icon, local memory review and confirmed clear.
- Explicit read-only view of active WhatsApp notifications after optional Android notification-listener opt-in. No chat-history access, background message storage, or auto-send.
- 51 Android core checks plus 10 mocked server tests; verified Android APK compile/package/signature. v0.3 GitHub Actions build and APK artifact succeeded. v0.4 CI runs after commit.
- Real Android smoke testing remains deferred at owner's direction. See TEST_PLAN.md; managed service, actual local model runtime, sync, Zoom and payments remain future decisions. Cloudflare login and website deployment postponed.


### Development build 0.5.0
- Future-date reminders, dated cancellation and calendar drafts accept today, tomorrow and an explicit ISO date. No implicit rollover for elapsed times. Ambiguous/unavailable local times and invalid date batches are rejected.
- Reminder list shows the full date. Android battery saving can delay alerts, notably a pair scheduled five minutes apart; no guarantee of specific delivery under Doze.
- Engine evaluation decision: at the planned engine integration stage, offer llama.cpp (recommended), Google LiteRT-LM and MLC LLM. Select the final runtime after real device tests for English answer quality, speed and memory (historical initial plan prioritized Kannada); remove the other two only after the owner confirms. Do not download any model automatically or claim an engine is usable before integration succeeds. Existing optional HTTPS configuration remains separate; no cloud deployment.

### Development build 0.6.0
- Explicit alarm handoff to the installed Android Clock app without requesting bypass of its UI; the user checks the result there. Kannada reminder grammar accepts explicit date/time tokens, Kannada digits and multiple times; unsupported spoken number phrases do not guess. Actual on-device speech validation remains pending.

### Development build 0.6.1
- Setup includes a local command examples panel and a help command so the user can discover supported offline actions without contacting an AI provider.

### Development build 0.7.0 — evaluation selector
- Three visible local-engine evaluation choices, with llama.cpp recommended. This preference is stored separately from HTTPS settings and does not enable a runtime, route a request, or download models. Native adapters and measured comparison remain pending. See ENGINE_EVALUATION.md.

### Development checkpoint — Zoom draft handoff
- Open the installed Zoom app to create or schedule a meeting manually; Saha states that it has not created a meeting. Explicitly supplied participant join links, limited to numeric HTTPS Zoom join URLs with an optional embedded passcode, can be drafted to WhatsApp. The person chooses the group and taps Send. No host start URL, external redirect, automatic sending or automatic clipboard reading.
- An isolated Zoom REST scheduling adapter is now covered by mocked tests. It is not exposed by the managed worker and has no credentials, account link or live network call. Actual scheduling requires an owner-approved OAuth connection with meeting-write scope, explicit scheduling confirmation, and live end-to-end validation. See [Zoom Meeting API](https://developers.zoom.us/docs/api/meetings/) and [granular scopes](https://developers.zoom.us/docs/integrations/oauth-scopes-granular/).
