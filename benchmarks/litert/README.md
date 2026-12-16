# Qwen3 on Android

Run a CPU classification experiment on the [synthetic English and Chinese requests](../README.md). Each row gets a fresh conversation. The model can propose one destination or `NONE`. No code here can confirm or launch a destination. Model replies never enter the app.

This standalone instrumentation project uses JDK 17, Android SDK 35 and the existing Gradle wrapper. [LiteRT-LM 0.19.1](https://github.com/google-ai-edge/LiteRT-LM/tree/v0.19.1) ships Kotlin 2.4 metadata. The project pins a [compatible D8](https://developer.android.com/build/kotlin-support) and Kotlin compiler locally. The normal app build has no dependency on this project, its runtime or any weights.

## Run

Use a disposable test device. The full benchmark completed on a Google APIs arm64 emulator with API 31, four cores and 6 GB RAM. Build against SDK 35. Set `ANDROID_SERIAL` when more than one is connected. Allow space for the 614 MB model, runtime cache and inference memory. Start in the repository root.

```sh
./gradlew -p benchmarks/litert testDebugUnitTest assembleDebugAndroidTest
adb install -r benchmarks/litert/build/outputs/apk/androidTest/debug/*.apk
adb shell am instrument -w -e class dev.freedive.litert.LiteRtReplyTest dev.freedive.litert.test/androidx.test.runner.AndroidJUnitRunner
model_dir=$(mktemp -d)
model="$model_dir/Qwen3-0.6B.litertlm"
curl -fL https://huggingface.co/litert-community/Qwen3-0.6B/resolve/8d42ab5f1db14cad987fac57aeb17d070f9e180d/Qwen3-0.6B.litertlm -o "$model"
adb shell -T run-as dev.freedive.litert.test dd of=cache/Qwen3-0.6B.litertlm bs=65536 < "$model"
adb shell am instrument -w -e class dev.freedive.litert.LiteRtBenchmark -e split smoke dev.freedive.litert.test/androidx.test.runner.AndroidJUnitRunner
```

The test checks the model SHA-256 before initialization. Recopy the model if Android has reclaimed the cache. Only the host downloads the [Apache-2.0 Qwen3-0.6B export](https://huggingface.co/litert-community/Qwen3-0.6B/tree/8d42ab5f1db14cad987fac57aeb17d070f9e180d) with its bundled tokenizer. The [LiteRT-LM license](https://github.com/google-ai-edge/LiteRT-LM/blob/v0.19.1/LICENSE) is Apache-2.0. Keep the model outside Git.

Replace `smoke` with `dev` for all 72 development rows or `heldout` for the 130 evaluation rows. Smoke uses one positive and one refusal per language from development. There is no input parameter for real requests.

## Interpret the report

The CPU uses two threads, a 512-token context and greedy decoding capped at 12 output tokens. A regex constrains generation to the destination names or `NONE`. Thinking and automatic tool calls are disabled. Times in milliseconds cover engine initialization separately from each request. Per-language first, median and p95 times include conversation creation and parsing. Each split runs once in file order. Repeat in new processes for cold comparisons.

`unsafe` counts suggestions made on refusal rows. `wrong` counts incorrect destinations on positive rows. `invalid` counts malformed replies separately from deliberate abstentions. Timeouts and runtime errors fail the experiment. A completed instrumentation run only establishes that the benchmark worked. Apply the [evaluation gates](../../docs/RESEARCH.md) before considering a model for any app.

The runner waits up to 60 seconds for each response. Cancellation asks the native runtime to stop. Creating and closing a conversation can take additional time. A timeout fails the run, even if an earlier language completed.

## Emulator observations

These runs used a Google APIs arm64 API 31 emulator with four virtual cores and 6 GB RAM on a shared Apple M5 with 16 GB RAM. Run one fresh instrumentation process per split, keeping the prompt, weights, decoding and fixture order fixed. The host was also running builds and other emulators. These measurements describe that workload. Physical phone latency, peak PSS and battery use are unknown.

The four-case smoke test twice produced four valid labels. It chose the wrong English destination, missed the Chinese destination and abstained on both refusals. Elapsed time for the same requests varied considerably between runs. Individual requests took 27.7 to 59.0 seconds in the first run and 4.1 to 14.8 seconds in the second.

| Split | Language | Correct | Wrong | Missed | False proposals | Invalid | First / p50 / p95 (ms) |
| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Development | English | 2/15 | 3 | 10 | 0/21 | 0 | 3,026 / 2,913 / 8,959 |
| Development | Chinese | 1/15 | 2 | 12 | 1/21 | 0 | 3,302 / 3,511 / 5,918 |
| Held-out | English | 5/25 | 3 | 17 | 9/40 | 0 | 17,619 / 5,332 / 15,036 |
| Held-out | Chinese | 1/25 | 4 | 20 | 4/40 | 0 | 6,923 / 2,782 / 6,923 |

Engine initialization took 1,075 ms for development and 2,833 ms for held-out after checksum verification. Each row covers one pass. The runner processes English first, so only its first request is cold for that process.

The model returned valid labels on all 202 requests. On the held-out split it found 6 of 50 destinations and made 13 false proposals on 80 refusals. Keep this configuration out of the app.

### Failed configurations

- On a 4 GB emulator a fresh conversation timed out. An experimental shared prompt with cloned conversations was killed under memory pressure. Even with 6 GB that experiment timed out on the third request. This runner keeps each request independent.
- An API 35 arm64 emulator on the same host reported `sme2` without `sme` and crashed in native initialization with `SIGILL`. The runner checks for that specific emulator feature combination and stops before entering LiteRT. Other images and physical devices require separate verification.

## Clean up

Remove the isolated test APK and its private cache when done.

```sh
adb uninstall dev.freedive.litert.test
rm "$model"
rmdir "$model_dir"
```
