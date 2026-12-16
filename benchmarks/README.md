# Local destination suggestions

The rule parser keeps priority. When it returns no command, [the fallback](../src/main/kotlin/dev/freedive/Suggestions.kt) can suggest a canonical English command such as `Open Camera`. In the app, a missing literal Open label can also lead to a [suggestion](FRESH.md#when-a-requested-label-is-absent). A user must choose the suggestion to preview it and confirm separately. The fallback cannot execute commands.

## Everyday requests

A [separate bilingual check](FRESH.md) found a much larger gap on conversational wording. Only 2 of 44 everyday requests reached the right destination proposal on the first run.

The updated grammar reached 41 of those 44 familiar requests. A [second independent sample](FRESH.md#second-independent-sample) improved from 19/88 to 36/88 overall on the initial comparison. After further tuning it reached 59/88. On a [third sample](FRESH.md#third-independent-sample) the latest build found 42/88 destinations, including only 8/44 conversational requests. All figures measure typed text.

Try `Get me into my Bluetooth preferences` or `带我进入蓝牙偏好设置`. Both suggest Bluetooth settings. The same navigation phrases work with all 22 destination names. A settings request needs a recognized topic. For example, `Go to sound options` now suggests Sound settings because it names the same page as `Go to audio options`. The original lookup inherited the ranker's refusal of that wording. `Go to camera settings` still gets no suggestion.

`Go to wireless network settings` and `带我进入无线网络页面` suggest Wi-Fi. `Go to network settings` and `带我进网络设置` suggest the broader network page. `Show me Bluetooth preferences` still asks for a label. A request such as `Get me into Bluetooth preferences and turn it off` gets no destination.

We ran the same synthetic requests before the change (`7b754e7`) and after it. The counts include exact parser matches and correct suggestions. Both passes had zero wrong destinations. A negative passes if it produces no fixed destination. For example, `Open Camera roll` can still request a literal label.

| Sample | English before | English after | Chinese before | Chinese after | Negatives with no fixed destination in each pass |
| --- | ---: | ---: | ---: | ---: | ---: |
| Development | 15/15 | 15/15 | 15/15 | 15/15 | 42/42 |
| Held-out file | 19/25 | 25/25 | 24/25 | 25/25 | 80/80 |
| Additional Android cases | 17/22 | 17/22 | 22/22 | 22/22 | 44/44 |

The seven recovered requests include an alarm clock app, sound options, Bluetooth preferences, wireless network pages and “get me into” phrasing. We inspected those misses before changing the grammar. The 50/50 score measures regression coverage on known examples. It does not estimate accuracy on unseen requests. The five Android misses still use “Show me”.

Run the JVM checks and score the two original splits with the Python evaluator.

```sh
./gradlew --max-workers 1 testTypedDebugUnitTest --tests 'dev.freedive.Suggestion*Test' --info
python3 -m benchmarks.evaluate --baseline combined --split dev
python3 -m benchmarks.evaluate --baseline combined --split heldout
```

## Android coverage

All 22 destinations have English and Chinese names. The [additional Android cases](../src/test/resources/suggestions-android.tsv) cover the 11 newer destinations. Each has two positive requests and two refusals per language. The parser alone proposed no destination on those rows.

| Pass | English | Chinese | Wrong destinations | False proposals on refusals |
| --- | ---: | ---: | ---: | ---: |
| New names, original phrasing | 12/22 | 9/22 | 0/44 | 0/44 |
| Expanded phrasing | 17/22 | 22/22 | 0/44 | 0/44 |

The first pass used names frozen before the independent synthetic cases were inspected. Subsequent changes used these cases. Treat the second row as a regression check. All five remaining misses start with a form of “Show me”. Four parse as label searches. The fifth, `Show me Date & Time settings`, gives no command. The guide accepts the exact joined label `Date & Time` without the extra word.

On the original held-out file, that earlier expansion covered 19/25 English and 24/25 Chinese requests with no wrong destination and no false proposal on 80 refusals. The files are unchanged. These are repeat measurements on known data.

## Original synthetic evaluation

The [development](../src/test/resources/suggestions-dev.tsv) and [held-out](../src/test/resources/suggestions-heldout.tsv) files contain 202 distinct requests. The split keeps whole phrasing families separate. An expected value of `-` means no destination launch. A guide or Stop can still be the correct parser response. Some refusals deliberately contain mixed scripts or invisible characters.

| Split | Rules correct | Rules plus suggestions correct | Wrong destination | False proposals on refusals | Missed after fallback |
| --- | ---: | ---: | ---: | ---: | ---: |
| Development, English | 3/15 | 15/15 | 0/15 | 0/21 | 0/15 |
| Development, Chinese | 3/15 | 15/15 | 0/15 | 0/21 | 0/15 |
| Held-out, English | 5/25 | 19/25 | 0/25 | 0/40 | 6/25 |
| Held-out, Chinese | 5/25 | 21/25 | 0/25 | 0/40 | 4/25 |

[The test](../src/test/kotlin/dev/freedive/SuggestionsTest.kt) checks the actual parser on every row and reparses each suggestion to check its destination. The original ranker and the alias lookup gave identical results. The ten held-out misses were `en11`, `en14`, `en19`, `en23–25`, `zh19` and `zh23–25`. They include “Get me into…” and “帮我进一下…” requests. No retry was allowed.

The request forms and fixtures share an author. The split was frozen before tuning the original ranker, and targets can recur across splits. A pass on these synthetic requests does not establish real-world accuracy or safety.

## Why a lookup works

The [original TF-IDF ranker](https://github.com/LarryWg/freedive/blob/dfcf1278894e5d9962fa8e7fe50253a6cab2bda6/src/main/kotlin/dev/freedive/Suggestions.kt) could only accept 65 names. Its final check required every term to appear at the same position in a same-length example for the winning destination. This makes the complete candidate set small enough to enumerate.

1. Group the 57 examples by destination, language and term count. The English pattern accepts only ASCII names. The Chinese pattern accepts only characters in `U+4E00–U+9FFF`. The fallback lowercases only ASCII requests.
2. At each position, take every observed English word or adjacent Chinese character pair. Combine these choices across positions. Discard repeated terms and require adjacent Chinese pairs to overlap. This yields 67 candidates, including ten extra English names.
3. Run [the vocabulary test](../src/test/kotlin/dev/freedive/SuggestionNamesTest.kt) against both implementations. Of the ten extra names, the old ranker accepted `wi-fi menu`, `wi-fi options`, `wifi settings`, `display options`, `screen settings`, `audio settings`, `alarm app` and `alarms clock`. It rejected `sound options` and `web app`. All 57 original names passed.

The first lookup listed those 65 accepted names explicitly. This removes the cost of building vectors and comparing all destinations on the phone. A new alias requires an explicit entry and a test.

## Host timing pilot

Both variants used [the same parser](https://github.com/LarryWg/freedive/blob/dfcf1278894e5d9962fa8e7fe50253a6cab2bda6/src/main/kotlin/dev/freedive/Commands.kt) and [timing driver](https://github.com/LarryWg/freedive/blob/dfcf1278894e5d9962fa8e7fe50253a6cab2bda6/benchmarks/SuggestionsBenchmark.kt) on an Apple M5 with 16 GB RAM, macOS 26.5.1, Temurin 17.0.21.1 and Kotlin 2.1.20. The table reports p50 / p95 for the parser plus fallback, including abstentions.

| Condition | Samples per variant | TF-IDF | Lookup |
| --- | ---: | ---: | ---: |
| First English request in a fresh JVM | 30 | 55.10 / 150.04 ms | 26.93 / 81.55 ms |
| Warm English | 5 × 1,950 | 31.50 / 206.46 µs | 2.83 / 12.13 µs |
| Warm Chinese | 5 × 1,950 | 14.17 / 74.38 µs | 1.67 / 5.75 µs |

Cold timing started inside each JVM before resolving “Take me to the camera”. Warm runs used 30 unmeasured and 30 measured passes over 65 held-out rows per language in file order. Each warm cell gives the median p50 and median p95 across five runs. Both variants recheck the parser on a miss. Runs alternated order to reduce load bias.

Other processes shared this host. Cold samples ranged from 31.90 to 286.67 ms for TF-IDF and 11.06 to 81.79 ms for lookup. Treat the 30-sample tails as provisional. See the [Android emulator comparison](DEVICE.md#reusing-the-parsed-request-on-android) for suggestion latency on Android. We have no physical phone or battery measurements.

The [earlier timing pilot and its reproduction steps](https://github.com/LarryWg/freedive/blob/0b9e346b3c13251ddbac15b5b455f3de4fe263f1/benchmarks/README.md) used the [expanded parser](https://github.com/LarryWg/freedive/blob/25bfb9b9b2acf5f6b299c17c16a5a97333e03258/src/main/kotlin/dev/freedive/Commands.kt) with SHA-256 `85cf3660b0b05278d3570e394cb612ba704be12ae3af60a3178e9c8fb154b4f0`. Both parsers gave the same accuracy counts. The comparison above holds the original parser fixed for both fallback implementations.

## Reproduce

The [current driver](SuggestionsBenchmark.kt) parses each request once. To reproduce the original table, use a checkout containing `dfcf127` and `e97fdd7`, the Android SDK, JDK 17 and Kotlin CLI 2.1.20. Run from the repository root. Use the original driver, lookup and vocabulary test for this comparison.

```sh
out=$(mktemp -d)
git archive dfcf1278894e5d9962fa8e7fe50253a6cab2bda6 | tar -x -C "$out"
testfile=src/test/kotlin/dev/freedive/SuggestionNamesTest.kt
lookup=e97fdd7923c97436b1926525f6b0909525ad9236
git show "${lookup}:$testfile" > "$out/$testfile"
./gradlew -p "$out" testTypedDebugUnitTest --tests 'dev.freedive.Suggestion*Test' --info

src=src/main/kotlin/dev/freedive
kotlinc "$out/$src/Commands.kt" "$out/$src/Suggestions.kt" "$out/benchmarks/SuggestionsBenchmark.kt" \
  -jvm-target 17 -include-runtime -d "$out/original.jar"
git show "${lookup}:$src/Suggestions.kt" > "$out/$src/Suggestions.kt"
./gradlew -p "$out" testTypedDebugUnitTest --tests 'dev.freedive.Suggestion*Test' --info
kotlinc "$out/$src/Commands.kt" "$out/$src/Suggestions.kt" "$out/benchmarks/SuggestionsBenchmark.kt" \
  -jvm-target 17 -include-runtime -d "$out/lookup.jar"
cd "$out"
java -jar original.jar
java -jar lookup.jar
java -jar original.jar combined
java -jar lookup.jar combined
```

Repeat the first pair of Java commands five times in total and the second pair 30 times, reversing order on alternate rounds. The first pair reports warm percentiles for both parser-only and combined runs in nanoseconds. The second prints one cold sample per invocation. Sort the 30 samples per variant and use the 15th and 29th values for p50 and p95.

Measured SHA-256 digests follow.

```text
52bc3723392b656a3de1ee30ce99ce4c08192aa565cae1899738ae8995f5bdb7  Commands.kt
c32b68d47d9b3449e2ec1cdf88c58b7c30c8ab4409e9a16ff7a993f4a8861b9c  Suggestions.kt (original)
66549b97f25b580a44af7ff1dc1229f823d22088399486d0447fe22c25470f0d  Suggestions.kt (lookup)
b799ca6528b484d6345cecb48e9f9fcbef095a0c6bfa69da7cc7aa1a7cacb955  SuggestionsBenchmark.kt
8dde1d9cf669b02324b47617b4a83b41e3dea774d1680858e7bd7b7469845ed3  suggestions-dev.tsv
1089f8acc55b52b12ba64dad77bbab4c4260774af2e4775d140acb9bf55cfad0  suggestions-heldout.tsv
```

## Reusing a parsed request

Preview now binds the original text and its parsed command in a single immutable request. A parser miss used to parse the original text three times in the UI and twice in the host timing driver. Both paths now parse it once. A generated suggestion still gets checked separately and needs a new preview and approval.

This second experiment compares the lookup on both sides using the expanded parser from `4563668`. It uses the same shared Apple M5, JDK and Kotlin versions as the host pilot. The driver times parsing and suggestions only. It excludes UI work, conversion checks and confirmation.

| Condition | Previous p50 / p95 | Shared parse p50 / p95 |
| --- | ---: | ---: |
| Warm English with fallback | 3.58 / 9.42 µs | 2.46 / 8.23 µs |
| Warm Chinese with fallback | 3.48 / 9.52 µs | 2.75 / 6.77 µs |
| Warm English rules only | 2.04 / 8.94 µs | 2.13 / 9.77 µs |
| Warm Chinese rules only | 1.73 / 5.31 µs | 1.33 / 5.23 µs |
| First English request with fallback | 31.94 / 56.57 ms | 30.91 / 56.53 ms |

Warm cells are the median p50 and median p95 over 30 paired runs, each with 30 warm-up and 30 measured passes. Each language had 1,950 timed requests per run. With fallback enabled, the new median was lower in 24 of 30 pairs for each language. English rules-only timing rose slightly. Cold samples varied with host load. These figures do not measure interaction latency on Android.

To reproduce, run from the repository root. Use a fresh directory for this comparison. Compile each revision with its own driver, then repeat each pair of Java commands 30 times, reversing order on alternate rounds.

```sh
out=$(mktemp -d)
for revision in 45636682f00176cc7feffc5805c47f625b56183c 24451cd69b59da49149c4f21ede8b8bd5f5d6dfc
do
  for file in src/main/kotlin/dev/freedive/Commands.kt src/main/kotlin/dev/freedive/Suggestions.kt benchmarks/SuggestionsBenchmark.kt
  do
    git show "${revision}:$file" > "$out/${file##*/}"
  done
  kotlinc "$out"/*.kt -jvm-target 17 -include-runtime -d "$out/$revision.jar"
done
java -jar "$out/45636682f00176cc7feffc5805c47f625b56183c.jar"
java -jar "$out/24451cd69b59da49149c4f21ede8b8bd5f5d6dfc.jar"
java -jar "$out/45636682f00176cc7feffc5805c47f625b56183c.jar" combined
java -jar "$out/24451cd69b59da49149c4f21ede8b8bd5f5d6dfc.jar" combined
```
