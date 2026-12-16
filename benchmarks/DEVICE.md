# Time offline suggestions on Android

Run the [typed instrumentation test](../src/androidTestTyped/kotlin/dev/freedive/SuggestionTimingTest.kt) on a test phone or emulator with the [Android build prerequisites](../docs/ANDROID.md). It runs on the device without opening an activity, reading screen content or dispatching an action. Both request languages run regardless of the device locale.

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
- `exact` and `suggested` count correct destinations across all measured passes. For each language the current test requires five direct commands, 20 correct suggestions and no destination on the 40 refusals per pass. A guide or Stop can be a valid response with no destination. These phrases have been used to improve the rules, so treat them as regression checks.
- `pss_kb` samples [process memory](https://developer.android.com/reference/android/os/Debug.MemoryInfo#getTotalPss()) before and after the workload, including test overhead. These snapshots cannot establish peak memory. `thermal` reports Android's [thermal status](https://developer.android.com/reference/android/os/PowerManager#getCurrentThermalStatus()) on API 29+ when available.

## Compare revisions

Build and install both APKs from each revision with the same test and fixture. Alternate run order on one device, keep charging and thermal conditions comparable, and record the commit, hardware, API level and number of independent runs. Keep emulator, physical phone and [host JVM](README.md) figures separate. Check coverage before comparing latency. Share aggregate timings only.

The timer covers parsing and, on a miss, the offline fallback. Validation runs after timing. The debug build, Android runtime compilation and other work on the device can affect results. Measure rendering and confirmation separately with [InteractionTimingTest](../src/androidTest/kotlin/dev/freedive/InteractionTimingTest.kt).

## v0.2.0 offline command timing

These are emulator measurements. The Google APIs Android 15 (API 35) arm64 emulator had two virtual CPUs, 3,047,312 KiB reported memory and airplane mode on. The shared host was an Apple M5 Mac with 16 GB RAM. We installed the paired Typed debug APKs with `adb install -r -d`, alternating order across 30 pairs for each comparison. Every timing test used the same [driver](../src/androidTestTyped/kotlin/dev/freedive/SuggestionTimingTest.kt) and the same 130 regression rows. The accessibility service and model servers were off.

### Why we changed language loading

The first integration build ([6f2eebb](https://github.com/LarryWg/freedive/commit/6f2eebbb45372078191fac41178f2baadaf105ca)) cut warm median English and Chinese request times from 40.90 to 32.92 µs and from 47.06 to 37.04 µs versus [232440b](https://github.com/LarryWg/freedive/commit/232440b1860c15e2ecaeee49fdcb122929828ab4). But the median first request moved from 84.04 to 92.15 ms. At that point a miss could construct every language's verb and destination combinations.

The [updated parser](https://github.com/LarryWg/freedive/commit/5f4bc69399f18bd610236abf67a8266dcf12c7b1) checks verb patterns first, then builds a destination lookup for matching languages. In a fresh comparison of 6f2eebb with [bcd21b8](https://github.com/LarryWg/freedive/commit/bcd21b8f11111c7d00b5f87730af24e128b0e503), the median first request fell from **95.25 to 24.34 ms**, faster in 28 of 30 pairs. Nearest-rank p95 fell from 291.72 to 149.19 ms. The first request was always `Take me to the camera`. The timer excludes app startup.

Warm English p50 went from 37.77 to 34.85 µs, lower in 17 pairs. Warm Chinese p50 went from 36.12 to 38.81 µs, lower in 15 pairs. Host load varied. The strongest evidence for this change is on the first request. We kept every outlier.

### Overall comparison against the starting branch

We ran another 30 pairs comparing 232440b directly with bcd21b8. The first row uses the median and nearest-rank p95 across fresh processes. Warm rows show medians of per-process percentiles.

| Request | Before p50 / p95 | After p50 / p95 | Pairs faster at p50 / p95 |
| --- | ---: | ---: | ---: |
| First English request | 87.23 / 291.38 ms | 29.57 / 79.23 ms | 26 / n.a. |
| Warm English | 40.98 / 202.65 µs | 31.60 / 136.40 µs | 23 / 21 |
| Warm Chinese | 49.21 / 239.65 µs | 40.12 / 203.36 µs | 24 / 20 |

Median process PSS after the loop was 183.44 MiB before and 132.39 MiB after. The result includes instrumentation and temporary allocations. Each comparison used 234,000 measured calls. Across all three comparisons, the 180 fresh processes returned the expected five direct matches, 20 suggestions and 40 refusals per language on every measured pass. We recomputed every warm percentile from all 702,000 measurements. Thermal status was zero at each sample.

The 130 examples influenced parser development. This establishes regression coverage under repeated load. Measure physical phone behavior separately before using these numbers for latency or capacity planning.

### Check after adding more languages and personal phrases

We repeated the same 30-pair test against [066fe9a](https://github.com/LarryWg/freedive/commit/066fe9a34b852adabe3c26882f63864bc53e51d6) after adding translated question forms, catalog search and personal phrases. The timer still measures just the built-in parser and its suggestions. It excludes UI work, reading saved preferences and server calls. Compare each pair within this run because other work on the host changed.

| Request | 232440b median / p95 | 066fe9a median / p95 | Pairs faster at median / p95 |
| --- | ---: | ---: | ---: |
| First English request | 49.74 / 78.24 ms | 17.98 / 68.98 ms | 28 / n.a. |
| Warm English | 33.44 / 97.29 µs | 29.19 / 103.31 µs | 24 / 15 |
| Warm Chinese | 37.65 / 102.42 µs | 28.21 / 84.19 µs | 28 / 22 |

The first-request median fell by 63.9%. Warm English and Chinese medians fell by 12.7% and 25.1%. English p95 rose by 6.2% and split the pairs evenly. Median PSS after the workload went from 208.84 to 137.19 MiB. Every process passed the same accuracy and refusal checks. Recomputing both warm percentiles from the 234,000 measurements matched the driver. Thermal status was zero at every sample.

## Reusing the parsed request on Android

We compared the same bilingual vocabulary [before](https://github.com/LarryWg/freedive/commit/3f70887a9001f7b903a8d6d45f1a0e9a3460e47b) and [after](https://github.com/LarryWg/freedive/commit/36b000006e951f21b87eb5bdc5d737ab281ba452) reusing the first parse on a miss. The Android 15 AOSP arm64 emulator ran in airplane mode with four cores and reported 2,531,992 KiB total memory. The host was a shared Apple M5 with 16 GB RAM and macOS 26.5.1.

| Operation | Before p50 / p95 | After p50 / p95 |
| --- | ---: | ---: |
| First English request in each process | 7.17 / 7.81 ms | 6.94 / 8.49 ms |
| Warm English | 22.00 / 28.56 µs | 15.40 / 20.63 µs |
| Warm Chinese | 17.88 / 23.04 µs | 11.00 / 14.54 µs |

The first row uses nearest ranks across 30 fresh instrumentation processes per build. Warm cells are medians of 30 per-run percentiles, each computed from 1,950 requests in one language. Warm p50 fell in all 30 pairs in each language. The first-request p95 increased by 0.68 ms. These measurements exclude starting the app, drawing frames and user interaction.

All 60 runs passed. We recomputed each warm percentile from 234,000 individual timings in total. Both builds returned 5 direct matches and 20 correct suggestions per language and refused all 40 negative cases per language on every measured pass. The [known examples](README.md#everyday-requests) informed development. Thermal status was 0 at every sample. Median process PSS after the loop was 208.50 MiB before and 134.38 MiB after. That includes instrumentation and temporary allocations.

To repeat, check out each linked commit and run the build at the top of this page. Install its app and test APK together for each trial. Run the timing command once per install, alternating which build goes first for 30 pairs. Each revision uses its own driver to follow its preview path. Both use the same fixture digest recorded below.

## Android lookup results

On a shared Apple M5 host with 16 GB RAM, the offline lookup reduced the median warm p50 from 87.17 to 39.98 µs for English and from 49.04 to 26.77 µs for Chinese. These are parser and fallback times in debug builds on a Google APIs API 35 arm64 emulator (`sdk_gphone64_arm64`, four cores, 4 GB RAM). They exclude Android startup, rendering and confirmation. A physical phone could behave differently.

| Workload | TF-IDF p50 / p95 | Lookup p50 / p95 | Pairs with lower lookup p50 / p95 |
| --- | ---: | ---: | ---: |
| Warm English | 87.17 / 341.48 µs | 39.98 / 180.15 µs | 30 / 22 |
| Warm Chinese | 49.04 / 235.08 µs | 26.77 / 141.50 µs | 27 / 18 |
| First English request | 48.62 / 129.56 ms | 11.35 / 102.67 ms | 29 first requests |

We alternated build order for 30 pairs of fresh instrumentation processes. Each warm cell reports the median of 30 per-run percentiles. The first-request row uses the 15th and 29th values among 30 samples per build. All 60 processes completed. We recomputed the warm percentiles from 234,000 individual timings, including all misses and refusals.

Both builds averaged 19/25 English and 21/25 Chinese destinations per pass in every run, including the five direct requests in each language. Neither chose a wrong destination or proposed one on any of the 80 refusals. The same frozen cases repeat, so the extra passes measure timing variability.

The emulator reported thermal status 0 before and after each run. Median process PSS went from 30.59 to 220.76 MiB for TF-IDF and from 30.54 to 183.90 MiB for the lookup. These snapshots include instrumentation. Host load varied and all outliers were retained. The highest English p95 was 6.39 ms for the lookup and 2.91 ms for TF-IDF. The lower median does not guarantee a faster individual request. No phone power or battery data was collected.

## Reproduce the original lookup comparison

Use the two sides of [the lookup change](https://github.com/LarryWg/freedive/pull/25) and the same timing test on each. Start at the repository root. Set `ANDROID_HOME` for the temporary builds and `ANDROID_SERIAL` for one disposable emulator. The app and test installs replace earlier debug versions on that device.

```sh
out=$(mktemp -d)
testfile=src/androidTestTyped/kotlin/dev/freedive/SuggestionTimingTest.kt
for rev in a6ae827be69771d4219507374601e1c0f38e7e74 ff85d841fc3b105488135c275a5cd070c1592523
do
  mkdir "$out/$rev"
  git archive "$rev" | tar -xf - -C "$out/$rev"
  git show "69e882d1d760c554509a9145a2be9280ce9f712f:$testfile" > "$out/$rev/$testfile"
  mkdir -p "$out/$rev/src/androidTestTyped/assets"
  cp "$out/$rev"/src/test/resources/suggestions-*.tsv "$out/$rev/src/androidTestTyped/assets/"
  ./gradlew -p "$out/$rev" assembleTypedDebug assembleTypedDebugAndroidTest
done
```

For each pair, run both builds, reversing their order on alternate rounds. Set `rev` to each hash in turn.

```sh
adb install -r "$out/$rev"/build/outputs/apk/typed/debug/*.apk
adb install -r "$out/$rev"/build/outputs/apk/androidTest/typed/debug/*.apk
adb shell am instrument -w -e class dev.freedive.SuggestionTimingTest \
  -e benchmark true -e raw true dev.freedive.test/androidx.test.runner.AndroidJUnitRunner
```

Both revisions reparse the original input in the fallback. The parser, held-out fixture and timing test had these SHA-256 digests.

```text
85cf3660b0b05278d3570e394cb612ba704be12ae3af60a3178e9c8fb154b4f0  Commands.kt
1089f8acc55b52b12ba64dad77bbab4c4260774af2e4775d140acb9bf55cfad0  suggestions-heldout.tsv
3b9c5598984f3887cbfa8fe34d509a3aed573bb6a3c5a2cc2670161af1ef7e35  SuggestionTimingTest.kt
```
