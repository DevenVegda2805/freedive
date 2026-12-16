# Android capability comparison and evaluation

**Hypothesis.** For short commands on a changing screen, a local resolver plus a fresh target check can reduce wrong actions without making interaction feel slower. Local execution alone is already available elsewhere. We need comparable measurements before claiming an advantage.

## What to learn from existing projects

This comparison uses published upstream descriptions. We measured Freedive itself on Android emulators. No upstream agent code or model weights are included.

| Reference | Useful idea | Freedive experiment |
| --- | --- | --- |
| [Skydive](https://help.openai.com/en/articles/20001745-using-skydive-on-your-mac) | Ask by voice or text and switch from guidance to action | Ground a short follow-up in a single highlighted target. Test a spoken interruption during preview. |
| [Freefall for macOS](https://github.com/walidboulanouar/freefall) and its [benchmarks](https://github.com/walidboulanouar/freefall/blob/main/BENCHMARKS.md) | Immediate visual feedback and separate timing for observation, inference, dispatch and response | Show the target before acting. Measure feedback and verified completion independently. |
| [Freefall for Android and Linux](https://github.com/colonelpanic8/freefall) | Visible controls and target hints over a live session, with Android control via Shizuku or Portal | Try the interaction on synthetic screens without a helper, account or stream. |
| [TouchPilot](https://github.com/touchpilot/touchpilot) | Local command routing and risk-aware execution | Compare exact matching and learned ranking on the same ambiguous labels. |
| [PokeClaw](https://github.com/agents-io/PokeClaw) | Local inference and device-specific measurements | Include cold starts, memory and a mid-range device. |
| [Open-AutoGLM](https://github.com/zai-org/Open-AutoGLM) | Vision-driven control through a device bridge and human handoff | Use a bridge only in lab comparisons. Track what requires human intervention. |
| [ByteDance UI-TARS](https://github.com/bytedance/UI-TARS) | Separate grounding and mobile action tasks | Score pointing accuracy independently from permission to dispatch. |
| [Alibaba Mobile-Agent](https://github.com/X-PLUG/MobileAgent) | Separate planning and progress checks | Compare step-level verification to end-of-task evaluation before introducing multi-step plans. |
| [REA](https://github.com/morluto/rea) | CLI and MCP tooling for software inspection | Optional for investigating our own builds. Public source and platform documentation answer the current design questions. |

## What transfers from Freefall to Android

The [Freefall project linked above](https://github.com/walidboulanouar/freefall) targets macOS and describes Windows and Linux previews. Its [desktop commands](https://github.com/walidboulanouar/freefall#readme) rely on capabilities that differ from Android. Freedive has no measured head-to-head performance result.

| User goal | Freedive v0.2.0 | Limit |
| --- | --- | --- |
| Act on speech | On-device recognition, draft feedback and immediate execution for eligible final commands | Speech language and availability depend on Android. A partial transcript grants no authority. |
| Understand a screen | Inspect numbered Android labels, identify roles, read a visible row or point to a target | No continuous screenshots, OCR or general vision over canvases and video. |
| Click or type | Tap, long press, resolve coordinates to a control, [drag between compatible views](https://developer.android.com/reference/android/view/accessibility/AccessibilityNodeInfo.AccessibilityAction#ACTION_DRAG_START), scroll and fill an empty editor | No unrestricted coordinate injection, system permission changes or arbitrary desktop shortcuts. |
| Finish a task | Search the current app or execute up to six bounded steps and check a visible result | One foreground app and window. A switch ends the plan. Stop cannot undo a completed step. |
| Use another model | Send an explicit request to a compatible server with optional label sharing and per-step review | Server and model support vary. No automatic upload or continuous voice stream. |
| Use another language | Fixed destination, stop and [screen phrases](control-languages.md) across 32 languages, [custom phrases](languages.md#teach-a-phrase) and limited optional model input | English and Simplified Chinese interface. No promise of universal translation or voice coverage. |

See [screen commands](control-commands.md), [model costs](custom-models.md) and [Android planner results](../benchmarks/CONTROL.md).

## Android boundaries

Start with a native activity, app-owned views and [documented settings intents](https://developer.android.com/reference/android/provider/Settings#ACTION_WIFI_SETTINGS). Handle missing activities. Use [UI Automator](https://developer.android.com/training/testing/other-components/ui-automator) in instrumentation tests to check the resulting UI from outside the app.

Assist uses [VoiceInteractionSession](https://developer.android.com/reference/android/service/voice/VoiceInteractionSession) with one-shot assist data and DirectActions exposed by cooperating apps. Missing context stops screen-specific work. [MediaProjection](https://developer.android.com/media/grow/media-projection) adds capture consent and foreground-service requirements. It does not authorize input.

[Google Play policy](https://support.google.com/googleplay/android-developer/answer/10964491?hl=en) restricts autonomous planning and execution via AccessibilityService. A general assistant cannot assume the disability-tool exemption. Narrow human-defined scripts have different rules. Control identifies itself as a general assistant. This prerelease is distributed on GitHub. A Play release would need a separate policy review.

## Inference experiments, in order

1. **Baseline** - deterministic parsing and exact target matching. No inference process for a known command.
2. **Paraphrases** - evaluate [MiniLM](https://huggingface.co/sentence-transformers/all-MiniLM-L6-v2) with its [quantized ONNX exports](https://huggingface.co/sentence-transformers/all-MiniLM-L6-v2/tree/main/onnx) and [ONNX Runtime Mobile](https://onnxruntime.ai/docs/get-started/with-mobile.html). Rank fixed intent examples. Tune a minimum score and a margin over the runner-up on development data. Test negations separately.
3. **Richer language** - If the ranker misses useful requests, test [Qwen3 0.6B](https://huggingface.co/litert-community/Qwen3-0.6B) with [LiteRT-LM](https://developers.google.com/edge/litert-lm/android) in the [isolated Android benchmark](../benchmarks/litert/README.md). Disable automatic tool calls. Parse at most one schema-checked suggestion. Never let generated text invoke Android directly.
4. **Self-hosted comparison** - compare [SGLang](https://github.com/sgl-project/sglang) or [vLLM](https://github.com/vllm-project/vllm) on the same synthetic examples. Include transport and queue time. Evaluate frame selection and prefix caching only after profiling.

Before distributing anything, record the exact runtime and model revisions, artifact digest, tokenizer, licenses and required notices. MiniLM and the linked Qwen checkpoint list Apache-2.0. Verify each selected export separately. Freedive’s MIT license applies to our code.

## Evaluation protocol

- Freeze task IDs, input variants, expected outcome and seeds before evaluation. Hold out whole paraphrase families. Reset state between trials. Publish fixture, emulator and physical phone results separately.
- Record commit, device, Android version, power/thermal state, runtime/backend and model hash. Start with 30 trials per task and condition. Separate process-cold and warmed runs. Report raw counts with p50/p95. Treat small-sample tails as provisional.
- Use a monotonic clock. Measure submit → preview, confirm → dispatch and confirm → verified outcome. Report human wait separately. Keep timeout and failed counts visible. A handoff has no verified completion time.
- Report first-attempt verified successes / eligible tasks, false actions / refusal trials, stale dispatches / changed screens, abstentions, peak PSS, bytes sent and battery delta over a fixed repeated workload. Publish only aggregate timings and synthetic identifiers.
- Gate automatic planner selection on improved held-out coverage, zero unsafe actions in the refusal suite and no regression on exact commands. A finite suite cannot establish universal safety.
- Later select a named subset of [AndroidWorld](https://github.com/google-research/android_world). Publish exclusions and permissions. Compare identical tasks, devices and retry budgets. Separate first-try success from success on every repetition.
