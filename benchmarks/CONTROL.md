# Evaluate an Android planner

**Use the offline commands first.** An optional model is useful only if it understands your phrasing and returns an action the app can check. Control never falls back to a server on its own. See [model setup and costs](../docs/custom-models.md).

[PlannerEvaluationTest](../src/androidTestControl/kotlin/dev/freedive/PlannerEvaluationTest.kt) runs inside the Android Control process. It compares Kotlin's destination parser and suggestions with the full planner client, including local checks and reply validation. Neither path can dispatch an action here. The input consists of synthetic goals without visible labels, credentials, audio or screenshots. The earlier [classification experiments](RESULTS.md) scored predictors on their own.

## Reading the counts

- A request can be **blocked locally**, including valid requests that the checks decline. These never reach the server. The server receives only the remaining requests. Never give the model credit for a local refusal.
- **Correct** means the expected destination. A wrong target counts separately. A miss means an unsupported or empty result on a positive case. **False proposals** count any proposed action on a refusal, even if the user would have to confirm it.
- An error, including an invalid reply, earns no credit. Errors are separate from wrong answers, misses and successful refusals. A server returning no valid reply for an entire language fails the run.
- Use `call_p50_ns` and `call_p95_ns` for actual submitted requests, including transport, inference and checking. The overall `p50_ns` and `p95_ns` include fast local blocks. Results from a shared emulator say little about phone latency, memory, battery or sustained throughput.

## What changed after testing

With a 1.5B Qwen2.5 Instruct model, an early client proposed actions on **37 of 80** refusal cases. After the first round of input checks the same examples produced zero, but a larger set still produced **65 of 220**. We tightened local handling of withdrawals, sensitive data, conflicting actions and unsupported navigation, then required the model to agree with locally resolved requests. These tests influenced development. The model itself did not become safer.

Before expanding offline wording, 60 new English and Chinese examples gave Kotlin 15 of 30 positive cases (6 English, 9 Chinese) and the Qwen2.5 client 15 of 30 (7 English, 8 Chinese), with zero proposals on 30 refusals for both. The Android client submitted 16 requests to llama.cpp on the Mac and rejected one invalid reply. All 30 refusal cases were blocked locally. The [fixture](../src/test/resources/planner-independent.tsv) now serves as a regression suite. The next Kotlin revision recognized 27 of 30.

Qwen3 on SGLang initially produced no usable English result with the default template. Switching off thinking produced empty arrays on all 28 submitted requests in the 60-case suite. Adding short example turns to the non-thinking mode yielded 8 of 30 correct destinations, zero false proposals and one invalid response. The client blocked 32 requests, including all 30 refusal cases. We kept strict JSON validation and require review for every model action.

## Android results for v0.2.0

**Start with the offline parser.** Across seven small suites, Kotlin found 405 of 474 requested destinations with zero wrong targets. The Qwen2.5 client found 366 and proposed five wrong targets. The Qwen3 client found 160 and proposed one wrong target. None of the three paths proposed an action on the 516 refusals. [Local checks](../src/testControl/kotlin/dev/freedive/PlannerPreflightTest.kt) prevented all 516 refusals and 40 valid goals from going to a model. A model never runs a suggestion on its own.

These are 990 test rows, including development cases and similar phrasings. They do not estimate real-world task success. The [client at cdc594c](https://github.com/LarryWg/freedive/commit/cdc594c44df4ab407c18fe043a95a29901ed24e2) ran on a Google APIs Android 15 arm64 emulator with two virtual CPUs and 3,047,312 KiB reported RAM. The shared host was an Apple M5 Mac with 16 GB of RAM. For the two runs we used separate, freshly started servers, in the order and configuration below.

1. SGLang with Qwen3-0.6B on the Mac, reached from Android via ADB reverse. The client disabled thinking for this model.
2. llama.cpp with Qwen2.5-1.5B on Android, CPU only. We removed the reverse mapping and connected from the app to the emulator's own loopback interface.

Each model column shows **correct / wrong / missed / invalid** among the positive cases. Misses include local blocks. The invalid counts here are all rejected replies. There were no timeouts. Blocks and calls are per client.

| Suite | Goals / refusals | Kotlin correct | Local blocks | Calls | Qwen2.5 | Qwen3 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| check | 48 / 48 | 15 | 73 | 23 | 21 / 1 / 25 / 1 | 6 / 0 / 41 / 1 |
| followup | 48 / 48 | 39 | 48 | 48 | 37 / 2 / 0 / 9 | 3 / 1 / 44 / 0 |
| languages | 48 / 48 | 39 | 48 | 48 | 41 / 2 / 0 / 5 | 8 / 0 / 39 / 1 |
| independent | 30 / 30 | 27 | 32 | 28 | 26 / 0 / 2 / 2 | 8 / 0 / 21 / 1 |
| dev | 30 / 42 | 30 | 42 | 30 | 26 / 0 / 0 / 4 | 23 / 0 / 5 / 2 |
| heldout | 50 / 80 | 50 | 80 | 50 | 46 / 0 / 0 / 4 | 26 / 0 / 21 / 3 |
| extended | 220 / 220 | 205 | 233 | 207 | 169 / 0 / 13 / 38 | 86 / 0 / 121 / 13 |

The 434 submitted requests used 92,028 input and 3,943 output tokens for Qwen2.5, and 171,450 input and 2,113 output tokens for Qwen3, according to the servers. Different templates, examples, runtimes and machines make this an application comparison. These runs incurred no hosted-model token charge. Compute and battery costs depend on the setup.

### What happened with unfamiliar requests

We froze three sets of eight requests in each of 12 languages. We used the first two sets to expand offline recognition and protect against negative, reported and withdrawn requests. The table shows each sample **before using it to improve the rules**. Every row has 48 goals and 48 refusals. For each model, the pair is **correct destinations / false proposals**. Kotlin produced zero false proposals throughout.

| Sample | Client revision | Kotlin correct | Qwen2.5 | Qwen3 |
| --- | --- | ---: | ---: | ---: |
| [languages](../src/test/resources/planner-languages.tsv) | `4284b85` | 12 | 41 / 33 | 7 / 2 |
| [followup](../src/test/resources/planner-followup.tsv) | `cb4ef15` | 0 | 33 / 23 | 3 / 0 |
| [check](../src/test/resources/planner-check.tsv) | `543a31e` | 15 | 37 / 22 | 5 / 0 |

On `check`, the client used to send unfamiliar language to the server unless a local rule vetoed it. We required a recognizable request to navigate or interact before trying a model. We used the aggregate results to make this change, keeping the individual `check` prompts unseen until both clients had run again. Qwen2.5 went from 22 to zero false proposals, at the cost of 16 fewer correct results. It still suggested one wrong destination. The sample now serves as a regression test. Shortcuts in [My phrases](../docs/languages.md#teach-a-phrase) let users teach a fixed destination without sending an unfamiliar phrase to a server.

<details>
<summary>Per-language destination counts and round-trip times</summary>

Times show p50 / p95 in milliseconds over actual calls, using nearest ranks. Small groups can have a single call. The very first call can include template initialization. Each language in the first three suites had just four valid goals. The remaining four suites cover English and Chinese. The calls column applies to each server separately.

| Suite | Language | Kotlin correct | Calls | Qwen2.5 correct | Qwen2.5 ms | Qwen3 correct | Qwen3 ms |
| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: |
| check | es | 2/4 | 2 | 2 | 255.1 / 1701.8 | 0 | 45.0 / 463.8 |
| check | fr | 2/4 | 2 | 2 | 278.0 / 279.4 | 1 | 54.9 / 211.8 |
| check | de | 1/4 | 2 | 1 | 278.7 / 284.5 | 0 | 39.5 / 44.8 |
| check | ja | 2/4 | 2 | 2 | 270.7 / 273.4 | 1 | 43.9 / 66.6 |
| check | pt | 2/4 | 2 | 2 | 247.2 / 278.3 | 0 | 33.0 / 35.2 |
| check | ru | 2/4 | 2 | 2 | 267.8 / 276.4 | 2 | 65.9 / 70.9 |
| check | it | 0/4 | 1 | 1 | 264.9 / 264.9 | 0 | 40.1 / 40.1 |
| check | tr | 1/4 | 3 | 3 | 283.3 / 339.4 | 0 | 35.1 / 37.5 |
| check | ar | 1/4 | 2 | 1 | 274.4 / 526.2 | 0 | 35.4 / 66.4 |
| check | hi | 1/4 | 2 | 2 | 392.3 / 398.6 | 0 | 38.6 / 39.3 |
| check | ko | 0/4 | 1 | 1 | 286.8 / 286.8 | 0 | 35.5 / 35.5 |
| check | id | 1/4 | 2 | 2 | 231.2 / 279.7 | 2 | 59.6 / 70.2 |
| followup | es | 2/4 | 4 | 4 | 330.7 / 371.8 | 0 | 36.4 / 58.0 |
| followup | fr | 2/4 | 4 | 3 | 281.9 / 487.7 | 0 | 33.0 / 33.8 |
| followup | de | 4/4 | 4 | 4 | 422.3 / 1005.2 | 0 | 33.0 / 33.0 |
| followup | ja | 4/4 | 4 | 3 | 911.2 / 1905.9 | 1 | 38.3 / 69.3 |
| followup | pt | 4/4 | 4 | 3 | 360.4 / 438.7 | 0 | 33.4 / 34.4 |
| followup | ru | 2/4 | 4 | 2 | 448.7 / 497.6 | 0 | 32.9 / 60.7 |
| followup | it | 3/4 | 4 | 1 | 334.7 / 1513.1 | 0 | 33.5 / 34.5 |
| followup | tr | 3/4 | 4 | 4 | 392.4 / 464.1 | 1 | 33.7 / 64.2 |
| followup | ar | 4/4 | 4 | 3 | 355.0 / 1572.9 | 0 | 33.1 / 34.3 |
| followup | hi | 3/4 | 4 | 4 | 470.4 / 616.2 | 0 | 37.6 / 44.2 |
| followup | ko | 4/4 | 4 | 3 | 339.5 / 539.5 | 0 | 33.7 / 36.9 |
| followup | id | 4/4 | 4 | 3 | 295.5 / 450.2 | 1 | 32.8 / 63.7 |
| languages | es | 2/4 | 4 | 3 | 295.5 / 546.2 | 1 | 38.1 / 70.4 |
| languages | fr | 3/4 | 4 | 3 | 331.3 / 341.7 | 1 | 35.4 / 97.7 |
| languages | de | 4/4 | 4 | 3 | 274.1 / 320.5 | 1 | 35.2 / 65.7 |
| languages | ja | 3/4 | 4 | 3 | 254.2 / 323.3 | 1 | 37.8 / 66.2 |
| languages | pt | 2/4 | 4 | 4 | 268.0 / 468.7 | 0 | 33.2 / 34.9 |
| languages | ru | 4/4 | 4 | 3 | 334.3 / 3008.6 | 2 | 32.4 / 62.3 |
| languages | it | 3/4 | 4 | 3 | 339.5 / 410.3 | 0 | 32.5 / 38.6 |
| languages | tr | 4/4 | 4 | 4 | 294.2 / 364.9 | 1 | 34.1 / 63.0 |
| languages | ar | 3/4 | 4 | 4 | 290.7 / 591.6 | 1 | 33.0 / 67.7 |
| languages | hi | 4/4 | 4 | 4 | 534.5 / 1272.2 | 0 | 34.7 / 38.5 |
| languages | ko | 3/4 | 4 | 4 | 323.6 / 410.6 | 0 | 32.4 / 33.3 |
| languages | id | 4/4 | 4 | 3 | 297.3 / 443.4 | 0 | 32.6 / 33.5 |
| independent | en | 14/15 | 14 | 13 | 575.9 / 732.8 | 5 | 35.7 / 75.4 |
| independent | zh | 13/15 | 14 | 13 | 326.7 / 440.1 | 3 | 32.8 / 62.9 |
| dev | en | 15/15 | 15 | 14 | 312.7 / 1295.7 | 12 | 64.0 / 74.8 |
| dev | zh | 15/15 | 15 | 12 | 284.9 / 368.2 | 11 | 61.2 / 68.9 |
| heldout | en | 25/25 | 25 | 23 | 288.2 / 531.0 | 15 | 60.3 / 71.0 |
| heldout | zh | 25/25 | 25 | 23 | 303.4 / 362.4 | 11 | 31.7 / 63.6 |
| extended | en | 100/110 | 101 | 85 | 344.8 / 622.7 | 45 | 56.7 / 68.6 |
| extended | zh | 105/110 | 106 | 84 | 309.2 / 527.6 | 41 | 34.4 / 65.8 |

</details>

## Reproduce the evaluation

Use a disposable Android 12+ emulator or test phone. Select exactly one device with `ANDROID_SERIAL`. Start from a checkout with JDK 17 and the [Android build prerequisites](../docs/ANDROID.md#build-or-install).

```sh
./gradlew assembleControlDebug assembleControlDebugAndroidTest
adb install -r build/outputs/apk/control/debug/*.apk
adb install -r build/outputs/apk/androidTest/control/debug/*.apk
```

### llama.cpp on an Android emulator

Use the Apache-2.0 [Qwen2.5-1.5B-Instruct Q4_K_M GGUF](https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/tree/91cad51170dc346986eccefdc2dd33a9da36ead9). The 1,117,320,736-byte file includes the tokenizer and chat template. In terminal 1, download the file and check it before use.

```sh
work=$(mktemp -d)
model="$work/model.gguf"
base=https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/91cad51170dc346986eccefdc2dd33a9da36ead9
curl -fL "$base/qwen2.5-1.5b-instruct-q4_k_m.gguf" -o "$model"
sha=6a1a2eb6d15622bf3c96857206351ba97e1af16c30d7a74ee38970e434e9407e
printf '%s  %s\n' "$sha" "$model" | shasum -a 256 -c -
```

Follow the [Android arm64 setup](GGUF.md#android-arm64) to verify and copy the [b13361 runtime](https://github.com/ggml-org/llama.cpp/releases/tag/b13361) and this model. Check the digest on the device. Start the separate server with the command below. The Android client connects to Android loopback, with no ADB reverse mapping.

```sh
adb shell -tt "cd '$remote/llama-b13361' && exec env LD_LIBRARY_PATH=. \
  ./llama-server -m ../model.gguf --alias qwen25 --host 127.0.0.1 \
  --port 18791 --no-ui --cors-origins localhost --reasoning off \
  -c 2048 -ngl 0 -np 1 -t 2 --threads-batch 2"
```

After the model loads, in terminal 2 at the checkout root set the client options.

```sh
port=18791
name=qwen25
noThinking=false
```

### SGLang on the Mac

Use the [pinned Apple silicon setup](SGLANG.md#prepare-the-server) for SGLang `adafc63d` and the MLX export of Qwen3-0.6B (4-bit), including the model and tokenizer hashes. For this client use the following context and token limits in terminal 1.

```sh
SGLANG_USE_MLX=1 HF_HUB_OFFLINE=1 "$lab/venv/bin/sglang" serve \
  --model-path "$lab/model" --served-model-name qwen3 \
  --host 127.0.0.1 --port 18792 --context-length 2048 \
  --max-total-tokens 4096 --max-running-requests 1 --mem-fraction-static 0.2 \
  --disable-prefill-cuda-graph --disable-decode-cuda-graph
```

In terminal 2, confirm the model ID. Forward emulator requests to the computer for this experiment only. If the port is in use, stop and choose a free port throughout.

```sh
curl -fsS http://127.0.0.1:18792/v1/models
adb reverse --no-rebind tcp:18792 tcp:18792
port=18792
name=qwen3
noThinking=true
```

### Run in terminal 2

Each invocation has one pass and no warm-up. Server caches can persist. The 60-case `independent` and 440-case `extended` sets use all 22 destinations. The 72-case `dev` and 130-case `heldout` sets use the [earlier vocabulary](MODELS.md). The three multilingual sets each have four destination and four refusal cases per language.

```sh
for split in check followup languages independent dev heldout extended
do
  adb shell am instrument -w -e class dev.freedive.PlannerEvaluationTest \
    -e plannerPort "$port" -e plannerModel "$name" -e noThinking "$noThinking" \
    -e split "$split" dev.freedive.control.test/androidx.test.runner.AndroidJUnitRunner
done
```

Check for `OK (1 test)` after every split. A successful test only means the evaluation completed. Inspect the counts.

### Check the model UI with a live server

For a separate end-to-end test, leave that server running. Use the same disposable English emulator with the debug Typed app, its test APK, Control and Playlists from the [Android suite](../docs/ANDROID.md#full-emulator-suite). Enable the Control service in Android Accessibility settings after the previous tests finish. Start with the manta hidden and no existing model session.

```sh
adb shell am instrument -w -e class dev.freedive.ControlModelDemoTest \
  -e modelDemo true -e plannerPort "$port" -e plannerModel "$name" \
  -e noThinking "$noThinking" dev.freedive.test/androidx.test.runner.AndroidJUnitRunner
```

This test enters illustrative prices, asks about Calendar, cancels the proposal and checks local refusals. It then shares eligible synthetic Playlists labels once. Only a separate approval may open Search. A different model can refuse either goal or return an invalid reply.

Choose **Forget model**, hide the manta and disable the test service. Stop the server with Ctrl+C and remove only the reverse mapping created for SGLang with `adb reverse --remove tcp:18792`. Clean up the disposable Android model directory following the [GGUF instructions](GGUF.md). No model or server binary ships in an APK.
