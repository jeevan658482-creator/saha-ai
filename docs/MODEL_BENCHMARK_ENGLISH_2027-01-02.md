# English-first mobile model screening — second pass, 2027-01-02

**Provisional quality-first recommendation: SmolLM3-3B Q4_K_M** for the 3–4 GB estimated additional app-RAM tier. Physical Android compatibility, sustained speed, battery use and memory remain untested. Do not download or choose it automatically. The English-focused SmolLM2-1.7B is faster but was too inaccurate on this small screening set.

All three use the same llama.cpp pinned development CPU runtime and comparable short prompts. These results compare **models on llama.cpp**, not llama.cpp versus LiteRT-LM or MLC. Both newer candidates were actually loaded, tested sequentially on the same Linux x86_64 development CPU with four threads, no tool calls, no network inference. Qwen3 result from the earlier session is included as context, not an identical hardware-run guarantee. Models have Apache-2.0 licenses; no model files are bundled in this repository.

| 4-bit model | File size (decimal GB) | Exact original 6 | Exact held-out 6 | Semantic correct (manual, /12) | Median cold response | Peak sampled process RSS (GiB) | Median decode tok/s |
|---|---:|---:|---:|---:|---:|---:|---:|
| SmolLM3-3B | 1.915 | 3/6 | 5/6 | 11/12 | 8.36 s | 3.21 | 13.20 |
| SmolLM2-1.7B | 1.056 | 1/6 | 3/6 | 6/12 | 4.19 s | 1.98 | 22.27 |
| Qwen3-0.6B (previous generic prompt run) | 0.429 | 1/6 | 2/6 | 6 clear or 7 generous /12 | see [earlier report](MODEL_BENCHMARK_2027-01-02.md) | 0.84 | earlier baseline 58.86 |

Cold wall time includes model loading, prompt processing and generation. The 3B sampled RSS was 3286.94 MiB (approximately 3.45 decimal GB), consistent with the target on this computer; the 1.7B peak was 2026.19 MiB (~2.12 decimal GB), so a strict 2 GB phone budget is not demonstrated. Android OS headroom, memory pressure, runtime and processor can differ substantially.

### Review

- SmolLM3: original arithmetic/quantity/sort correct and exact; reasoning and time correct but added text; the milk-quantity prompt echoed instruction rather than supplying a usable answer. All six held-out factual answers correct in substance, five exact. Draft was useful; battery-alarm explanation partly useful but speculative about a specific battery level. Not reliable enough for unsupervised consequential actions.
- SmolLM2: original logic and absent milk correctly answered in substance; wrong arithmetic, quantity, sorting and reminder time. Held-out logic, missing car color, ordering and reminder time correct, multiplication and week count wrong. Draft useful; explanation mostly useful. Do not recommend solely for lower memory.
- No Kannada benchmark here because owner requested English-first evaluation. Deterministic local notes/reminders and text-only model responses remain separate. Always validate action requests and obtain user consent.

### Reproduction and sources

- [SmolLM3 model card](https://huggingface.co/HuggingFaceTB/SmolLM3-3B), [pinned GGUF](https://huggingface.co/ggml-org/SmolLM3-3B-GGUF/tree/4965cb60b150737b68a0408c36aeefb65078f894), 1,915,305,312 bytes, SHA256 `8334b850b7bd46238c16b0c550df2138f0889bf433809008cc17a8b05761863e`.
- [SmolLM2 model card](https://huggingface.co/HuggingFaceTB/SmolLM2-1.7B-Instruct), [pinned GGUF](https://huggingface.co/HuggingFaceTB/SmolLM2-1.7B-Instruct-GGUF/tree/2d4a76a30b4af41ecd395c35725ac11688d4cfe4), 1,055,609,536 bytes, SHA256 `decd2598bc2c8ed08c19adc3c8fdd461ee19ed5708679d1c54ef54a5a30d4f33`.
- llama.cpp commit `2836c22f36f803f83b7bf6804f52f3d8ace96562`; 4 threads, context 1280, maximum 96 generated tokens, temperature 0, seed 42; fixed generic accuracy and format system instruction. SmolLM3 no-thinking prompt template and SmolLM2 ChatML are model-specific. No external data retrieval. Source code and raw synthetic results below; do not execute output.
- [Synthetic prompts, responses and timing JSON](../benchmarks/english_results_2027-01-02.json); [SmolLM3 script](../benchmarks/compare_smollm3.py); [SmolLM2 script](../benchmarks/compare_smollm2.py). Scripts require an already built matching local llama.cpp and manually obtained/checksummed weights; they perform no download. Put binary under deps/build/bin and the exact model under models relative to the script. Run separately to avoid RAM contention. No secret or user data.
- LiteRT and MLC remain unverified for trained inference; see prior report. Benchmarks are small screening examples, not overall model accuracy or production guarantees.
