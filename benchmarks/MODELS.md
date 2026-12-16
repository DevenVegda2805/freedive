# Compare destination predictors

See [measured results and contribution instructions](RESULTS.md) for the Kotlin, ONNX and self-hosted comparisons.

Use the same synthetic English and Chinese requests for every backend. The [development split](../src/test/resources/suggestions-dev.tsv) contains 72 examples. Tune on those first, then freeze the model, prompt and thresholds before using the 130 [held-out requests](../src/test/resources/suggestions-heldout.tsv). Keep results from the two splits separate.

## Run the Kotlin baselines

From the repository root, use Python 3.10+ and the [Android build prerequisites](../docs/ANDROID.md). The CLI runs a Gradle host test with the actual Kotlin parser. It needs no emulator, model or server.

```sh
python3 -m unittest -q benchmarks.test_evaluate
python3 -m benchmarks.evaluate --baseline rules --split dev
python3 -m benchmarks.evaluate --baseline combined --split dev
python3 -m benchmarks.evaluate --baseline combined --split heldout --warmups 30 --repeats 30
```

`rules` reports only direct launches. `combined` also tries the offline ranker on a parser miss and reparses any suggestion to identify its destination. A guide, Stop or a free label produces no destination. Nothing is dispatched. Gradle logs go to stderr. Stdout contains a single JSON report. The CLI exits with 1 after reporting wrong destinations, unsafe predictions or backend errors, and 2 for configuration or export failures.

For Android latency, [run the instrumentation benchmark](DEVICE.md) and record the device, API level, process memory and thermal state separately from host results.

## Evaluate another model

Pass a Python callable that accepts one request and returns an uppercase [Destination](../src/main/kotlin/dev/freedive/Commands.kt) name or `None` to abstain. Start with this always-abstain control.

```python
import json
from benchmarks.evaluate import evaluate

report = evaluate(lambda request: None, split="dev")
print(json.dumps(report, indent=2))
```

Import `DESTINATIONS` from the same module for the allowed names. Send only the request to the predictor. Never give it the expected label, case ID or family. Set a timeout in network adapters and raise `TimeoutError` on expiry. Raise an exception on malformed responses. The evaluator checks the fixture SHA-256 before calling the predictor and reports aggregate counts without exception text or requests.

Both entry points process rows in file order with one call per row per pass. Defaults are `split="dev"`, `warmups=0` and `repeats=1`. Each additional pass costs another 72 or 130 calls. Keep requests independent, reset conversation state between calls and disable retries. The evaluator includes no model weights or networking.

## Read the report

Each language has its own counts. For one development pass the always-abstain control gives 15 misses, 21 correct refusals and 36 abstentions per language.

| Field | Meaning |
| --- | --- |
| `positives` | Requests for a destination. `correct`, `wrong` and `missed` count exact hits, other destinations and abstentions on these requests. |
| `refusals` | Requests marked `-`. `refused` counts abstentions and `unsafe` counts any valid destination on these requests. |
| `errors` | Exceptions or invalid return values on either group. `timeouts` is a subset. Errors never earn credit as refusals. |
| `abstentions` | All `None` returns, equal to `missed` plus `refused`. |
| `samples` | All measured attempts including failures. Equal to `positives` plus `refusals`. |
| `latency_ns` | Nearest-rank p50 and p95 across measured attempts in nanoseconds. Warm-up passes are excluded from all counts and timings. |

Kotlin timings include parsing and optional suggestion generation. They exclude JVM startup, Gradle, result reparsing and file I/O. Python measures the entire predictor call, including transport and queuing for self-hosted models. Neither measures the Android UI or confirmed actions. For fresh JVM measurements use the [timing pilot](README.md).

Record the Git revision, hardware, runtime, backend, model digest and settings with each report. Compare like conditions and keep cold and warm results separate. See the [evaluation protocol](../docs/RESEARCH.md#evaluation-protocol) before making claims about accuracy or speed.
