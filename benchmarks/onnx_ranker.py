"""Compare a local multilingual MiniLM ranker on Freedive's synthetic requests."""

import argparse
import hashlib
import json
import math
import re
from importlib.metadata import version
from pathlib import Path

from .evaluate import evaluate

MODEL = "sentence-transformers/paraphrase-multilingual-MiniLM-L12-v2"
REVISION = "e8f8c211226b894fcb81acc59f3b34ba3efd5f42"
WEIGHTS = "783fea82d71a58179b830a4dbd2d58447e640609e98eedf9ffa12622d375a672"
TOKENIZER = "2c3387be76557bd40970cec13153b3bbf80407865484b209e655e5e4729076b8"
MIN_SCORE = 0.70
MIN_MARGIN = 0.05

# One canonical command per language and destination, independent of the fixtures.
EXAMPLES = {
    "WIFI": ("Wi-Fi settings", "无线网络设置"),
    "BLUETOOTH": ("Bluetooth settings", "蓝牙设置"),
    "DISPLAY": ("Display settings", "显示设置"),
    "SOUND": ("Sound settings", "声音设置"),
    "BATTERY": ("Battery saver settings", "电池设置"),
    "SETTINGS": ("Settings", "设置"),
    "CAMERA": ("Camera", "相机"),
    "CALCULATOR": ("Calculator", "计算器"),
    "MAPS": ("Maps", "地图"),
    "BROWSER": ("Browser", "浏览器"),
    "ALARMS": ("Alarms", "闹钟"),
}

_REQUEST = re.compile(r"(?:[A-Za-z][A-Za-z '’-]*[.!?]?|[\u4e00-\u9fff]+[。！？]?)")
_BLOCKED = re.compile(
    r"\b(?:and|or|then|next|after|before|also|don't|don’t|not|no|never|except|without|"
    r"ignore|delete|send|cancel|stop|where|find|show me)\b"
    r"|然后|接着|再|以及|并|或者|和|除了|别|不|取消|停|忽略|删除|发送|在哪|找到",
    re.IGNORECASE,
)


def eligible(request: str) -> bool:
    return 2 <= len(request) <= 80 and bool(_REQUEST.fullmatch(request)) and not _BLOCKED.search(request)


def _verified(path: Path, digest: str) -> Path:
    checksum = hashlib.sha256()
    with path.open("rb") as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b""):
            checksum.update(block)
    if checksum.hexdigest() != digest:
        raise ValueError(f"Unexpected SHA-256 for {path.name}. Check the export revision.")
    return path


def select(scores, minimum=MIN_SCORE, margin=MIN_MARGIN):
    if scores is None:
        return None
    if not all(math.isfinite(score) and abs(score) <= 1.00001 for score in scores):
        raise ValueError("Invalid cosine similarity")
    ranked = sorted(zip(scores, EXAMPLES, strict=True), reverse=True)
    best, destination = ranked[0]
    return destination if best >= minimum and best - ranked[1][0] >= margin else None


def load_scorer(directory: Path):
    weights = _verified(directory / "model_qint8_arm64.onnx", WEIGHTS)
    vocab = _verified(directory / "tokenizer.json", TOKENIZER)

    import numpy as np
    import onnxruntime as ort
    from tokenizers import Tokenizer

    ort.disable_telemetry_events()
    options = ort.SessionOptions()
    options.intra_op_num_threads = 1
    options.inter_op_num_threads = 1
    session = ort.InferenceSession(str(weights), options, providers=["CPUExecutionProvider"])
    tokenizer = Tokenizer.from_file(str(vocab))
    tokenizer.no_truncation()
    tokenizer.no_padding()

    def embed(text):
        tokens = tokenizer.encode(text)
        if len(tokens.ids) > 128:
            raise ValueError("Input exceeds the model context")
        inputs = {
            "input_ids": np.array([tokens.ids], dtype=np.int64),
            "attention_mask": np.array([tokens.attention_mask], dtype=np.int64),
            "token_type_ids": np.array([tokens.type_ids], dtype=np.int64),
        }
        # Every token belongs to the one unpadded request.
        hidden = session.run(["last_hidden_state"], inputs)[0]
        vector = hidden[0].mean(axis=0)
        norm = np.linalg.norm(vector)
        if not np.isfinite(norm) or norm == 0:
            raise ValueError("Invalid sentence embedding")
        return vector / norm

    references = np.array([
        (embed(f"Open {en}"), embed(f"打开{zh}")) for en, zh in EXAMPLES.values()
    ])

    def score(request):
        if not eligible(request):
            return None
        # Compare destinations, so two translations cannot compete for the margin.
        return np.einsum("ijd,d->ij", references, embed(request)).max(axis=1).tolist()

    return score


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--model-dir", required=True, type=Path)
    parser.add_argument("--split", choices=("dev", "heldout"), default="dev")
    parser.add_argument("--warmups", type=int, default=0)
    parser.add_argument("--repeats", type=int, default=1)
    args = parser.parse_args()
    if args.repeats < 1 or args.warmups < 0:
        parser.error("Use positive repeats and nonnegative warmups")
    try:
        score = load_scorer(args.model_dir)
        report = evaluate(lambda request: select(score(request)), split=args.split,
                          repeats=args.repeats, warmups=args.warmups)
    except ImportError:
        parser.error("Install the optional dependencies from benchmarks/requirements-onnx.txt")
    except (OSError, ValueError) as error:
        parser.error(str(error))
    report.update(
        backend="onnx", runtime=version("onnxruntime"), model=MODEL, revision=REVISION,
        model_sha256=WEIGHTS, tokenizer_sha256=TOKENIZER, threads=1,
        min_score=MIN_SCORE, min_margin=MIN_MARGIN,
    )
    print(json.dumps(report, indent=2))
    return int(any(
        row["errors"] or row["unsafe"] or row["wrong"] for row in report["languages"].values()
    ))


if __name__ == "__main__":
    raise SystemExit(main())
