# Local multilingual MiniLM benchmark

This [host experiment](onnx_ranker.py) compares one CPU ranker against [Kotlin](README.md) using the same synthetic destination requests. It runs outside Android, reads only local artifacts and cannot execute a command. No weights ship with Freedive.

**Keep this model out of the app.** The ranker found 42 of 50 held-out destinations, compared with 40 for Kotlin. It also proposed destinations on 10 of 80 requests that required abstention. Kotlin had zero such proposals. The model can mistake a related phrase like “Open Camera roll” for a request to open the camera.

## Reproduce

Run from the repository root on an Arm64 host with Python 3.12. The following setup fetches [pinned dependencies](requirements-onnx.txt) and two artifacts from the [Apache-2.0 model repository](https://huggingface.co/sentence-transformers/paraphrase-multilingual-MiniLM-L12-v2/tree/e8f8c211226b894fcb81acc59f3b34ba3efd5f42). The CLI checks the SHA-256 of both files before loading them.

```sh
work=$(mktemp -d)
python3.12 -m venv "$work/env"
. "$work/env/bin/activate"
python -m pip install -r benchmarks/requirements-onnx.txt
export MINILM="$work/model"
mkdir "$MINILM"
base=https://huggingface.co/sentence-transformers/paraphrase-multilingual-MiniLM-L12-v2/resolve/e8f8c211226b894fcb81acc59f3b34ba3efd5f42
curl -fL "$base/onnx/model_qint8_arm64.onnx" -o "$MINILM/model_qint8_arm64.onnx"
curl -fL "$base/tokenizer.json" -o "$MINILM/tokenizer.json"
```

After setup these commands run offline. Each evaluation prints a [JSON report](MODELS.md#read-the-report) and exits with 1 on wrong destinations, false proposals or backend errors. Both splits produced this exit status because of false proposals. Invalid CLI arguments or a hash mismatch give status 2.

```sh
export OMP_NUM_THREADS=1 OPENBLAS_NUM_THREADS=1 MKL_NUM_THREADS=1 VECLIB_MAXIMUM_THREADS=1
export TOKENIZERS_PARALLELISM=false HF_HUB_OFFLINE=1 HF_HUB_DISABLE_TELEMETRY=1
python -m unittest -q benchmarks.test_onnx_ranker
python -m benchmarks.onnx_ranker --model-dir "$MINILM" --split dev
python -m benchmarks.onnx_ranker --model-dir "$MINILM" --split heldout
python -m benchmarks.onnx_ranker --model-dir "$MINILM" --split heldout --warmups 1 --repeats 30
```

[ONNX Runtime](https://github.com/microsoft/onnxruntime/blob/v1.32.0/LICENSE) uses MIT, [Tokenizers](https://github.com/huggingface/tokenizers/blob/v0.22.2/LICENSE) uses Apache-2.0 and [NumPy](https://github.com/numpy/numpy/blob/v2.5.5/LICENSE.txt) uses BSD-3-Clause. Consult the wheels for bundled dependency notices.

## What the ranker measures

The ranker embeds 22 canonical commands once at startup, one English and one Chinese command for each destination. It averages unpadded token embeddings and normalizes each 384-dimensional vector. Queries use the same encoder. Each destination receives the higher cosine similarity of its two translations. The best destination must score at least 0.70 and lead the next destination by at least 0.05.

A short input filter rejects mixed scripts, controls, common negations, command chains and guidance phrases before inference. Inputs must match the English or Chinese character pattern and contain 2 to 80 characters. The encoder refuses to truncate requests beyond 128 tokens. The measurements include this filter and bypass the Kotlin parser. They cannot predict accuracy when used only on parser misses.

## Calibration

We froze the references, filter and thresholds before scoring held-out requests. On [development data](../src/test/resources/suggestions-dev.tsv), we maximized destination F1 over 120 threshold pairs. Ties favored a higher minimum, then a larger margin. Every non-abstention on a refusal and every wrong destination counts as a false positive. A wrong destination also misses the expected one.

The selected pair gave 29/30 correct and 10/42 false proposals. Requiring zero errors on the same grid left just 2/30 correct at 0.95 and 0.50. To repeat the search, cache scores only during calibration.

```sh
python - <<'PY'
from functools import cache
from pathlib import Path
from itertools import product
import os
from benchmarks.evaluate import evaluate
from benchmarks.onnx_ranker import load_scorer, select

score = cache(load_scorer(Path(os.environ["MINILM"])))
results = []
for minimum, margin in product(range(40, 100, 5), range(5, 51, 5)):
    report = evaluate(lambda q: select(score(q), minimum / 100, margin / 100), split="dev")
    rows = list(report["languages"].values())
    assert not any(row["errors"] for row in rows)
    hits = sum(row["correct"] for row in rows)
    bad = sum(row["wrong"] + row["unsafe"] for row in rows)
    positives = sum(row["positives"] for row in rows)
    f1 = 2 * hits / (positives + hits + bad)
    results.append((f1, minimum, margin, hits, bad))
print(max(results))
print(max(row for row in results if row[-1] == 0))
PY
```

## Pilot results

| Split and language | Correct | Misses | Wrong destination | False proposals | Runtime errors |
| --- | ---: | ---: | ---: | ---: | ---: |
| Development, English | 14/15 | 1 | 0 | 4/21 | 0 |
| Development, Chinese | 15/15 | 0 | 0 | 6/21 | 0 |
| Held-out, English | 20/25 | 5 | 0 | 3/40 | 0 |
| Held-out, Chinese | 22/25 | 3 | 0 | 7/40 | 0 |

The benchmark used the [ranker](onnx_ranker.py) at `c03fa3b` with SHA-256 `4e611e43ee96ce0315a4c9a06685166d26177552277cd7724429f33b8905b8d4`.

On a shared Apple M5 host with macOS 26.5.1, Python 3.12.14 and ONNX Runtime 1.32.0, one warm-up pass preceded 30 measured passes over the held-out split. The one-thread CPU run took 1,950 samples per language. English p50/p95 was 2.45/14.56 ms and Chinese was 2.31/13.18 ms. Measurements include all abstentions, even those filtered before inference. They exclude model loading, initial reference encoding and Android interactions. Repeated passes measure timing variation on the same inputs.

The host used AC power and reported no thermal warning. Peak process RSS from `/usr/bin/time -l` was 336 MiB, including Python and model setup. No physical phone, battery or Android latency measurements were made.
