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

Direct requests can miss when a literal label takes priority. For example, “Open my alarms” asks to open a label called “my alarms”. More conversational requests often describe a menu without using its exact name. “Show me” still asks for a label. A label or a suggestion to look up an installed app earns no destination credit.

## Reproduce

The [test](../src/test/kotlin/dev/freedive/FreshRequestsTest.kt) runs the real parser, checks each canonical suggestion by parsing it again and rejects wrong destinations. For negatives it also checks for other parsed commands and explicit app requests. The original minimums guard the first pass. Later changes made with these cases in view are regression results.

```sh
./gradlew --max-workers 1 testTypedDebugUnitTest --tests dev.freedive.FreshRequestsTest --info
shasum -a 256 src/test/resources/fresh-*.tsv
```

```text
6e0159b007f2b6fc87ef43a0d96fdc8a59022f5bc49a2709124fc40f0328296d  src/test/resources/fresh-chinese.tsv
5916ecf1b3ae2ca70eeb7ab1475ec8c17816489b1422dc20afca2cc95e93c037  src/test/resources/fresh-english.tsv
```
