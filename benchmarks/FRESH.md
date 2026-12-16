# New Android requests

Two agents wrote [English](../src/test/resources/fresh-english.tsv) and [Simplified Chinese](../src/test/resources/fresh-chinese.tsv) examples independently. Each had the list of Android destinations and the task categories, without the parser or earlier examples. We froze the files before running the parser. These are synthetic requests. They do not measure speech recognition, real-world intent frequencies or successful Android handoffs.

## First pass

On `868a176` the parser and fallback found **28 of 88** requested destinations. They proposed no wrong destinations and rejected **88 of 88** negatives. Each language has one example per destination in each category. The negatives include quoted instructions, changes of mind, direct settings changes and multi-step requests.

| Language and phrasing | Exact matches | Additional suggestions | Total correct | Missed |
| --- | ---: | ---: | ---: | ---: |
| English direct | 12 | 1 | 13/22 | 9 |
| English everyday | 0 | 2 | 2/22 | 20 |
| Chinese direct | 9 | 4 | 13/22 | 9 |
| Chinese everyday | 0 | 0 | 0/22 | 22 |

Four direct requests match one of the earlier 290 examples after Unicode NFKC normalization, case folding and removing non-alphanumeric characters. All four were correct (`fresh-en-001`, `fresh-zh-009`, `fresh-zh-013`, `fresh-zh-025`). Excluding them leaves **24/84** correct and all **88/88** refusals. Wording can still resemble training examples.

Direct requests can miss when a literal label takes priority. For example, the first build treated “Open my alarms” as a label called “my alarms”. More conversational requests often describe a menu without using its exact name. “Show me” still asks for a label. A label or a suggestion to look up an installed app earns no destination credit.

## After updating the grammar

We used these examples while adding app names, Settings page names and conversational navigation in both languages. Exact commands still take priority. A suggestion only leads to a preview if the user chooses it.

| Language and phrasing | Exact matches | Additional suggestions | Total correct | Missed |
| --- | ---: | ---: | ---: | ---: |
| English direct | 20 | 1 | 21/22 | 1 |
| English everyday | 0 | 20 | 20/22 | 2 |
| Chinese direct | 17 | 5 | 22/22 | 0 |
| Chinese everyday | 0 | 21 | 21/22 | 1 |

The updated rules covered **84/88** with zero wrong destinations and **88/88** refusals. This measures regression coverage. Two English misses use “Show me”, one asks for the configured default browser, and one Chinese request combines a date-range question with Calendar. We kept each of those inputs unchanged.

## Second independent sample

Two new writers received just the same destination list and task categories. Each wrote a short request, a conversational request, a negative mention and an unsupported request for each destination. They had no access to either implementation or earlier examples. We recorded both hashes before scoring the [English](../src/test/resources/validation-en.tsv) and [Chinese](../src/test/resources/validation-zh.tsv) files. All requests are synthetic text, including the “spoken” category.

| Sample | Original rules and suggestions at `c35db76` | Updated at `2494cfe` | Wrong destinations in either build |
| --- | ---: | ---: | ---: |
| English short | 11/22 | 14/22 | 0 |
| English conversational | 0/22 | 3/22 | 0 |
| Chinese short | 8/22 | 16/22 | 0 |
| Chinese conversational | 0/22 | 3/22 | 0 |
| Total | 19/88 | 36/88 | 0 |

The same normalization found four repeats across earlier samples, `check-en-001` and `check-zh-021`, `053` and `077`. Removing those leaves **17/84** before and **32/84** after. Longer conversational wording remains a weak point. These figures are separate from the 84/88 on familiar requests above.

Neither build proposed a fixed destination in the 88 negative trials. Both offered irrelevant app lookups for three requests involving a browser tab, a camera shot and a map search. A fourth request used “Show me” and stayed a label search. The follow-up fix rejects those three lookups and checks each negative with an empty screen. No negative now offers an app lookup, a destination or a pending action. This last check uses known inputs.

### Later speech phrasing checks

We shared the weak conversational score with two other agents and asked them to improve general phrasing without reading the fixtures. The English rules now accept common greetings and contractions. The Chinese rules handle more word orders, classifiers and polite endings. The follow-up reached **48/88**, including 14 short and 5 conversational English requests and 19 short and 10 conversational Chinese requests. Zero wrong destinations and 88/88 negatives without an app lookup. We had already evaluated this file, so this is a regression check. We did not run speech recognition.

## Third independent sample

A separate agent wrote 176 [English](../src/test/resources/voice-trial-en.tsv) and [Simplified Chinese](../src/test/resources/voice-trial-zh.tsv) requests without seeing the repository or earlier examples. We froze the files before scoring. Each language has one short request and one conversational request per destination. The other 44 rows per language cover no intent or unsupported actions. All inputs are synthetic text.

Two other agents worked on how people describe Settings pages in English and Mandarin. They could read the language code and its tests. They had no access to the new sample or its scores. We froze both changes before their first run against these files.

| Requests | Before at `d2a1ee4` | After at `6e63f2f` |
| --- | ---: | ---: |
| English short | 16/22 | 16/22 |
| English conversational | 1/22 | 4/22 |
| Chinese short | 16/22 | 18/22 |
| Chinese conversational | 2/22 | 4/22 |
| Correct destinations | 35/88 | 42/88 |
| No intent declined | 44/44 | 44/44 |
| Unsupported requests declined | 44/44 | 44/44 |

No wrong destinations were proposed. All 88 negatives produced no command, lookup or suggestion on either build. The same normalization found seven positives from the earlier 642 rows, six correct on both builds, and two repeated negatives. Removing all nine gives **29/81** before and **36/81** after, with **86/86** negatives declined. This balanced sample cannot predict the mix of requests on a phone.

Only **8/44** conversational requests worked on this new sample. On the two earlier samples the same build reached 84/88 and 59/88. Those are regression scores on familiar inputs. The test now checks all three sets. Use new examples for the next independent comparison.

## When a requested label is absent

“Open the sound settings for me” can be a request for a literal label. The parser keeps that interpretation until the app checks its current screen. If no such label exists, the app can offer a destination suggestion. A disabled, clipped or duplicate label still counts as present. Selecting the suggestion creates a preview and the user must still confirm.

We reran the known examples with an extra check for missing labels at `0f1da2c`. The first sample stayed at 84/88. The second gained four suggestions (59 to 63/88). The third gained three brief suggestions (42 to 45/88). Its conversational score stayed at 8/44. None of the 264 negatives across these three samples gained a destination. These are regression checks after seeing the examples. The original comparison above uses only the request text.

## Reproduce

The [test](../src/test/kotlin/dev/freedive/FreshRequestsTest.kt) runs the real parser, checks each canonical suggestion by parsing it again and rejects wrong destinations. For negatives it also checks for other parsed commands and explicit app requests. Use revision `c35db76` to reproduce the first pass on the first sample. For the third sample use `d0082fc` (the fixtures on top of `d2a1ee4`) and `6e63f2f`.

```sh
./gradlew --max-workers 1 testTypedDebugUnitTest --tests dev.freedive.FreshRequestsTest --info
shasum -a 256 src/test/resources/fresh-*.tsv
shasum -a 256 src/test/resources/validation-*.tsv
shasum -a 256 src/test/resources/voice-trial-*.tsv
```

```text
6e0159b007f2b6fc87ef43a0d96fdc8a59022f5bc49a2709124fc40f0328296d  src/test/resources/fresh-chinese.tsv
5916ecf1b3ae2ca70eeb7ab1475ec8c17816489b1422dc20afca2cc95e93c037  src/test/resources/fresh-english.tsv
e2d829c18beee7b3ccc246c8ae8d38ec938ff74ece896197af8a68eb70d2a812  src/test/resources/validation-en.tsv
4385c98d07779714c4d80fdf478e67903d1967a5b27af0a53bf271a83fb93898  src/test/resources/validation-zh.tsv
a9069fbc7fdcc75bcce0d30662f2197d2f18c52caef9e41cd115ccc4c46938c0  src/test/resources/voice-trial-en.tsv
4c2f8b24122b0220d513cebc9de2c78fbcbcbbaa0e80e3f54b8c1c9ff64aed7d  src/test/resources/voice-trial-zh.tsv
```
