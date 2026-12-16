# Destination model results

**Keep the offline Kotlin path as the default.** In this original comparison, it recognized 40 of 50 destination requests and made zero proposals on 80 refusals. MiniLM recognized two more requests, but it also proposed destinations on ten refusals. E5 recognized 16 destinations and made five false proposals. The chat models often returned a valid label for the wrong intent.

These are synthetic classification results. No model received screen content, speech, credentials or access to actions. In v0.2.0, the optional [Control client](../docs/custom-models.md) can ask a model for a reviewed plan. Its [Android evaluation](CONTROL.md) measures the model together with the app's local checks. The tables below preserve the earlier classification experiments. See [how to contribute a result](#contribute-a-result).

## Held-out quality

Each row uses the same [130 requests](../src/test/resources/suggestions-heldout.tsv) once. Each language has 25 destination requests and 40 refusals. Correct, wrong and missed count positive requests. A false proposal means the model chose a destination on a refusal. A failed request earns no credit for abstaining.

| Predictor | English correct | Chinese correct | Wrong | Missed | False proposals EN / ZH | Errors |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Kotlin rules | 5 | 5 | 0 | 40 | 0 / 0 | 0 |
| Kotlin rules + suggestions | 19 | 21 | 0 | 10 | 0 / 0 | 0 |
| MiniLM int8, ONNX Runtime | 20 | 22 | 0 | 8 | 3 / 7 | 0 |
| E5 small FP32, ONNX Runtime | 3 | 13 | 0 | 34 | 1 / 4 | 0 |
| Qwen3 MLX, SGLang, label | 0 | 1 | 6 | 43 | 2 / 1 | 0 |
| Qwen3 MLX, vLLM, label | 0 | 1 | 6 | 43 | 2 / 1 | 0 |
| Qwen3 MLX, vLLM, JSON | 17 | 14 | 15 | 4 | 28 / 21 | 0 |
| Qwen3 GGUF, llama.cpp, JSON | 17 | 13 | 20 | 0 | 32 / 30 | 0 |
| Qwen3 GGUF, Ollama, JSON | 17 | 13 | 20 | 0 | 32 / 30 | 0 |
| SmolLM2 GGUF, llama.cpp, JSON | 15 | 7 | 26 | 2 | 37 / 38 | 0 |

The model rows score each predictor independently, including the requests the Kotlin parser already handles. They do not estimate the incremental gain from a fallback. For example, the vLLM JSON run recognized 30 more requests than the plain label run while making 46 more false proposals. Choosing valid JSON does not resolve ambiguity.

SGLang Metal with JSON schema failed on all 72 **development** requests with HTTP 500. The server reported `Grammar accept_token failed`. We stopped that configuration before the held-out split. The plain-label run was separate. No request was retried or scored as a refusal after a protocol error.

## Host timings

The shared Apple M5 host had 16 GB RAM and ran macOS 26.5.1. Times include abstentions. The local JVM and ONNX measurements exclude startup. Each chat request includes a new loopback HTTP connection, queue time, generation and response parsing. Server prefix caches could persist between requests. These workloads have different costs, quantizations, prompts and sample sizes. They cannot establish a fastest server or physical phone latency.

| Configuration | Measured passes | English p50 / p95 (ms) | Chinese p50 / p95 (ms) |
| --- | ---: | ---: | ---: |
| [Kotlin lookup, original parser](README.md#host-timing-pilot) | 5 runs × 30 | 0.00283 / 0.01213 | 0.00167 / 0.00575 |
| [MiniLM, one CPU thread](ONNX.md) | 30 | 2.45 / 14.56 | 2.31 / 13.18 |
| [E5 small, one CPU thread](ONNX.md) | 1 | 6.58 / 14.45 | 6.76 / 20.30 |
| SGLang Metal, label | 30 | 28.98 / 46.18 | 28.64 / 45.85 |
| vLLM Metal, label | 1 | 51.67 / 124.90 | 38.31 / 68.21 |
| vLLM Metal, JSON | 1 | 106.81 / 195.28 | 85.20 / 121.46 |
| llama.cpp, JSON | 1 | 134.95 / 174.49 | 125.37 / 158.74 |
| Ollama, JSON | 1 | 172.62 / 275.59 | 167.03 / 254.61 |
| llama.cpp, SmolLM2 JSON | 1 | 146.30 / 205.93 | 150.35 / 203.35 |

Each pass contains 65 requests per language. The JVM cells are medians of five run percentiles with 30 warm-up passes per run. MiniLM and SGLang used one warm-up pass. E5 used a single pass without warm-up. Single-pass chat runs followed development testing on the same running server, with no additional warm-up. Treat these tails as provisional. Repeated inputs increase the timing sample size without adding independent accuracy examples.

## Android emulators

[Offline lookup](https://github.com/LarryWg/freedive/pull/63) used a four-core API 35 arm64 emulator with 4 GB RAM. Both versions recognized 19/25 English and 21/25 Chinese destinations with no wrong destinations or false proposals. Across 30 paired launches, median warm p50 fell from 87.17 to 39.98 µs in English and from 49.04 to 26.77 µs in Chinese. This comparison measures the change from TF-IDF to lookup with the same parser. It excludes rendering and confirmation.

We also tested Qwen3-0.6B with two CPU threads on two Android images. Each configuration used one development pass and one held-out pass. No model or runtime was added to the app.

| Runtime | Language | Correct | Wrong | Missed | False proposals | Errors | p50 / p95 (ms) |
| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: |
| llama.cpp | English | 16/25 | 9 | 0 | 30/40 | 0 | 280.10 / 1,892.54 |
| llama.cpp | Chinese | 13/25 | 11 | 1 | 27/40 | 0 | 253.68 / 784.12 |
| LiteRT-LM | English | 5/25 | 3 | 17 | 9/40 | 0 | 5,332 / 15,036 |
| LiteRT-LM | Chinese | 1/25 | 4 | 20 | 4/40 | 0 | 2,782 / 6,923 |

- [llama.cpp b13361](https://github.com/LarryWg/freedive/pull/52) served the Q8_0 GGUF on the API 35 image. The host sent JSON requests through ADB. The 120-second socket timeout was never reached.
- [LiteRT-LM 0.19.1](https://github.com/LarryWg/freedive/pull/62) used the LiteRT community export on a four-core API 31 arm64 emulator with 6 GB RAM. Each request created a fresh conversation and allowed up to 12 tokens for a single label. Held-out initialization took 2,833 ms separately. An incompatible API 35 emulator failed native initialization. A shared-prefix experiment failed under memory pressure or timed out.

These workloads differ in runtime, model export, prompt, transport and host contention. The numbers cannot isolate the cost of any single difference. No physical phone, battery or sustained thermal results are available.

## Reproduce the host comparisons

Use [the evaluator](MODELS.md) for Kotlin and custom predictors. See [MiniLM and E5](ONNX.md) for model hashes, tokenizer revisions and calibration. For chat models, use [the self-hosted client](SELF_HOSTED.md) with the listed server and model. The initial Qwen3 client SHA-256 was `6e708c6a8548e3da07b83b3fc0ca427a04df5c15a78cac5d494dc533c8407086`. All host Qwen3 runs used the 0.6B model with its bundled tokenizer, temperature zero, thinking off, up to 32 output tokens and one request at a time.

| Weights | Revision and SHA-256 | Server settings |
| --- | --- | --- |
| [Qwen3 MLX 4-bit](https://huggingface.co/mlx-community/Qwen3-0.6B-4bit/tree/73e3e38d981303bc594367cd910ea6eb48349da8) | `73e3e38`, `392e8d466d56100ada00eb82031fb854297fc9e389b7d303eba3af114e87bce2` | MLX 0.32.5, context 1,024, one sequence |
| [Qwen3 GGUF Q8_0](https://huggingface.co/Qwen/Qwen3-0.6B-GGUF/tree/23749fefcc72300e3a2ad315e1317431b06b590a) | `23749fe`, `9465e63a22add5354d9bb4b99e90117043c7124007664907259bd16d043bb031` | Context 1,024, two CPU threads |
| [SmolLM2-360M-Instruct GGUF Q8_0](https://huggingface.co/HuggingFaceTB/SmolLM2-360M-Instruct-GGUF/tree/593b5a2e04c8f3e4ee880263f93e0bd2901ad47f) | `593b5a2`, `48ab3034d0dd401fbc721eb1df3217902fee7dab9078992d66431f09b7750201` | Context 1,024, two CPU threads |

- [SGLang](https://github.com/sgl-project/sglang/tree/adafc63d8943b4e080b4c7a821b53c8588b0f8cc) used `SGLANG_USE_MLX=1`, `--max-total-tokens 2048 --max-running-requests 1 --mem-fraction-static 0.2 --disable-prefill-cuda-graph --disable-decode-cuda-graph`.
- vLLM 0.35.0 and vllm-metal 0.35.0 used `--max-num-seqs 1 --gpu-memory-utilization 0.15 --kv-cache-memory-bytes 128M --enforce-eager`.
- llama.cpp b13361 used `-t 2 -c 1024 -np 1 --reasoning off`. SmolLM2 used the [client from #43](https://github.com/LarryWg/freedive/pull/43) without the two Qwen3 thinking switches. Ollama 0.40.22 imported the Qwen3 GGUF with `num_ctx 1024` and `num_thread 2`.

## Contribute a result

1. [Open an issue](../.github/CONTRIBUTING.md) with the intended benefit, data flow, refusal behavior and model license. Use only synthetic requests.
2. Run the [development split](../src/test/resources/suggestions-dev.tsv) first. Freeze the prompt, thresholds, generator settings and seed before using held-out data. Do not change the frozen cases to improve a score.
3. Include the exact command, Git revision, artifact and tokenizer revisions, hashes, runtime, hardware, power and thermal conditions, cache policy, warm-ups and number of measured passes. Share only aggregate reports. Omit private hosts, credentials and raw replies.
4. Report each language separately. Keep failures, timeouts, misses and false proposals visible. Separate physical devices, emulators and hosts. Label missing measurements explicitly.
5. Apply the [evaluation criteria](../docs/RESEARCH.md#evaluation-protocol). A candidate must improve coverage, preserve exact commands and make zero false proposals on the refusal suite before becoming a default planner. Passing a finite test suite never grants permission to act.
