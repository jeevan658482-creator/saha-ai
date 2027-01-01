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

## Status
Implemented: initial native Android source, foreground floating control, deterministic local command core, note persistence, exact-alarm scheduling path, MIT license and core test harness. Not yet verified on phone; no deployed cloud/site, billing, WhatsApp or Zoom connection.

## January 1, 2027 validation
- 23 deterministic command checks passed (notes, recall, shopping, exact IST timestamps, unsupported commands and failures).
- Android API 35 source compilation, resource link, DEX packaging and debug signing completed using official Android SDK platform/build-tools 35; APK v2 and v3 signatures verified.
- Gradle CI configuration is included but the Gradle workflow has not run yet. No physical phone or emulator runtime test has been performed.
- GitHub publishing is blocked pending owner sign-in. Local commits preserved; app not yet publicly released.
