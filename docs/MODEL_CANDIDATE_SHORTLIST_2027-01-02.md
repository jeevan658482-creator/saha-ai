# English-first model selection: next screening candidates (2027-01-02)

The current provisional 3–4 GB app RAM candidate remains SmolLM3-3B Q4_K_M. Our measured development CPU result was 11/12 semantically correct, 8/12 exact, 3.45 GB peak sampled RSS, 8.36 seconds median cold latency. SmolLM2-1.7B was faster but less accurate and used 2.12 GB peak; Qwen3-0.6B was weak at formatting. See [measured report](MODEL_BENCHMARK_ENGLISH_2027-01-02.md). None establishes Android answer quality or a final engine winner.

The next shortlist is based on source-reported metadata only. All three candidates use the Apache-2.0 license. Files have not been downloaded or tested. The current Android cold-inference guard estimates 2 × local file bytes + 128 MB, plus a separate system RAM reserve; these estimates are not model memory measurements or compatibility promises.

| Candidate | Source file size | App RAM guard estimate | Intended screening tier | Evidence status |
| --- | ---: | ---: | --- | --- |
| Qwen2.5-1.5B-Instruct Q3_K_M | 924 MB | ~1.98 GB | Lightweight (1–2 GB) | Metadata only; possible quality loss from Q3 |
| Qwen2.5-1.5B-Instruct Q4_K_M | 1.12 GB | ~2.37 GB | Between lightweight and recommended | Metadata only |
| Qwen3-1.7B Q4_K_M | 1.28 GB | ~2.69 GB | Between lightweight and recommended | Metadata only; non-thinking format for short answers |

The advanced 5–7 GB tier stays planning-only. The 2 GiB private model import cap has not changed. A larger model, higher quantization, or an English-oriented architecture does not automatically yield higher accuracy. Do not automatically download, switch or enable any model.

## Fair comparison next

Run the same 14 synthetic prompts (12 reference answers and two human-reviewed responses) with the pinned llama.cpp runtime on the development CPU, one model at a time: 4 threads, context 1280, 96 tokens, temperature 0, seed 42. This matches the earlier reproducible screen and the app's greedy short-generation intent, not the Qwen3 provider's suggested sampling optimum. The Qwen3 no-thinking generation prefix follows its published tokenizer template. Measure strict exact format separately from semantic correctness; flag missing/failed/overlong responses, false action claims, and hallucinations. Record cold latency, sampled RSS, and token rate where available. Select by quality and accuracy first, then speed/RAM, with actual phone testing required before a default. The test suite is too small for overall accuracy claims.

[Local runner](../benchmarks/compare_qwen_candidates.py) requires an already obtained exact SHA-matched local GGUF and already built local llama-completion, takes a new output directory, and does not download or send anything. Its self-test checks templates, prompts, scoring and checksum refusal; it does not infer from any model. Raw result files should include synthetic prompts only, never personal memory. Review output as untrusted text and never execute model-generated actions.

Sources:
- [Qwen2.5 Q3 source and checksum](https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/blob/main/qwen2.5-1.5b-instruct-q3_k_m.gguf) `58cb5c05ecef48e82961f1a2be6544145ea26136f69dddda4bbbd092f0e4b993`
- [Qwen2.5 Q4 source and checksum](https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/blob/main/qwen2.5-1.5b-instruct-q4_k_m.gguf) `6a1a2eb6d15622bf3c96857206351ba97e1af16c30d7a74ee38970e434e9407e`
- [Qwen3 Q4 source and checksum](https://huggingface.co/ggml-org/Qwen3-1.7B-GGUF/blob/main/Qwen3-1.7B-Q4_K_M.gguf) `d2387ca2dbfee2ffabce7120d3770dadca0b293052bc2f0e138fdc940d9bc7b5`; [model documentation](https://huggingface.co/Qwen/Qwen3-1.7B); [published tokenizer configuration](https://huggingface.co/Qwen/Qwen3-1.7B/blob/main/tokenizer_config.json).
- Sources checked Jan 2. All weights require deliberate separate acquisition; no mobile model was installed or selected in this checkpoint.
