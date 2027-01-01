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

The GitHub repository is public, MIT licensed, and signed development APKs are available through the in-app update flow. The first self-updating APK was v0.8.1. Android requires the user's approval of the system update installer; the app does not silently install or remove software.

- **Working development features:** dashboard and recent AI chats; private notes, shopping lists and dated reminders; floating voice commands and typed device actions; optional native app handoffs, read-only WhatsApp notification access, and unsent message drafts. No unrestricted screen control or automatic messaging.
- **Validated so far:** latest public checkpoint v0.9.8, 408 automated checks, release signature and published APK checksum verified. Live Android emulator upgrade through v0.9.7 retained local data; v0.9.8 live-upgrade result is pending at this checkpoint. Physical Realme speech, notifications, alarms and battery behaviour remain unverified.
- **AI engines:** llama.cpp is recommended for evaluation, not declared the winner. Standard signed APK includes its pinned native runtime for supported 64-bit Android, requires an explicitly imported compatible model, and never downloads weights automatically. LiteRT-LM has a trial adapter; MLC LLM remains evaluation-only. The synthetic test fixture proves runtime plumbing, not answer quality. Trained-model comparison is pending. Compare answer correctness and quality first, then speed and memory usage, with Kannada support as the final priority.
- **Privacy and connections:** optional explicit HTTPS provider; private local AI replies and notes are excluded from remote context in the staged local-context work. Paired encrypted note/list file exchange is owner-confirmed. Private Wi-Fi transfer, opt-in per-request local context and private chat search/rename are staged but still require Android/release validation. No account synchronization, managed backend, Cloudflare deployment or live third-party credentials are claimed.
- **Next release gates:** verify app-driven updates and retained data; validate staged Android features; measure trained models only after the appropriate files are available; perform a physical-device end-to-end test; review consent, accessibility, backup and reliability before a production launch. Do not publish or claim unverified compatibility.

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
- Engine evaluation decision: at the planned engine integration stage, offer llama.cpp (recommended), Google LiteRT-LM and MLC LLM. Select the final runtime after real device tests for speed, memory and Kannada answer quality; remove the other two only after the owner confirms. Do not download any model automatically or claim an engine is usable before integration succeeds. Existing optional HTTPS configuration remains separate; no cloud deployment.

### Development build 0.6.0
- Explicit alarm handoff to the installed Android Clock app without requesting bypass of its UI; the user checks the result there. Kannada reminder grammar accepts explicit date/time tokens, Kannada digits and multiple times; unsupported spoken number phrases do not guess. Actual on-device speech validation remains pending.

### Development build 0.6.1
- Setup includes a local command examples panel and a help command so the user can discover supported offline actions without contacting an AI provider.

### Development build 0.7.0 — evaluation selector
- Three visible local-engine evaluation choices, with llama.cpp recommended. This preference is stored separately from HTTPS settings and does not enable a runtime, route a request, or download models. Native adapters and measured comparison remain pending. See ENGINE_EVALUATION.md.

### Development checkpoint — Zoom draft handoff
- Open the installed Zoom app to create or schedule a meeting manually; Saha states that it has not created a meeting. Explicitly supplied participant join links, limited to numeric HTTPS Zoom join URLs with an optional embedded passcode, can be drafted to WhatsApp. The person chooses the group and taps Send. No host start URL, external redirect, automatic sending or automatic clipboard reading.
- An isolated Zoom REST scheduling adapter is now covered by mocked tests. It is not exposed by the managed worker and has no credentials, account link or live network call. Actual scheduling requires an owner-approved OAuth connection with meeting-write scope, explicit scheduling confirmation, and live end-to-end validation. See [Zoom Meeting API](https://developers.zoom.us/docs/api/meetings/) and [granular scopes](https://developers.zoom.us/docs/integrations/oauth-scopes-granular/).
