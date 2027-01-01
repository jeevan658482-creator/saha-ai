# Android release updates

Saha AI checks the official GitHub release manifest when the standard app opens (at most every six hours) or when the user taps Check for updates. A new version code is required. The app downloads the APK only after the user taps Update, enforces a size limit, verifies SHA-256, package, version and the installed signing certificate, then opens Android's package installer with temporary read access. The user must approve the installation. No silent installs, third-party URLs, downgrades or model downloads.

## Release prerequisites

- Keep the package ID and release signing certificate fixed. The dedicated encrypted repository secret `SAHA_RELEASE_SEED` contains one randomly generated 256-bit seed. Never print, publish, rotate casually or expose it. The signing script derives a P-256 key and deterministically signs its fixed self-signed certificate. An existing release certificate mismatch aborts publication. Keep a secure owner-controlled recovery plan before broad public distribution; loss of the seed prevents future in-place updates.
- Increment `versionCode` and `versionName` in app/build.gradle for each published release. Run all tests and the two-version Android update workflow, including notes, shopping and reminder retention.
- Run **Signed Android release** (manual dispatch, publish=false) to generate a non-debuggable, signed candidate APK plus manifest. Confirm checks and fingerprint before running publish=true. Commit-only changes do not trigger installation.
- GitHub Release assets must have exactly the names Saha-AI.apk and saha-update.json. The latest published release is the update channel.
- The previous CI debug APKs are development builds signed with disposable debug keys and may not be upgradable to the permanent release identity. Do not uninstall an existing app with valuable data; arrange export or migration first. The first permanently signed APK is the intended last manual download. Physical phone installation and OS-specific behavior still require verification.
