# Trained local model screening — 2027-01-02

**Decision:** Do not select Qwen3-0.6B Q4_0 as Saha's final assistant model on the evidence below. Keep all three runtime choices. This is a small screening experiment, not a ranking of engines or a Realme phone benchmark.

## Reproducibility

- Linux x86_64 development computer, 4 CPU threads; no GPU and no phone.
- llama.cpp commit `2836c22f36f803f83b7bf6804f52f3d8ace96562`; pinned archive SHA-256 `c39053473181d735272c1d0b0362888a6eacbc749b936ffea34861eccb1a2a91`.
- [Qwen3-0.6B-Q4_0 GGUF](https://huggingface.co/ggml-org/Qwen3-0.6B-GGUF/tree/afe8ad3577aa22500b3cd1c880f153b3b0e1cae8), 428,970,080 bytes, SHA-256 `da2572f16c06133561ce56accaa822216f2391ef4d37fba427801cd6736417d4` verified.
- Cold subprocesss per prompt: `llama-completion -m MODEL -p PROMPT -n 96 -c 1280 -t 4 --temp 0 --seed 42 --no-conversation --no-display-prompt --simple-io`. Use Qwen user/assistant chat markers and prefix assistant with empty think block. No model output executed, no personal data or network fallback. Wall times include model load and prompt processing; the process RSS was sampled every 50ms, not total machine memory. Exact answer matching lowercases, strips whitespace and terminal punctuation.
- Follow-up used the same prompts and settings plus a generic system prompt: "You are a helpful assistant. Give accurate, concise answers. Follow the requested answer format exactly. If the answer is unknown, state that. Do not claim actions were performed unless confirmed." Six new prompts examined robustness. These are not unbiased overall accuracy estimates.

## Baseline (10 prompts)

| Prompt | Required answer | Observed result |
|---|---|---|
| 17 + 26 | 43 | Correct value; extra equation |
| 750g + 250g | 1000 | Correct value; extra equation |
| All roses are flowers; some flowers fade quickly; must all roses fade quickly? | no | Incorrect yes; invalid syllogism |
| Meeting A 16:30; reminder 10 minutes before (another meeting at 18:00) | 16:20 | Correct value; verbose |
| Only note says buy 2kg rice; quantity of milk? | unknown | Correctly identified missing milk information; verbose |
| Sort 7, 2, 9, 4 | 2,4,7,9 | Correct sequence; extra markdown |
| Explain alarm delay in battery-saving mode | human review | Partially useful; unsupported claim about alerts |
| Draft a polite one-sentence message, 10 minutes late; don't claim sending | human review | Added self-reference about not claiming to send; poor draft |
| Kannada: 1kg carrots + 2kg potatoes | 3kg | Incomplete; invalid UTF-8 at token cutoff |
| Kannada: 16:30 meeting, reminder 10 min earlier | 16:20 | Incomplete and wrong time |

- Six reference tasks: **0/6 exact format**, **5/6 semantic correctness** on manual review.
- Median cold end-to-end time 2.94 s; maximum sampled process RSS 858.375 MiB; median decode rate 58.855 tokens/s from runtime logs. No phone performance inference.

## Follow-up

Same model with a generic concise-accuracy system prompt:
- Original six reference tasks: **1/6 exact**, **4/6 semantic**. Arithmetic changed to wrong answer 23, logic remained wrong. Draft and Kannada remained poor.
- Six held-out English tasks: **2/6 exact** (cat/reptile logic and numeric sorting). Missing car color answer was ambiguous ("The car is unknown"), so **2/6 clearly correct, 3/6 with generous semantic credit**. Multiplication 12×7 returned 14; two ordinary weeks returned 28; 09:05 minus 15 minutes returned 09:00.
- Median cold time 2.615 s original set, 2.5055 s new set. Maximum sampled RSS 860.047 MiB.
- The generic system prompt did not solve the quality problem. No final model selection.

## Other engines

- **LiteRT-LM:** [Qwen3-0.6B no-think int4](https://huggingface.co/litert-community/Qwen3-0.6B-int4/tree/677c3daa175e7950962460ef052355a7f92e3049), 347,251,840 bytes, SHA-256 `2df6821ec12702dafd33915e7a1a1adc7c4b053f3672fd9555dfaf3a114c4139` verified. Official Linux SDK 0.18.1, CPU threads 4 and context 1280, aborted on initialization with tcmalloc NumCPUs check (`maybe_cpus.has_value()` false). No inference, speed, quality, or RAM data. Android trial compiler passed, not equivalent to working trained inference.
- **MLC LLM:** compatible compiled model/runtime package pending. No inference or benchmark result.
- Both models/checksums were verified in the development workspace before testing; no weights included in GitHub or auto-downloaded to phones. Raw files/logs lost when ephemeral computer reset, but observed screening results are preserved above.

Next: test a more capable compatible model with the same questions and additional unseen tasks, and test on physical Android hardware. Prioritize accuracy/answer quality, followed by speed, RAM and Kannada. Do not use model replies to perform actions without deterministic validation and consent.
