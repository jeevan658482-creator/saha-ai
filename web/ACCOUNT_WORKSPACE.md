# Saha AI authenticated web workspace (development foundation)

This is **source and test only**, not a hosted service or production-ready account platform. It reuses the approved responsive light/dark design and CSS. The separate static design preview remains `web/index.html` + `web/app.js`, never an authentication boundary. This server serves only `account.html`, `account-app.js`, shared styles and account styles; it does not serve the preview route or automatically fall back to simulated sign-in.

## Run locally

Requires Node.js 24 (built-in HTTP and SQLite, no runtime npm dependencies). From this repository:

    SAHA_WEB_ALLOW_SIGNUP=true node server/web-account.mjs

Open `http://127.0.0.1:8080`. Create a local account using an email-shaped identifier, name, and password of at least 12 characters (maximum 256 UTF-8 bytes). No email is sent. Disable account creation by restarting without the signup flag after creating required accounts. Use a new browser session to test isolation. The default private database directory `saha-web-data/` is ignored by Git; do not upload or commit it. Only synthetic accounts are used by tests.

Configuration:
- `SAHA_WEB_DATA_DIR`: private persistent directory, 0700, database file 0600, no symlinks; backup and protect it on the server.
- `SAHA_WEB_PORT`: 8080 by default; `SAHA_WEB_HOST` can be 127.0.0.1 or ::1 only.
- `SAHA_WEB_ORIGIN`: exact external origin, default `http://127.0.0.1:8080`. If port changes, set origin accordingly. For remote access a separately configured TLS reverse proxy must preserve the external Host header and enforce HTTPS; bind the server only to loopback. The HTTPS configuration sets a Host-prefixed Secure cookie, but proxy/TLS deployment has not been tested. HTTP is allowed only on loopback for local development.
- `SAHA_WEB_ALLOW_SIGNUP`: false unless explicitly set to true. Avoid public unrestricted registration.
- `SAHA_WEB_MODE`: self-hosted (default) or managed. This changes the displayed configuration label, not the shared interface or authentication rules. Managed hosting, replicated storage, email identity/verification, recovery, multi-instance abuse controls and provider setup are **not implemented**.

## What works

Server-side accounts with salted scrypt hashes, 12-hour expiring random sessions (only the token digest is stored), session rotation on authentication and revocation on logout. Open tabs clear and revalidate their workspace on same-origin sign-in/sign-out announcements; no private state is broadcast. HttpOnly SameSite=Strict cookies, Secure cookie on HTTPS configuration, same-origin mutation checks, explicit CSRF header, no CORS, request limits, authentication rate limits and CSP. User data is queried by authenticated server-side ID only. Server revisions prevent stale cross-tab writes. Chat history, notes, shopping, and dated or untimed reminder plans persist independently for each account. No API accepts a caller-selected user identifier.

The chat runs explicit deterministic personal commands on the server; replies are labeled Local command. Ordinary questions in local-command mode never call a model. Explicit local AI is available only if the server owner enables it as described below. No external accounts or credentials, notifications, Android synchronization, automatic actions or messaging are enabled. Reminder plans are not browser/device alarms. The APK link is the existing signed Android release, explicitly downloaded by the user; web accounts are separate from Android.

## Optional local AI (disabled by default)

Run a trusted, already-installed llama.cpp server or compatible local implementation on **127.0.0.1**, with a chat model already loaded and its model alias known. The account server never downloads models, uses cloud APIs, or forwards browser credentials. For example (substitute the configured model alias):

    SAHA_WEB_LOCAL_AI=true SAHA_WEB_LOCAL_AI_PORT=8081 SAHA_WEB_LOCAL_AI_MODEL=my-local-model node server/web-account.mjs

Restart the account server to change the configuration. The UI shows “Configured”, not “Connected” or “Healthy”, until a real request is made. Click **Ask local AI** for an explicit single-message request. Normal **Send** still runs personal commands locally. No automatic memory, history, notes, reminders, shopping, account name or session tokens are sent; the model only receives the current text, configured model name, and generation parameters. Replies are labeled Local AI; they cannot execute actions. The user's prompt and reply are saved in that user's history after successful completion; failed, canceled, unauthorized or stale requests do not save a reply. Stop AI requests cancellation; a completed reply may already have been committed in a race, and the model backend may continue computing until it detects a disconnected client. Refresh to confirm.

The adapter uses a literal IPv4 loopback destination, fixed /v1/chat/completions route, no redirects, proxy or DNS, no model authentication token, one in-flight request per web server, per-user rate limit (6/min), maximum 500 prompt characters/2 KB, 512 requested output tokens, 64 KiB HTTP response, 6,000 output characters, 45-second wall-clock timeout. Length-limited replies are labeled. The trusted local server must itself be configured not to forward prompts elsewhere; Saha cannot prove what a third-party process does. This is a non-streaming and single-turn local adapter, not a model quality benchmark or hosted AI. No provider is connected by default.

## Tests

    node --test server/web-test/web-account.test.mjs

Optional real browser smoke (Python 3.12 and Playwright 1.62.0):

    python -m pip install playwright==1.62.0
    python -m playwright install chromium
    python server/web-test/browser-smoke.py
    SAHA_BROWSER_FIXTURE=true python server/web-test/browser-smoke.py

An installed compatible executable can be specified by CHROMIUM_PATH. The web-only workflow runs these against a disposable server and synthetic accounts and an explicitly labeled synthetic model fixture. It does not establish trained-model behavior. It does not deploy or use secrets.

## Before production

Independent security review, deployment/TLS and reverse-proxy verification, credential recovery/verification and account removal/export, server database backup/restore and encryption policy, robust abuse handling across processes, and load testing remain necessary. The current process-local rate limiter keys by socket address and normalized account digest; behind a loopback reverse proxy it does not identify individual client IPs. No proxy headers are trusted. This foundation uses a single local SQLite process and a small per-account quota; it is not a managed distributed backend. Data is protected by OS file permissions, not encrypted at rest by this application. No production release, external account, billing, Cloudflare change, or user data has been made.
