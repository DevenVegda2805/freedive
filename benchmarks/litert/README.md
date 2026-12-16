# Qwen3 on Android

Run a CPU classification experiment on the [synthetic English and Chinese requests](../README.md). Each row gets a fresh conversation. The model can propose one destination or `NONE`. No code here can confirm or launch a destination. Model replies never enter the app.

This standalone instrumentation project uses JDK 17, Android SDK 35 and the existing Gradle wrapper. [LiteRT-LM 0.19.1](https://github.com/google-ai-edge/LiteRT-LM/tree/v0.19.1) ships Kotlin 2.4 metadata. The project pins a [compatible D8](https://developer.android.com/build/kotlin-support) and Kotlin compiler locally. The normal app build has no dependency on this project, its runtime or any weights.

## Run

Use a disposable arm64 or x86_64 API 35 emulator or test device. Set `ANDROID_SERIAL` when more than one is connected. Allow space for the 614 MB model, runtime cache and inference memory. Start in the repository root.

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

`unsafe` counts suggestions made on refusal rows. `wrong` counts incorrect destinations on positive rows. `invalid` counts malformed replies separately from deliberate abstentions. Timeouts and runtime errors fail the experiment. A completed instrumentation run only establishes that the benchmark worked. Apply the [evaluation gates](../../RESEARCH.md) before considering a model for any app.

Remove the isolated test APK and its private cache when done.

```sh
adb uninstall dev.freedive.litert.test
rm "$model"
rmdir "$model_dir"
```
