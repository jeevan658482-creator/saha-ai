# Saha AI

A local-first personal assistant for Android and the browser, developed in one MIT-licensed open-source repository. The native Android app uses Java; the browser uses HTML, CSS and JavaScript with a Node.js 24 backend. They share the Saha navigation, light/dark theme and privacy-first design, but not a runtime or an automatic data sync service.

**Development releases, not a production launch.** Android is installable and the authenticated web workspace can run locally from source. A managed public website, cloud backend, physical-phone validation and real web model quality are not yet verified or launched.

## Start here

| I want to… | Use |
| --- | --- |
| Install Android | [Download the official signed APK (v0.9.30)](https://github.com/jeevan658482-creator/saha-ai/releases/download/v0.9.30/Saha-AI.apk) · [Official releases](https://github.com/jeevan658482-creator/saha-ai/releases) |
| Update an existing official install | Open Saha → Check for updates, review the signed release and approve Android's installer. No repeated manual APK or ZIP download and no Play Store needed. |
| Run the real authenticated web workspace | Follow the local Node.js 24 setup below. |
| Inspect the website design without an account | Use the [static design preview](web/README.md#static-design-preview), which contains simulated sign-in only. |
| Build my own independent Android edition | See [Build from source](#build-from-source-independent-open-source-edition). |
| Review test evidence and remaining gates | [Roadmap](docs/ROADMAP.md) · [Test plan](docs/TEST_PLAN.md) · [Shared UI design](docs/UI_DESIGN.md) |

APK installation is always user-initiated and Android may ask to allow installation from the selected source. Updates preserve the installed official package/signing identity. An independent local build has a different package/signing identity and does not use the official updater. No model is bundled, automatically downloaded or activated; ordinary local notes, shopping and supported device actions work without one. AI inference needs an explicitly selected compatible model or configured provider.

## Current verification

- **Android v0.9.30 (version code 41):** 803 automated qualification checks passed; the signed public APK was verified. The actual signed in-app **40 → 41** [live update passed](https://github.com/jeevan658482-creator/saha-ai/actions/runs/53321005021) on an emulator, retaining saved test data and opening full dated/legacy note detail. **v0.9.29 (code 40)** also passed its signed live update. No physical Realme test yet.
- **Authenticated web:** local server-side accounts, salted password hashes, expiring sessions, per-user persistent SQLite workspace, notes, shopping, planned reminders and chat history. No production account recovery or hosted service.
- **Web AI:** explicitly enabled server-side loopback inference adapter, disabled by default; verified in HTTP and actual browser tests with a synthetic provider fixture. No real trained model run or managed/cloud inference claim. Local commands remain available without a model.
- **Web privacy:** export your own workspace JSON, clear it or delete your own account with explicit typed confirmation and password reauthentication. [Main-branch CI](https://github.com/jeevan658482-creator/saha-ai/actions/runs/53321005016) passed six HTTP suites and both browser modes, including session revocation and data isolation. Logical SQLite deletion cannot guarantee physical erasure from backups or filesystem remnants.
- No Cloudflare or other website deployment, managed sync, real external service connections or physical-phone certification.

## Run the self-hosted web workspace

Install Node.js 24, clone this repository, and run from its root (Bash/WSL2/macOS/Linux):

```sh
git clone https://github.com/jeevan658482-creator/saha-ai.git
cd saha-ai
SAHA_WEB_ALLOW_SIGNUP=true node server/web-account.mjs
```

On Windows PowerShell, after cloning and entering the repository:

```powershell
$env:SAHA_WEB_ALLOW_SIGNUP = "true"
node server/web-account.mjs
```

Visit **http://127.0.0.1:8080** and create a local account. The password must be at least 12 characters (maximum 256 UTF-8 bytes). No email is sent. This creates private persistent data in `saha-web-data/`; keep it off GitHub. Stop the process and remove the signup flag before restarting if new accounts should be disabled. The default bind is loopback; do not expose it directly to the internet. The Node runtime has no runtime npm dependencies.

Use Chat for explicit local commands or, if a trusted **already-running** loopback model server is configured, the separate **Ask local AI** button. The server sends only the current typed prompt, not saved memories or chat history. See [web account setup, privacy, local AI configuration and tests](web/ACCOUNT_WORKSPACE.md). The [design-only preview](web/README.md#static-design-preview) is not the real sign-in flow and must not be deployed as an authentication boundary.

## Repository layout

- `app/`: native Android application (Java).
- `web/`: HTML/CSS/JavaScript for the shared browser design and authenticated interface.
- `server/`: Node.js account/workspace server, optional loopback AI adapter and separate managed-service scaffold.
- `tests/`, `server/web-test/`, `.github/workflows/`: validation scripts and CI; [validation checklist](docs/TEST_PLAN.md).
- `docs/`: architecture, design, roadmap and evaluation notes.

For the runnable local web account boundary, choose `server/web-account.mjs`, not the static preview or the managed-service scaffold. The managed configuration label is not production hosting or shared cloud accounts.

## Android feature and developer guide

A personal assistant that lives in a tiny floating button. Android first; tablet and desktop later.

**Development foundation, not a completed release.** Tap-to-talk, local notes and shopping lists, read-back and exact-time reminder code are wired. The workspace shows a private memory and conversation overview, separate chat bubbles and collapsible settings. It offers an in-app text composer, explicit Ask AI, local recent chat history, memories, integration status and connection settings. AI responses require either a configured HTTPS provider or an explicitly imported compatible local model; the standard APK can include the llama.cpp runtime on 64-bit Android, but never bundles trained model weights. The Ask local action requires a compatible GGUF that you explicitly import and never contacts a remote provider. Native binaries in release builds are stripped of debug symbols and compressed in the APK; runtime remains the same pinned source. LiteRT-LM and MLC LLM remain evaluation options; runtime availability is shown honestly. Recent AI conversations are stored privately on the device and can be cleared; only the submitted question is sent by default. A per-request remote-history checkbox may include up to four recent HTTPS AI turns; notes, local AI turns and device actions are never attached to remote requests. Connection status reflects the last actual request, not simply saved settings. Voice input requests Android on-device recognition only (Android 12+, where supported). If unavailable, the typed command screen remains usable. Kannada and English voice support need device validation.

Local generation checks current Android available RAM, low-memory state and system reserve before each cold runtime call, including floating voice, typed chat, individual trials and benchmarks. The estimate is conservative file-size guidance, not a measurement or a guarantee; if capacity is insufficient, Saha refuses locally and leaves the model and previous reports unchanged.

## Build from source (independent open-source edition)

Use JDK 17, Gradle 8.10.2, Android SDK 35, pinned NDK 27.3.13750724, CMake ≥3.22, Ninja and unzip. The SDK and NDK must be installed in advance; Bash on Linux/macOS or WSL2 is supported by the script. Run from the repository root:

```sh
# arm64 phone (default) or use --abi x86_64 for a compatible emulator
bash scripts/build-local-android.sh --abi arm64-v8a
# Optional both supported 64-bit architectures
bash scripts/build-local-android.sh --abi all
```

The script builds pinned llama.cpp source (verified archive SHA-256), includes its license, and writes `build/local-android/Saha-AI-local-debug.apk`. It creates a separate Android package, `org.saha.ai.local`, labeled **Saha AI (local build)**, signed by your normal local Gradle debug key; the official release app and its data are untouched. The official signed updater is disabled for this package; rebuild and install updates with the same local signing identity. Android must still authorize installation. No official signing key, account credentials, cloud backend or trained model weights are required for local notes/actions/inference. Choose a compatible model from the app or import your own licensed GGUF file. Local inference requires a compatible 64-bit device (native API 28+) with enough free RAM/storage; physical Android model performance remains unverified. Internet is needed once to obtain build dependencies or explicitly download a model. For an offline source build cache Gradle/CMake dependencies in advance; no claim of byte-for-byte reproducibility across platforms.

## Debug checks without native runtime
Use Android Studio or JDK 17, Gradle 8.10.2, Android SDK 35 and SDK build tools.
```sh
bash tests/run.sh
gradle :app:assembleDebug
node --test server/test/*.test.mjs
```
Install the debug APK on an Android test phone after it builds. Grant overlay and microphone only if wanted, notification permission for reminders, and exact-alarm permission. Start from setup; tap the S bubble to listen; tap again to cancel or long-press to stop. Stop is also accessible in the foreground notification.

Example commands (explicit deterministic grammar; natural aliases preserve the action boundary):
- Could you open Calendar?
- Please take a note: buy milk
- Add carrots 1 kg to my shopping list
- Remind me to call my friend tomorrow at 4:20 pm and 4:25 pm
- search web Android tutorials (opens device search app)
- search maps Bengaluru (opens maps)
- dial +91 99999 00000 (opens dialer, never places a call)
- draft email Subject | Message (you choose recipient and send)
- draft SMS Message (you choose recipient and send)
- Installed apps and Device actions in dashboard allow user-selected native launches without unrestricted accessibility control.
- note Buy carrots 1 kg
- shopping Potato 1 kg
- add to shopping list milk
- read notes
- read reminders
- cancel reminder at 16:20
- calendar event 16:20 to 16:40 meeting (opens draft)
- draft WhatsApp running five minutes late (choose recipient, send manually)
- read WhatsApp (only active WhatsApp messages after separate Android notification-access opt-in)
- ask AI explain this idea (only if a provider has been explicitly configured)
- ask local explain this idea (typed or floating voice, explicitly imported model; no remote fallback)
- shopping list
- remind me at 4:20 pm to call my friend
- remind me 16:25 meeting
- remind me at 4:20 pm and 4:25 pm to meeting
- remind me tomorrow at 4:20 pm and 4:25 pm to meeting
- remind me on 2027-02-03 at 09:15 submit assignment
- cancel reminder tomorrow at 16:20
- calendar event tomorrow 09:00 to 09:30 lecture
- alarm at 7:30 am wake up (opens the Clock app; verify the time and date)
- show alarms
- ರಿಮೈಂಡರ್ ಹಾಕು ನಾಳೆ ೧೬:೨೦ಕ್ಕೆ ಮತ್ತು ೧೬:೨೫ಕ್ಕೆ ಮೀಟಿಂಗ್
- ನೋಟ್ ಮಾಡು ಹಾಲು
- ನೋಟ್ ಓದು

To edit a pending reminder, open Memories → Manage items → Reminders, select the exact record, then Edit reminder. Update its text and future date/time; stale or already-due selections are rejected. The old alarm is kept until the replacement is scheduled and persisted. No network is used. Reminder times must be in the future. If no date is provided, today is assumed; use today, tomorrow, or an explicit YYYY-MM-DD date before the times. Multiple explicit times can be combined with “and”. Records are persisted locally and rearmed on boot, app update and permission restoration; overdue reminders are marked missed. Android Doze and manufacturer battery policies may delay delivery even when an exact-alarm permission is granted (especially alerts five minutes apart); timestamps are scheduling targets, not guaranteed delivery times. Actual device delivery, reboot behavior and speech still need a physical-device test. Optional HTTPS AI connection settings and `ask AI ...` now exist. Local engine trial settings list llama.cpp (recommended), Google LiteRT-LM and MLC LLM; selection saves a preference only; Ask local runs an explicitly imported model only when its runtime is present. No model download occurs automatically. No live credentials/model/deployment included; unknown commands never silently route to a provider. Calendar and WhatsApp commands only open drafts, with the user personally saving or sending. Explicit alarm commands hand off to the installed Clock app without skipping its UI; Saha cannot verify that the Clock saved the alarm or which date it chose. Optional WhatsApp notification access is read-only on explicit request, limited to current message notifications, not chat history. No Zoom API integration yet. Voice language can be selected; local speech and offline TTS availability vary by device. See [roadmap](docs/ROADMAP.md).

Floating voice supports explicit “ask local …” using the chosen imported local model. During generation the bubble remains visibly active; tapping cancels, holding stops the assistant. Local model and file jobs are mutually exclusive across the dashboard and floating service, with owner-specific cancellation. Voice questions are not silently saved or sent online; trained quality and actual phone speech still need separate verification.

## Local model management
Connections → Local engine provides candidate selection, explicit file import, size and runtime status, local testing, and an explicit removal of the private imported copy. The original file is not deleted and no download begins automatically.

## Permission diagnostics
Permission status shows current overlay, microphone, notifications/channel, exact-alarm, local speech engine and battery-exemption observations. It opens only the selected Android settings when you tap a button; no permission or exemption is requested automatically. Status is not proof of physical delivery.

## Private memory management
Manage items → Reminders also provides a date/time form and cancellation of one explicitly selected reminder, even if several reminders have the same time. Ambiguous or invalid local times are rejected.
Open Memories → Manage items to edit a saved note or shopping entry, delete one note, or mark a selected purchase bought. Changes stay local and a stale list cannot overwrite newer voice entries. Deletion requires confirmation.

## Paired offline memory transfer
Connections → Device pairing allows two Saha devices to exchange ephemeral P-256 public invitations and compare the same verification code over a trusted channel. Confirm separately on both devices. The derived 256-bit memory key is wrapped by Android Keystore and never included in an invitation. Select Export to peer or Import from peer for an encrypted, authenticated note/list file. The recipient previews before merging; sequence and data commit together to block replay. Disconnect removes the local pairing key. This is user-driven file transfer, **not live account sync or automatic network transfer**. Reminders, chats, credentials and notifications never enter the payload.

## Offline memory transfer
Use Memories → Transfer / backup to export an encrypted .sahabackup or preview and merge an imported file. Notes and shopping lists only, with a 12–128-character passphrase; no credentials, chats, reminders or notifications. Saha uses random salt, PBKDF2-HMAC-SHA256 (600,000 iterations), AES-256-GCM and explicit file-picker consent. Repeated imports merge exact entries without overwriting existing memory. This is manual file transfer, not continuous account sync. Keep the passphrase safe.

## License
MIT for the code in this repository. Third-party AI models and service terms are separate.

### Saved local comparison reports
Explicit benchmark runs save the latest completed synthetic report per llama.cpp or LiteRT-LM engine. Each report includes model SHA-256, timestamp, device, exact-match lower bound, review-needed answers, failures and median cold latency of nonempty answers. Cancelled runs never replace a previous completed report. Reports are local and can be deleted independently. No peak RAM metric or engine winner is claimed; no model is auto-downloaded. MLC remains evaluation-only.

### Opt-in local Wi-Fi transfer
With both devices already verified and on the same trusted private Wi-Fi subnet, select Receive on one device and type its temporary address and port on the other. The receiver authenticates using the paired key before any encrypted notes/list payload is sent; the recipient reviews before merging. The transfer closes after one attempt, up to 90 seconds, Stop, or leaving the app. No DNS, public destination, discovery, automatic background sync, or cloud hosting. Acknowledgment means a verified preview is ready, not that memory was merged. Physical Wi-Fi/device tests remain necessary.

### Per-question private local context
The in-app composer has separate, unchecked local-only options for recent local AI turns and saved notes/list. Only bounded complete records are included and the app displays what was omitted. Nothing is automatically attached, and the consent resets after use or switching chats. Local turns never enter the HTTPS history path, including when a local answer contains saved memory; older unclassified turns are excluded as well. Local answers remain text and never execute device commands. Trained quality with context still needs evaluation.


### Search and rename private conversations
Recent chats → Search chats searches saved titles, questions and replies locally, including Unicode text, without sending a search query to an AI provider. Manage history → Rename current chat changes only the saved title, not its messages. History is limited to 20 recent conversations, up to 30 turns each; it is not a permanent archive. Use the individual or all-history deletion controls when needed.


### Stop an online request
The composer has a Stop online AI request action. It cancels local waiting, requests transport shutdown off the UI thread, and prevents a late reply from being saved or spoken. A request already transmitted may still be processed by the configured provider; stopping does not promise remote cancellation or deletion. Floating-service Stop also cancels its pending online request.


### Shopping-list reminders with quantities
Say or type “remind me tomorrow at 18:00 to read shopping list” (or use multiple explicit times). Saha saves the current shopping entries, including the quantities you dictated, into the reminder message. Empty or overly long lists are rejected instead of creating incomplete reminders. The snapshot is local, appears in an expandable private notification, and is not changed by later edits. No automatic read-aloud or notification exposure on a locked screen is promised; review your Android lock-screen and reminder permissions.

### In-app voice draft
Tap Dictate to draft to use Android's available on-device recognition and the selected voice language. This only appends recognized text to the editable composer; it never runs a command, sends a message, or submits an AI request by itself. Cancel dictation, leaving the screen, an error, or a 30-second timeout ends capture; late callbacks are ignored. Existing text is preserved on cancellation or invalid input. No remote recognition fallback; microphone permission is optional. Real-device speech quality remains unverified.

### Find saved memory
Memories → Search private memory searches local notes, shopping and pending reminder text. Use `find memory carrots` or `ನೆನಪು ಹುಡುಕು ಹಾಲು` from typed or floating commands. Search is literal and case/Unicode-normalized, requires every term in the same record, shows categorized complete results (up to 12 in the dialog, up to 3 in read-back) and clearly reports additional matches. No AI provider or network is contacted; search never edits, exports, or deletes any record.


### English-first model planning and RAM tiers
Settings → Choose model profile (RAM) displays Android-reported total/available RAM and free storage. Lightweight targets 1–2 GB app RAM, Recommended 3–4 GB, and Advanced 5–7 GB. These are planning targets, not measured use, guaranteed compatibility, or runtime caps. The app suggests a balanced budget only when available RAM and storage fit conservative system headroom, otherwise a lightweight budget or none. Advanced is optional planning only; the current trial import limit remains 2 GiB per model. Engine choice and explicitly imported local file remain separate. No model is automatically downloaded, loaded, switched or connected by selecting a profile. Candidate file sizes are source-reported. Development CPU screening favored SmolLM3-3B Q4_K_M for answer quality; peak sampled RSS ~3.45 decimal GB, median cold time 8.36 s. Smaller SmolLM2 was faster but inaccurate. Android performance is unverified. See the [actual English-first model report](docs/MODEL_BENCHMARK_ENGLISH_2027-01-02.md).


### Model import preflight and identity
Before opening the selected model stream, Saha checks any declared size, the existing 2 GiB compatibility cap, and available storage with a 300 MB safety reserve. The atomic copy checks actual streamed bytes and rechecks storage; a changed/truncated document or insufficient storage aborts without replacing the existing model. Manage imported model → Inspect model fingerprint computes SHA-256 from the actual private file on demand (no inference, upload, download, or engine change). Known candidate hashes are labeled only when the bytes match; unknown fingerprints are explicitly unverified. A fingerprint does not establish Android answer quality or model safety.

### Snooze a delivered reminder
On Android 12 or later, a Saha reminder notification offers Snooze 5 min or Snooze 10 min. Android requires device authentication for the action. Saha schedules a fresh local alarm and dismisses the original only after saving the replacement; a stale action cannot replace a pending snooze. No network or new permissions. Android and OEM battery policy may delay the new notification.

### Local short-answer candidates
The lightweight model profile identifies Qwen2.5-1.5B-Instruct Q3_K_M as a provisional desktop-tested candidate. The existing Recommended budget retains SmolLM3-3B as a trial candidate; physical Android answer quality is not yet verified. The supported Qwen3 ChatML template uses an explicit no-thinking prefix for short answers; if an unexpected unfinished leading thought block is generated, Saha reports that no usable final answer was returned. Other model templates retain prior formatting. No model is bundled, automatically installed or switched, and model answers do not execute actions.

### Offline calculator
Say or type `calculate 17 + 26`, `calculate (17 + 26) times 2`, `calculate 15% of 240`, or `calculate 15% off 240`. A bounded decimal arithmetic grammar performs basic arithmetic, parentheses and percentages without a language model or internet. Exact results are decimal; nonterminating division uses 12 decimal places and is explicitly approximate. Invalid, overly large or unsupported expressions are rejected rather than guessed.

The primary default candidate is Qwen2.5-1.5B-Instruct Q3_K_M (advisory only). Activating a default or obtaining a model for a phone remains subject to explicit owner approval and real-device validation. Budget guidance is separate from that candidate; choosing a budget does not change any model.

### Confirmed in-app model downloads

Connections → Local engine → Download model (recommended) lists three pinned Apache-2.0 GGUF candidates. Qwen2.5 is preselected for the lightweight desktop trial, not activated. Review the model size and network, then explicitly confirm Download. By default only validated unmetered networks are allowed; each transfer binds to its permitted network and stops if the network is lost. Metered transfer requires a separate checkbox each time. The exact file length and full SHA-256 must match before atomic private replacement; cancellation or failure retains the old copy. Existing import/removal and engine/profile choices are unchanged. No automatic download, provider change, model execution or physical-phone performance claim.

### Daily reminders

Say `remind me daily at 7:30 am to study` or choose **Repeat daily at this time** when adding/editing a reminder. The next single occurrence is persisted in the time zone shown at scheduling. Days when the chosen wall-clock time is ambiguous or nonexistent are skipped. A missed daily reminder produces at most one missed notification, then advances to the next future occurrence; snooze is independent of the next daily occurrence. Cancel the series in Manage reminders. Delivery still depends on Android permissions, battery policies and device reliability; no network required. Recurring shopping-list snapshots are not supported.

The dashboard's **Local model setup** button opens model recommendations, available device RAM/storage and current engine status directly. Getting a recommended model still requires explicit review and confirmation. Imported model management and manual imports remain available, with no automatic engine selection or load. Model guidance gives sampled development CPU memory, not Android measurements.

Explicit `timer 5 minutes for tea`, `set a timer for 1 hour 20 minutes` and `show timers` use the installed Clock application's native timer intent. The maximum duration is 24 hours; no inferred action, network or new permission is required. Clock owns countdown and dismissal; Saha requests the timer with skip-UI disabled and does not claim delivery until checked in Clock. See [Android AlarmClock API](https://developer.android.com/reference/android/provider/AlarmClock).

### Local phone memory diagnostics
In **Connections → Local engine → Manage llama.cpp model → Manage imported model → Run local question**, an explicit trial reports cold inference time and sampled app process proportional set size (PSS): baseline, highest observed value, increase and sample count. The explicitly run synthetic benchmark also includes this diagnostic in its locally saved report. Samples are taken around and during the trial; short peaks may be missed. This is the entire app process's memory, including a share of shared pages, not model-only RAM or a precise maximum. No telemetry, new permission, automatic model download or background sampling outside the requested trial. Actual trained performance varies by device. See [Android memory metrics](https://developer.android.com/topic/performance/memory/guide/concepts).
