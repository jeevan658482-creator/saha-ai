# MLC LLM trial (not enabled)
This source-side adapter targets the documented Android JSON FFI API at upstream MLC LLM commit `f84d991c7da97a210af740e670f451b01662f5e1`. It requires the owner to choose a compatible, licensed model and explicitly prepare a matching Android `dist/lib/mlc4j` package with the official [MLC Android SDK](https://llm.mlc.ai/docs/deploy/android). The app must have local converted weights imported separately; no automatic download is enabled in this adapter. The official SDK requires a real mobile GPU for useful Android testing; emulator-only results are not sufficient.

When the package is available, with a compatible JDK 17 / Android SDK 34 toolchain, use an AGP-compatible Gradle:
```
gradle -p native/mlc :bridge:assembleDebug -PmlcPackageDir=/absolute/path/to/approved/dist/lib/mlc4j
```

This scaffold is not yet build- or inference-tested because the model-specific package is not available and no model download was approved. The direct JSON FFI adapter intentionally avoids the upstream high-level raw JSON logger and does not offer automatic model tools. Test model reload, OpenCL support, stream IDs, timeouts, unloading, and actual native thread termination before connecting it to the app. The upstream Java API has no public request-abort method in this revision; the timeout bounds collection, not guaranteed native shutdown. A separate trial process is required before exposing cancellation as reliable.
