# Managed AI endpoint (disabled development scaffold)
No account, deployment, model or billing change was made. This template supports the same HTTPS chat-completions protocol as the app connection screen. It requires a chosen AI model, an explicit enable flag, a strong server-side owner token, and a per-day request quota. A durable object serializes quota consumption before inference, preventing concurrent requests from exceeding the configured request cap. Provider's account-wide free compute allocation is separate and must be a hard limit; this cap does not estimate neurons or guarantee zero cost on a paid plan.

- Do not publish secrets in GitHub or embed provider credentials into the APK.
- No notes, history, voice, tool execution, or analytics are transmitted from the app to this endpoint by default. The user specifically says or types 'ask AI ...'.
- No model has been selected. Cloudflare login, deployment, identity/sync design, public service and paid plans are deferred for discussion.
- For local development run `node --test server/test/*.test.mjs` (all network/model calls mocked).
- For a future self-hosted connection, configure an existing OpenAI-compatible **HTTPS** endpoint and an owner-authorized token in the app; cleartext and redirects are rejected.
