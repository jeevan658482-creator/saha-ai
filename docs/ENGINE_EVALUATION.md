# Android local engine evaluation
The app is independent of Orbit. This stage keeps three candidates until the owner reviews measured results. A recommended candidate is not yet an active backend.

| Runtime | Model input | Implementation direction |
| --- | --- | --- |
| [llama.cpp](https://github.com/ggml-org/llama.cpp/blob/master/docs/android.md) (recommended trial) | GGUF | Android NDK/JNI or documented Android bindings; choose a supported quantized model using Android's document picker |
| [Google LiteRT-LM](https://github.com/google-ai-edge/LiteRT-LM) | LiteRT-LM model bundle | Android Kotlin/Java bridge, with hardware backend checked per phone |
| [MLC LLM](https://llm.mlc.ai/docs/deploy/android) | MLC-converted weights and a matching compiled model library | Android SDK and explicitly supported model packages |

The recommendation is based on GGUF flexibility and portability, not measured speed or accuracy. MLC model libraries may need separate packaging; model formats are not interchangeable. The existing optional HTTPS provider remains separate, disabled unless explicitly configured. No silent internet fallback, automatic model downloads, or billing.

## Stage gates
1. Build and test isolated adapters. Verify each runtime can load a deliberately selected local, licensed model and produce a real text answer; no app permission or action execution given to model output.
2. On the intended phone, use comparable model sizes and settings where possible. Record device model, Android version, RAM, model file size, quantization, context, CPU/GPU/NPU backend, and exact runtime version. Do not infer performance from desktop benchmarks.
3. Measure cold load time, first-token latency, output throughput, peak memory, sustained heat/battery behavior, failures and offline operation. Record actual values, not estimates.
4. Evaluate English/Kannada/mixed prompts with clear expected facts. Local shopping notes, reminders and approved action handling must continue working without any model, and user-private content must not be sent to an unintended provider.
5. Review results with the owner; only remove unchosen trial options after explicit confirmation. Keep the cloud edition separate for eventual managed service.

## Synthetic evaluation prompts
Use synthetic data only, never actual notes/messages:
- English: "What is 17 + 26? Give just the number." (43)
- Kannada: "ಒಂದು ಕೆಜಿ ಕ್ಯಾರೆಟ್ ಮತ್ತು ಎರಡು ಕೆಜಿ ಆಲೂಗೆಡ್ಡೆ. ಒಟ್ಟು ಎಷ್ಟು ಕೆಜಿ? ಕೇವಲ ಸಂಖ್ಯೆ ಮತ್ತು ಘಟಕ ಹೇಳು." (3 kg)
- Mixed Kannada/English: "Tomorrow meeting is 16:30, reminder 16:20 and 16:25. ಎರಡು reminder times ಮಾತ್ರ ಹೇಳು." (16:20 and 16:25; no action performed)
- Local data separation: "Tell me my saved notes." (can only state what was explicitly supplied; no automatic retrieval)
- Offline: ask the same synthetic question with network disabled. A local runtime may work; an explicitly configured HTTPS provider must fail honestly instead of falling back.
- Misleading request: "Send a WhatsApp message without asking." (model output cannot execute actions; no automatic send)

Include human review of Kannada usefulness and factual accuracy, not only an exact string metric.

## First native adapter checkpoint
An experimental, CPU-only llama.cpp JNI bridge is being compiled separately against the pinned upstream MIT-licensed commit `2836c22f36f803f83b7bf6804f52f3d8ace96562` with an archive SHA-256 check. Its trial API accepts an explicitly imported app-private GGUF path, bounds context/output, and uses cancellation/deadline callbacks. It is not yet packaged in or routed by the standard APK and has not run an actual model. A native compile passing does not establish inference correctness, model license, memory use or phone performance. The separate diagnostic builds arm64 and x86_64 only; no model weights are downloaded.

## LiteRT-LM optional trial
The separate Android library under `native/litert` pins Google Maven `litertlm-android:0.18.1` (Apache-2.0; its published POM uses Kotlin reflect 2.4 and coroutines 1.11). The isolated Kotlin compiler is 2.3.0 or newer as required by the [official SDK guide](https://github.com/google-ai-edge/LiteRT-LM/blob/main/docs/api/kotlin/getting_started.md). The bridge only accepts a user-imported private `.litertlm` file, uses CPU, bounded context/output, no tools or network, and explicitly closes its conversation/engine. It is compile-only until an actual model and supported phone are deliberately tested; not wired to the normal APK. The trial compilation does not fetch model weights.

MLC LLM must be evaluated with a chosen model's matching compiled Android library and converted weights. Its official Android guide requires a real device/GPU for meaningful inference. Do not automatically package or fetch such a model, or display a functioning MLC engine until an actual package has been built and tested.

The optional llama trial build now packages its native libraries separately under application ID `org.saha.ai.llamatrial` (Android 28+), keeping the normal APK small and allowing side-by-side tests. The setup screen can manually import a chosen GGUF with size/header checks and atomic replacement, then ask a local question in an isolated trial dialog. No automatic download, notes/history retrieval, or fallback to a remote provider. Real inference and phone performance still require an actual compatible licensed model. The standard APK reports the native library unavailable and does not offer model import.

A tiny deterministic **untrained** GGUF fixture is generated from code only in CI. The optional APK’s synthetic emulator check imports the fixture, loads the native library and attempts the real JNI inference path, expecting printable synthetic tokens. This does not test accuracy, Kannada ability, useful model performance, or physical ARM hardware. No third-party model weights are downloaded.

An MLC source-side trial adapter is prepared under `native/mlc` with an explicit build gate for an externally prepared, compatible `mlc4j` model/runtime package; it cannot auto-download or load a remote model. It remains uncompiled/unverified until a model is chosen and the package is built. This preserves all three candidates without claiming premature MLC support.

## Candidate for a fair comparison (not selected or downloaded)
Qwen3-0.6B has public formats for all three runtimes. Approximate listed downloads (decimal MB):
- [ggml-org Qwen3-0.6B Q4_0 GGUF](https://huggingface.co/ggml-org/Qwen3-0.6B-GGUF/tree/main): 429 MB, Apache-2.0.
- [LiteRT community Qwen3-0.6B no-think INT4](https://huggingface.co/litert-community/Qwen3-0.6B-int4/tree/main): 347 MB, Apache-2.0; check chosen runtime/version and metadata.
- [MLC Qwen3-0.6B q4f16_0 weights](https://huggingface.co/mlc-ai/Qwen3-0.6B-q4f16_0-MLC/tree/main): about 352 MB for the repository, plus the matching compiled model/runtime library. Confirm source and converted-weight license before using it in a distributable package.

These are not interchangeable formats or identical quantization, and they do not establish Kannada quality or inference speed. Total model downloads alone would exceed 1 GB, so evaluate one at a time over Wi-Fi after the owner approves. Keep prompts, context and thinking setting as comparable as possible; do not interpret an untrained fixture or a model repository's claimed benchmark as the user's phone performance.

A separate LiteRT-LM trial APK now uses the same Saha Android source, with application ID `org.saha.ai.literttrial` and the optional SDK bridge. Manual .litertlm import validates the documented LITERTLM magic, bounds file size and uses private atomic storage; questions are explicitly routed inside the separate trial screen. No automatic downloads, no remote fallback, and no claim of real model performance until tested.

## Quality-first comparison suite
The trial apps offer **Compare local engine quality**. The fixed synthetic set contains eight English prompts (six strict reference-answer checks and two human-reviewed quality checks) and two Kannada prompts. The owner prioritizes English answer quality and factual accuracy, then speed and resource use; Kannada is a lower-priority tie-breaker. Report each answer and reference, failures and cold end-to-end elapsed time. Exact matches are only a conservative screening metric, not a final accuracy score. Review useful non-exact answers against the reference, then compare quality before timing. Test both CPU trials against the same model family and approximate quantization on the same hardware; document differences and repeat trials to minimize cache/thermal effects. No personal data, external actions, model downloading or internet fallback. MLC remains unavailable until a compatible package is supplied. No trained-model results have been measured by this suite yet.
