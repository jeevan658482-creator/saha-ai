# Security and privacy
Saha AI is an early development project, not production-ready.

- Microphone recording is initiated by a tap and requires OS permission. Voice capture is routed through on-device recognition when supported; local TTS only. No ambient listening or voice recordings stored by Saha.
- Notes, shopping items and reminder records remain inside Android private app storage. Users may review/clear notes; the app does not upload them automatically. App backup is disabled.
- Optional Android notification access is broad at the OS level. The app filters only currently active WhatsApp/Business notifications on explicit read request, does not persist them, and never sends messages automatically. Calendar/WhatsApp drafts require review by the user.
- AI connection is off by default; only “ask AI” text goes to an explicitly configured HTTPS provider. No redirects, cleartext network, silent fallback, implicit note history or tool execution. Bearer credentials are encrypted with Android Keystore, never embedded in code or URLs.
- Managed server code is disabled by default, requires an owner token and daily atomic request limit, accepts only the configured model and one bounded question. Actual Workers AI account-wide free compute limits must be separately enforced by the owner; never enable paid billing without authorization.
- No telemetry, paid service, live hosted database, unrestricted cross-device access, Zoom OAuth credentials or public release yet.
- Do not commit passwords, private signing keys or API tokens. Report a vulnerability without real personal data; do not test another person's systems without permission.
