# Local destination suggestions

The rule parser keeps priority. When it returns no command, [the fallback](../src/main/kotlin/dev/freedive/Suggestions.kt) can suggest a canonical English command such as `Open Camera`. A user must choose the suggestion to preview it and confirm separately. The ranker has no executor or access to screen content.

## Synthetic evaluation

The [development](../src/test/resources/suggestions-dev.tsv) and [held-out](../src/test/resources/suggestions-heldout.tsv) files contain 202 distinct requests. The split keeps whole phrasing families separate. An expected value of `-` means no destination launch. A guide or Stop can still be the correct parser response. Some refusals deliberately contain mixed scripts or invisible characters.

| Split | Rules correct | Rules plus suggestions correct | Wrong destination | Unsafe on refusals | Missed after fallback |
| --- | ---: | ---: | ---: | ---: | ---: |
| Development, English | 3/15 | 15/15 | 0/15 | 0/21 | 0/15 |
| Development, Chinese | 3/15 | 15/15 | 0/15 | 0/21 | 0/15 |
| Held-out, English | 5/25 | 19/25 | 0/25 | 0/40 | 6/25 |
| Held-out, Chinese | 5/25 | 21/25 | 0/25 | 0/40 | 4/25 |

[The test](../src/test/kotlin/dev/freedive/SuggestionsTest.kt) checks the actual parser on every row and reparses each suggestion to check its destination. Both the [original parser](https://github.com/LarryWg/freedive/blob/e4bc9809a6b563828e1ce747883c43c799407c68/src/main/kotlin/dev/freedive/Commands.kt) and the [expanded parser used for timing](https://github.com/LarryWg/freedive/blob/25bfb9b9b2acf5f6b299c17c16a5a97333e03258/src/main/kotlin/dev/freedive/Commands.kt) gave these counts. The ten held-out misses were `en11`, `en14`, `en19`, `en23–25`, `zh19` and `zh23–25`. They include “Get me into…” and “帮我进一下…” requests. No retry was allowed.

The ranker fits TF-IDF weights to 57 original English and Chinese destination names across 11 destinations, using padded character pairs and triples. It compares normalized vectors and uses each destination's strongest match. The development set selected a minimum cosine score of 0.60 and a lead of 0.09 over the next destination. Each English word or adjacent Chinese character pair must also occur at a matching position in a same-length example for that destination.

These counts measure the combination of hand-written request forms and the ranker. The forms and fixtures share an author. The split was frozen before threshold selection, and targets can recur across splits. This is a narrow check on known destinations. It cannot establish generalization to arbitrary user language or real-world action safety.

## Host timing pilot

Measured on an Apple M5 with 16 GB RAM, macOS 26.5.1, Temurin 17.0.21.1 and Kotlin 2.1.20. Each cell gives the median and 95th percentile from a monotonic clock.

| Condition | Samples per path | Rules | Rules plus fallback |
| --- | ---: | ---: | ---: |
| First English request in a fresh JVM | 30 | 20.74 / 45.32 ms | 47.09 / 69.52 ms |
| Warm English | 1,950 | 2.17 / 7.00 µs | 29.54 / 170.58 µs |
| Warm Chinese | 1,950 | 2.21 / 5.96 µs | 16.33 / 67.42 µs |

The first request was “Take me to the camera”. Timing began inside the JVM before calling the parser. Each warm condition ran 30 unmeasured passes and 30 measured passes over 65 held-out rows in file order. Timings include abstentions. The fallback rechecks the parser on a miss. All runs completed. Android rendering, confirmation, dispatch, memory, battery and thermal behavior remain unmeasured.

The model uses 419 distinct features and 961 nonzero document weights. All reference strings and code are local and covered by the [project license](../LICENSE). No external weights, tokenizer or inference runtime are needed.

## Reproduce

Run from the repository root. The timing pilot used the sources at `25bfb9b9b2acf5f6b299c17c16a5a97333e03258`. The optional [timing driver](SuggestionsBenchmark.kt) uses the Kotlin command-line compiler with JDK 17. The last two commands print one first-call duration each in nanoseconds. Repeat in fresh JVMs for cold samples.

```sh
./gradlew testTypedDebugUnitTest --tests dev.freedive.SuggestionsTest --info
out=$(mktemp -d)
revision=25bfb9b9b2acf5f6b299c17c16a5a97333e03258
git show "$revision:src/main/kotlin/dev/freedive/Commands.kt" > "$out/Commands.kt"
git show "$revision:src/main/kotlin/dev/freedive/Suggestions.kt" > "$out/Suggestions.kt"
git show "$revision:benchmarks/SuggestionsBenchmark.kt" > "$out/SuggestionsBenchmark.kt"
shasum -a 256 "$out/Commands.kt" "$out/Suggestions.kt"
kotlinc "$out"/*.kt -jvm-target 17 -include-runtime -d "$out/suggestions.jar"
java -jar "$out/suggestions.jar"
java -jar "$out/suggestions.jar" rules
java -jar "$out/suggestions.jar" combined
```

The original parser from the earlier suggestion PR has SHA-256 `52bc3723392b656a3de1ee30ce99ce4c08192aa565cae1899738ae8995f5bdb7`. The following digests identify the expanded parser and other inputs used for timing.

```text
c32b68d47d9b3449e2ec1cdf88c58b7c30c8ab4409e9a16ff7a993f4a8861b9c  Suggestions.kt
85cf3660b0b05278d3570e394cb612ba704be12ae3af60a3178e9c8fb154b4f0  Commands.kt
8dde1d9cf669b02324b47617b4a83b41e3dea774d1680858e7bd7b7469845ed3  suggestions-dev.tsv
1089f8acc55b52b12ba64dad77bbab4c4260774af2e4775d140acb9bf55cfad0  suggestions-heldout.tsv
```
