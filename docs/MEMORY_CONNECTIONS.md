# Permission-based memory transfer foundation

This is an isolated, tested codec, not a live connection or completed sync. It encrypts just notes and shopping-list strings using AES-256-GCM with a new random nonce and authenticates the sender and recipient IDs. The receiver requires the same independently established pairing key, expected peer IDs, and a strictly increasing sequence number. It rejects tampering, a different key or recipient, oversized content, unsupported versions, and stale sequences. No app data is exported, no LAN server or cloud database is started, and no peer is discovered automatically.

Before wiring a real connection:
- Agree on authenticated device pairing and key exchange. Never use a short PIN directly as an AES key; verify pairing identity out-of-band and protect keys in the device's platform keystore. Use separate keys per peer, allow revocation, and avoid logging keys.
- Require explicit opt-in on both devices and a preview showing only selected categories, target device and data size. Store replay state atomically with the confirmed import, and define retries and conflict resolution (no silent overwrites). A sync is not a backup; do not discard local content merely because a peer is offline.
- Use an authenticated, encrypted transport, or explicit local file transfer, after review. Memory remains local until deliberate consent. No WhatsApp history, tokens, model weights, alarms, or account credentials are included. Reminders need a separate agreed sync policy to avoid alerts being duplicated across devices.
- Managed cloud-account sync is a distinct future architecture, not this open-source offline transfer. Do not activate it or require a cloud account.
