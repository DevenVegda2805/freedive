# Time offline suggestions on Android

Run the [typed instrumentation test](../src/androidTestTyped/kotlin/dev/freedive/SuggestionTimingTest.kt) on a test phone or emulator with the [Android build prerequisites](../ANDROID.md). It runs on the device without opening an activity, reading screen content or dispatching an action. Both request languages run regardless of the device locale.

```sh
git rev-parse HEAD
./gradlew assembleTypedDebug assembleTypedDebugAndroidTest
adb install -r build/outputs/apk/typed/debug/*.apk
adb install -r build/outputs/apk/androidTest/typed/debug/*.apk
adb shell am instrument -w -e class dev.freedive.SuggestionTimingTest \
  -e benchmark true -e raw true dev.freedive.test/androidx.test.runner.AndroidJUnitRunner
```

Expect `OK (1 test)` plus a first request and two language summaries. Omitting `-e benchmark true` skips the experiment. Omit `-e raw true` to hide the individual times.

## Read a run

- `first_ns` measures the first call for “Take me to the camera” in this instrumentation process. Run this class alone in a fresh invocation for each sample. Android startup and test setup are outside the clock.
- Each language gets 30 warm-up passes and 30 measured passes through its 65 [held-out requests](../src/test/resources/suggestions-heldout.tsv) in file order. The raw lines list one pass each in nanoseconds. The nearest-rank `p50_ns` and `p95_ns` use all 1,950 measured requests per language, including refusals and misses.
- `exact` and `suggested` count correct destinations across all measured passes. The test requires all five direct commands per language to stay on the exact path, at least 19/25 English and 21/25 Chinese correct on average, and no wrong destinations or proposals on the 40 refusals per language. A guide or Stop can be a valid response with no destination.
- `pss_kb` samples [process memory](https://developer.android.com/reference/android/os/Debug.MemoryInfo#getTotalPss()) before and after the workload, including test overhead. These snapshots cannot establish peak memory. `thermal` reports Android's [thermal status](https://developer.android.com/reference/android/os/PowerManager#getCurrentThermalStatus()) on API 29+ when available.

## Compare revisions

Build and install both APKs from each revision with the same test and fixture. Alternate run order on one device, keep charging and thermal conditions comparable, and record the commit, hardware, API level and number of independent runs. Keep emulator, physical phone and [host JVM](README.md) figures separate. Check coverage before comparing latency. Share aggregate timings only.

The timer covers parsing and, on a miss, the offline fallback. Validation runs after timing. The debug build, Android runtime compilation and other work on the device can affect results. Measure rendering and confirmation separately with [InteractionTimingTest](../src/androidTest/kotlin/dev/freedive/InteractionTimingTest.kt).
