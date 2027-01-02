# Saha AI Web

The browser interface and native Java Android app share the same light/dark design and navigation, in one repository. Android local data and web accounts are separate; no automatic cross-device sync.

## Real authenticated workspace (self-hosted)

Requires Node.js 24. From the repository root:

```sh
SAHA_WEB_ALLOW_SIGNUP=true node server/web-account.mjs
```

Open **http://127.0.0.1:8080**. On PowerShell set `$env:SAHA_WEB_ALLOW_SIGNUP = "true"` before running Node. Create your local account, then disable signup by restarting without that environment variable. The server implements real password hashing, sessions and isolated SQLite persistence for chats, notes, shopping items and planned reminders. Export/clear/delete are explicit account actions; deletion has no recovery and cannot guarantee physical erasure. Browser reminder plans do not deliver Android alarms. AI is disabled by default; an explicitly configured, trusted loopback provider can handle single-message requests through **Ask local AI**. Tests used a synthetic fixture, not a trained model.

See the [complete account workspace guide](ACCOUNT_WORKSPACE.md) for configuration, privacy controls, local AI and tests. This is runnable development source, not a hosted managed website. No Cloudflare deployment, live cloud AI, email verification or production account recovery.

## Static design preview

For interface inspection only, from the repository root:

```sh
python3 -m http.server 8080 --directory web --bind 127.0.0.1
```

Open **http://127.0.0.1:8080**. Stop the account server first if the port is in use. The `index.html` / `app.js` design preview has simulated sign-in, illustrative sample content and temporary deterministic actions; it does **not** collect credentials, authenticate accounts, store durable user data, connect AI or schedule alarms. Theme preference alone is saved locally. Do not deploy it as a production authentication boundary. The Android APK download is explicit; it does not auto-install.

Both views share responsive navigation, chat, dashboard, memories, shopping, reminders, connections and settings. The [shared interface specification](../docs/UI_DESIGN.md) explains the design. Production readiness is tracked in the [roadmap](../docs/ROADMAP.md).
