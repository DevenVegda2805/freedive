# How fast does Pip finish?

**On one Android 15 emulator, the median time to open Clock and show the requested tab fell from 5.47 to 3.24 seconds.** That’s 41% less time on this task. The first action preview took about the same time in both versions. This narrow task does not predict cloud latency, drawing speed or performance relative to Skydive.

| Control build | Correct tab | Median first action preview | Median finish | 95th percentile finish | Model requests |
| --- | ---: | ---: | ---: | ---: | ---: |
| [0.3.0](https://github.com/LarryWg/freedive/tree/9a0a4e9494e56df945c032dba65fb5c13466ef14) | 22/24 | 644 ms | 5.47 s | 6.74 s | 65 |
| [0.4.0](https://github.com/LarryWg/freedive/tree/90035df72cffede2deaf161580694f115915f90d) | 24/24 | 665 ms | 3.24 s | 4.07 s | 48 |

Timings cover successful trials, including the first of each batch. The 95th percentile uses the nearest rank. Request counts include every attempt. Two 0.3.0 trials ended before the first action preview, shown as zero in the CSV. Neither reached the requested tab according to the test.

[Every trial in milliseconds](navigation-times.csv) · [Physical device results](device-testing.md) · [Test code](../src/androidTestControl/kotlin/dev/freedive/AgentDeviceTest.kt)

## What changed

Pip reuses a model connection. Android looks up installed apps as the keyboard closes and listens for the next screen while the model works. An explicit launch can omit the previous app’s labels and screenshot. When the model selects the last tab the user requested, Android can confirm the selection locally. A tab alone cannot prove that an activity started.

## What we measured

Each of the four batches had 12 requests starting at Home. Within each batch the driver alternated *“Open Clock then show me the stopwatch”* and *“Open Clock then show me the timer”* six times. The app chose each action with a live model. It did not receive the expected answer or the package name used by the test.

The timer started at Submit. First preview means the first status describing an action, excluding waiting messages. Finish means the first terminal state. Both were sampled about every 16 ms. After stopping the timer, the test checked that Pip reported the expected result and independently checked Google Clock's foreground package and selected tab using UI Automator. Server logs supplied the request counts.

- Google APIs emulator, Android 15, ARM64, US English, default font scale, gesture navigation. Google Clock 7.5 (563137996). Screen text enabled, screenshots off, Quick navigation on.
- Debug APKs with the same timing driver. The 0.3.0 test APK omits the two references to the newer answer card. The app code for each build is unchanged. Batches A and D ran 0.3.0. B and C ran 0.4.0. They ran in alphabetical order.
- [Qwen3.5-4B Q4_K_M](https://huggingface.co/unsloth/Qwen3.5-4B-GGUF/tree/e87f176479d0855a907a41277aca2f8ee7a09523) served on an Apple M5 with 16 GB of memory through USB debugging port forwarding. Model SHA-256 `00fe7986ff5f6b463e62455821146049db6f9313603938a70800d1fb69ef11a4`. No model is bundled.
- llama.cpp b13361, Metal, four CPU threads, one server slot, 8,192-token context, 160 MiB cache, reasoning off. The model stayed loaded between requests. Operating system and model caches can affect the results.

During the first attempt at batch C, UI Automator lost its reference to a view after the timer stopped. The driver now queries the selected tab in one operation instead of holding a reference to the view. We discarded the interrupted batch (three confirmed tasks and one without a result) and repeated all 12 requests. Batches C and D both use the updated check.

## Repeat the run

Start the server with the model file on the host. Follow [device setup](device-testing.md#test-with-your-own-model) for the test APKs and port 8080. Select a disposable device with `ANDROID_SERIAL` if more than one is connected.

```sh
llama-server --model Qwen3.5-4B-Q4_K_M.gguf --alias Qwen3.5-4B \
  --host 127.0.0.1 --port 8080 --reasoning off --parallel 1 \
  -c 8192 -ngl 99 --threads 4 --cache-ram 160
```

In another terminal, with Google Clock installed, run the following.

```sh
pair=Open_Clock_then_show_me_the_stopwatch=Stopwatch,Open_Clock_then_show_me_the_timer=Timer
adb shell am instrument -w \
  -e class dev.freedive.AgentDeviceTest \
  -e agentModel Qwen3.5-4B -e agentPort 8080 \
  -e agentTabPackage com.google.android.deskclock \
  -e agentTrials "$pair,$pair,$pair,$pair,$pair,$pair" \
  dev.freedive.control.test/androidx.test.runner.AndroidJUnitRunner
adb logcat -d -s PipTiming:I | tail -12
```

The test driver accepts other goals as `words_with_underscores=expected_visible_text`. Omit `agentTabPackage` for tasks that do not end on a selected tab. Remove the port mapping after the run.
