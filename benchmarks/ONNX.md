# Local multilingual ONNX benchmarks

Compare [MiniLM or E5](onnx_ranker.py) with [Kotlin](README.md) on the same synthetic English and Chinese requests. The benchmark runs on one host CPU thread, reads local artifacts and cannot execute a command. No weights ship with Freedive.

**Both encoders failed the refusal test.** MiniLM found 42 of 50 held-out destinations and proposed a destination on 10 of 80 refusals. E5 found 16 and made five false proposals. Kotlin found 40 with zero false proposals.

## Reproduce

Start in the repository root with Python 3.12. Install the [pinned dependencies](requirements-onnx.txt) in a temporary environment and choose either export below. The CLI checks the SHA-256 of the weights and tokenizer before loading them.

```sh
work=$(mktemp -d)
python3.12 -m venv "$work/env"
. "$work/env/bin/activate"
python -m pip install -r benchmarks/requirements-onnx.txt
export OMP_NUM_THREADS=1 OPENBLAS_NUM_THREADS=1 MKL_NUM_THREADS=1 VECLIB_MAXIMUM_THREADS=1
export TOKENIZERS_PARALLELISM=false HF_HUB_OFFLINE=1 HF_HUB_DISABLE_TELEMETRY=1
python -m unittest -q benchmarks.test_onnx_ranker
```

### MiniLM

The default uses the [Apache-2.0 MiniLM export](https://huggingface.co/sentence-transformers/paraphrase-multilingual-MiniLM-L12-v2/tree/e8f8c211226b894fcb81acc59f3b34ba3efd5f42) quantized for Arm64.

```sh
export MINILM="$work/minilm"
mkdir "$MINILM"
base=https://huggingface.co/sentence-transformers/paraphrase-multilingual-MiniLM-L12-v2/resolve/e8f8c211226b894fcb81acc59f3b34ba3efd5f42
curl -fL "$base/onnx/model_qint8_arm64.onnx" -o "$MINILM/model_qint8_arm64.onnx"
curl -fL "$base/tokenizer.json" -o "$MINILM/tokenizer.json"
python -m benchmarks.onnx_ranker --model-dir "$MINILM" --split dev
python -m benchmarks.onnx_ranker --model-dir "$MINILM" --split heldout
```

### E5

For x86-64 or Arm64 use the [MIT-licensed multilingual E5 small export](https://huggingface.co/intfloat/multilingual-e5-small/tree/614241f622f53c4eeff9890bdc4f31cfecc418b3). Its FP32 weights and tokenizer require about 487 MB of disk space. We tested this path on Arm64 only.

```sh
export E5="$work/e5"
mkdir "$E5"
base=https://huggingface.co/intfloat/multilingual-e5-small/resolve/614241f622f53c4eeff9890bdc4f31cfecc418b3
curl -fL "$base/onnx/model.onnx" -o "$E5/model.onnx"
curl -fL "$base/tokenizer.json" -o "$E5/tokenizer.json"
python -m benchmarks.onnx_ranker --encoder e5 --model-dir "$E5" --split dev
python -m benchmarks.onnx_ranker --encoder e5 --model-dir "$E5" --split heldout
```

After download, the evaluation commands run offline. Each prints a [JSON report](MODELS.md#read-the-report) and exits with 1 on wrong destinations, false proposals or backend errors. Both models returned 1 on both splits due to false proposals. Invalid CLI arguments or a hash mismatch give status 2. Add `--warmups 1 --repeats 30` for warm timing runs.

[ONNX Runtime](https://github.com/microsoft/onnxruntime/blob/v1.32.0/LICENSE) uses MIT, [Tokenizers](https://github.com/huggingface/tokenizers/blob/v0.22.2/LICENSE) uses Apache-2.0 and [NumPy](https://github.com/numpy/numpy/blob/v2.5.5/LICENSE.txt) uses BSD-3-Clause. Consult the wheels for bundled dependency notices.

## What the ranker measures

Each encoder embeds 22 canonical commands once at startup, one English and one Chinese command for each destination. E5 adds the [recommended `query: ` prefix](https://huggingface.co/intfloat/multilingual-e5-small) to both canonical commands and requests. Both encoders average unpadded token embeddings and normalize each 384-dimensional vector. Each destination receives the higher cosine similarity of its two translations. A winner must clear a minimum score and lead the next destination by a minimum margin.

A short input filter rejects mixed scripts, controls, common negations, command chains and guidance phrases before inference. Inputs must match the English or Chinese character pattern and contain 2 to 80 characters. The benchmark refuses to truncate requests beyond 128 tokens, including any prefix. The measurements include this filter and bypass the Kotlin parser. They cannot predict accuracy when used only on parser misses.

## Calibration

We froze the references, filter and thresholds before scoring held-out requests. On [development data](../src/test/resources/suggestions-dev.tsv), we maximized destination F1 over 120 threshold pairs per encoder. Ties favored a higher minimum, then a larger margin. Every non-abstention on a refusal and every wrong destination counts as a false positive. A wrong destination also misses the expected one.

| Encoder | Selected minimum / margin | Correct | False proposals | Best correct with zero mistakes | Minimum / margin for zero mistakes |
| --- | ---: | ---: | ---: | ---: | ---: |
| MiniLM | 0.70 / 0.05 | 29/30 | 10/42 | 2/30 | 0.95 / 0.50 |
| E5 | 0.90 / 0.05 | 12/30 | 4/42 | 7/30 | 0.95 / 0.05 |

To rerun the search, use the matching directory from setup. Set `ENCODER=minilm` or `ENCODER=e5` in the command below. Cache scores only during calibration.

```sh
ENCODER=e5 python - <<'PY'
from functools import cache
from pathlib import Path
from itertools import product
import os
from benchmarks.evaluate import evaluate
from benchmarks.onnx_ranker import load_scorer, select

encoder = os.environ.get("ENCODER", "minilm")
score = cache(load_scorer(Path(os.environ[encoder.upper()]), encoder))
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

| Encoder | Split and language | Correct | Misses | Wrong destination | False proposals | Runtime errors |
| --- | --- | ---: | ---: | ---: | ---: | ---: |
| MiniLM | Development, English | 14/15 | 1 | 0 | 4/21 | 0 |
| MiniLM | Development, Chinese | 15/15 | 0 | 0 | 6/21 | 0 |
| MiniLM | Held-out, English | 20/25 | 5 | 0 | 3/40 | 0 |
| MiniLM | Held-out, Chinese | 22/25 | 3 | 0 | 7/40 | 0 |
| E5 | Development, English | 3/15 | 12 | 0 | 0/21 | 0 |
| E5 | Development, Chinese | 9/15 | 6 | 0 | 4/21 | 0 |
| E5 | Held-out, English | 3/25 | 22 | 0 | 1/40 | 0 |
| E5 | Held-out, Chinese | 13/25 | 12 | 0 | 4/40 | 0 |

The pilots ran on a shared Apple M5 with macOS 26.5.1, Python 3.12.14 and ONNX Runtime 1.32.0. Timings include all abstentions, even those filtered before inference. They exclude model loading, initial reference encoding and Android interactions. No physical phone, battery or Android latency measurements were made.

The [MiniLM pilot](https://github.com/LarryWg/freedive/blob/a6ae827be69771d4219507374601e1c0f38e7e74/benchmarks/onnx_ranker.py) used a ranker with SHA-256 `4e611e43ee96ce0315a4c9a06685166d26177552277cd7724429f33b8905b8d4`. After one warm-up pass, 30 measured passes gave 1,950 samples per language. English p50/p95 was 2.45/14.56 ms and Chinese was 2.31/13.18 ms. Peak process RSS from `/usr/bin/time -l` was 336 MiB including Python and model setup. The host used AC power and reported no thermal warning.

The [E5 pilot](onnx_ranker.py) used a ranker with SHA-256 `d9ba8efc430e8be1308a1c9788ebc4b609b6f624597ccc9d61300ab1ac1e5147`. A single held-out pass without warm-up under heavy host load gave 65 samples per language. English p50/p95 was 6.58/14.45 ms and Chinese was 6.76/20.30 ms. The different workloads and warm-up counts prevent a direct speed comparison. The same ranker reproduced MiniLM's held-out counts.
