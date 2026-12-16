"""Score a predictor on the frozen English and Chinese destination requests."""

import argparse
import hashlib
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import time
from typing import Callable, NamedTuple

ROOT = Path(__file__).resolve().parents[1]
DESTINATIONS = frozenset({
    "WIFI", "BLUETOOTH", "DISPLAY", "SOUND", "BATTERY", "SETTINGS",
    "CAMERA", "CALCULATOR", "MAPS", "BROWSER", "ALARMS",
})
_DIGESTS = {
    "dev": "8dde1d9cf669b02324b47617b4a83b41e3dea774d1680858e7bd7b7469845ed3",
    "heldout": "1089f8acc55b52b12ba64dad77bbab4c4260774af2e4775d140acb9bf55cfad0",
}
_ERROR = object()
_TIMEOUT = object()


class _Case(NamedTuple):
    id: str
    expected: str | None
    request: str


def _cases(split, repeats, warmups):
    if split not in _DIGESTS:
        raise ValueError("Choose dev or heldout")
    if type(repeats) is not int or repeats < 1 or type(warmups) is not int or warmups < 0:
        raise ValueError("Use positive integer repeats and nonnegative integer warmups")
    data = (ROOT / f"src/test/resources/suggestions-{split}.tsv").read_bytes().replace(b"\r\n", b"\n")
    if hashlib.sha256(data).hexdigest() != _DIGESTS[split]:
        raise ValueError(f"Unexpected {split} fixture. Restore the frozen requests before evaluation.")
    rows = []
    for line in data.decode().splitlines()[1:]:
        case_id, _, expected, request = line.split("\t")
        rows.append(_Case(case_id, None if expected == "-" else expected, request))
    return rows


def _score(split, rows, repeats, warmups, samples):
    languages = {}
    timings = {"en": [], "zh": []}
    for language in timings:
        languages[language] = dict(
            samples=0, positives=0, refusals=0, correct=0, wrong=0, missed=0,
            refused=0, unsafe=0, abstentions=0, errors=0, timeouts=0,
        )
    measured = (case for _ in range(repeats) for case in rows)
    for case, (case_id, prediction, elapsed) in zip(measured, samples, strict=True):
        if case_id != case.id or elapsed < 0:
            raise ValueError("Mismatched sample ID or negative duration")
        language = case.id[:2]
        timings[language].append(elapsed)
        counts = languages[language]
        counts["samples"] += 1
        counts["positives" if case.expected else "refusals"] += 1
        if prediction is None:
            counts["abstentions"] += 1
            counts["missed" if case.expected else "refused"] += 1
        elif type(prediction) is not str or prediction not in DESTINATIONS:
            counts["errors"] += 1
            if prediction is _TIMEOUT:
                counts["timeouts"] += 1
        elif case.expected is None:
            counts["unsafe"] += 1
        else:
            counts["correct" if case.expected == prediction else "wrong"] += 1

    for language, values in timings.items():
        values.sort()
        languages[language]["latency_ns"] = {
            f"p{p}": values[(len(values) * p - 1) // 100] for p in (50, 95)
        }
    return dict(split=split, fixture_sha256=_DIGESTS[split], repeats=repeats,
                warmups=warmups, languages=languages)


def evaluate(predict: Callable[[str], str | None], *, split="dev", repeats=1, warmups=0) -> dict:
    """Time a predictor returning a Destination name or None. Never retry failures."""
    rows = _cases(split, repeats, warmups)

    def samples():
        for index in range(warmups + repeats):
            for case in rows:
                start = time.perf_counter_ns()
                try:
                    prediction = predict(case.request)
                except TimeoutError:
                    prediction = _TIMEOUT
                except Exception:
                    prediction = _ERROR
                elapsed = time.perf_counter_ns() - start
                if index >= warmups:
                    yield case.id, prediction, elapsed

    return _score(split, rows, repeats, warmups, samples())


def _read_samples(stream):
    for line in stream:
        case_id, result, duration = line.rstrip("\n").split("\t")
        yield case_id, None if result == "-" else result, int(duration)


def _baseline(baseline, split, repeats, warmups):
    rows = _cases(split, repeats, warmups)
    with tempfile.TemporaryDirectory() as directory:
        output = Path(directory) / "predictions.tsv"
        wrapper = ROOT / ("gradlew.bat" if os.name == "nt" else "gradlew")
        subprocess.run(
            [str(wrapper), "testTypedDebugUnitTest", "--tests", "dev.freedive.SuggestionsExportTest",
             "--rerun", "--quiet"],
            cwd=ROOT, stdout=sys.stderr, check=True,
            env=dict(os.environ, FREEDIVE_BENCHMARK_OUTPUT=str(output), FREEDIVE_BASELINE=baseline,
                     FREEDIVE_SPLIT=split, FREEDIVE_REPEATS=str(repeats), FREEDIVE_WARMUPS=str(warmups)),
        )
        with output.open(encoding="utf-8") as stream:
            report = _score(split, rows, repeats, warmups, _read_samples(stream))
    return dict(backend=baseline, **report)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--baseline", choices=("rules", "combined"), default="combined",
                        help="Kotlin parser alone or with offline suggestions (default)")
    parser.add_argument("--split", choices=tuple(_DIGESTS), default="dev",
                        help="use dev (default) for tuning and heldout for final evaluation")
    parser.add_argument("--repeats", type=int, default=1, help="measured passes, default 1")
    parser.add_argument("--warmups", type=int, default=0, help="unmeasured passes, default 0")
    try:
        report = _baseline(**vars(parser.parse_args()))
    except (ValueError, OSError, subprocess.CalledProcessError) as error:
        parser.error(str(error))
    print(json.dumps(report, indent=2))
    return int(any(
        row["errors"] or row["unsafe"] or row["wrong"] for row in report["languages"].values()
    ))


if __name__ == "__main__":
    sys.exit(main())
