import io
import json
from pathlib import Path
import unittest
from unittest.mock import Mock, patch

from benchmarks import evaluate as benchmark


class EvaluationTest(unittest.TestCase):
    def test_covers_frozen_requests_and_preserves_confusables(self):
        requests = []
        for split, size, positives in (("dev", 36, 15), ("heldout", 65, 25)):
            report = benchmark.evaluate(requests.append, split=split)
            self.assertEqual(split, report["split"])
            for language in ("en", "zh"):
                counts = report["languages"][language]
                self.assertEqual(size, counts["samples"])
                self.assertEqual(size, counts["abstentions"])
                self.assertEqual(positives, counts["missed"])
                self.assertEqual(size - positives, counts["refused"])
                self.assertEqual(0, counts["errors"])
        self.assertEqual(202, len(set(requests)))
        self.assertIn("Navigate to ca\u200bmera", requests)
        self.assertIn("前往相\u200b机", requests)

    def test_errors_and_unsafe_predictions_never_count_as_refusals(self):
        def predict(text):
            if text == "Open Camera roll":
                raise RuntimeError("private diagnostic")
            if text == "Do not go to Wi-Fi":
                raise TimeoutError()
            return {
                "Open camera": "CAMERA",
                "Open alarms": "MAPS",
                "Go to the app": "SETTINGS",
                "Go to options": "settings",
                "Bring up the menu": ["CAMERA"],
                "带我去相机": "CAMERA",
            }.get(text)

        report = benchmark.evaluate(predict)
        english = report["languages"]["en"]
        self.assertEqual(1, english["correct"])
        self.assertEqual(1, english["wrong"])
        self.assertEqual(13, english["missed"])
        self.assertEqual(1, english["unsafe"])
        self.assertEqual(4, english["errors"])
        self.assertEqual(1, english["timeouts"])
        self.assertEqual(16, english["refused"])
        self.assertEqual(1, report["languages"]["zh"]["correct"])
        output = json.dumps(report)
        self.assertNotIn("private diagnostic", output)
        self.assertNotIn("Go to options", output)

    def test_nearest_rank_percentiles_exclude_warmups(self):
        ticks = [t for n in range(1, 217) for t in (n * 1000, n * 1000 + n)]
        predictor = Mock(return_value=None)
        with patch.object(benchmark.time, "perf_counter_ns", side_effect=ticks):
            report = benchmark.evaluate(predictor, repeats=2, warmups=1)
        self.assertEqual(216, predictor.call_count)
        english = report["languages"]["en"]
        self.assertEqual(72, english["samples"])
        self.assertEqual({"p50": 108, "p95": 177}, english["latency_ns"])
        self.assertEqual({"p50": 144, "p95": 213}, report["languages"]["zh"]["latency_ns"])

    def test_invalid_inputs_stop_before_first_prediction(self):
        predictor = Mock()
        for invalid in (dict(split="../file"), dict(repeats=0), dict(warmups=-1), dict(repeats=1.2)):
            with self.subTest(invalid=invalid), self.assertRaises(ValueError):
                benchmark.evaluate(predictor, **invalid)
        with patch.object(Path, "read_bytes", return_value=b"edited fixture"), self.assertRaises(ValueError):
            benchmark.evaluate(predictor)
        predictor.assert_not_called()

    @patch.object(benchmark.subprocess, "run")
    def test_kotlin_export_requires_matching_sample_sequence(self, run):
        for data in ("en01\tCAMERA\t1\n", "en02\tCAMERA\t1\n", "en01\tCAMERA\t-1\n"):
            def write_export(*args, **kwargs):
                Path(kwargs["env"]["FREEDIVE_BENCHMARK_OUTPUT"]).write_text(data, encoding="utf-8")
            run.side_effect = write_export
            with self.subTest(data=data), self.assertRaises(ValueError):
                benchmark._baseline("rules", "dev", 1, 0)

    @patch.object(benchmark, "_baseline")
    def test_cli_flags_wrong_destinations_and_errors(self, baseline):
        for field in ("wrong", "errors"):
            counts = dict(wrong=0, unsafe=0, errors=0)
            counts[field] = 1
            baseline.return_value = dict(languages=dict(en=counts))
            with self.subTest(field=field), patch.object(benchmark.sys, "argv", ["evaluate"]), patch("sys.stdout"):
                self.assertEqual(1, benchmark.main())

    @patch.object(benchmark.subprocess, "run")
    def test_cli_reports_unsafe_results_and_fails(self, run):
        def write_export(*args, **kwargs):
            output = Path(kwargs["env"]["FREEDIVE_BENCHMARK_OUTPUT"])
            output.write_text("".join(
                f"{lang}{number:02d}\tCAMERA\t12\n"
                for lang in ("en", "zh") for number in range(1, 37)
            ), encoding="utf-8")

        run.side_effect = write_export
        with patch.object(benchmark.sys, "argv", ["evaluate"]), patch("sys.stdout", new=io.StringIO()) as out:
            self.assertEqual(1, benchmark.main())
        report = json.loads(out.getvalue())
        self.assertEqual("combined", report["backend"])
        self.assertEqual(21, report["languages"]["en"]["unsafe"])
        self.assertEqual({"p50": 12, "p95": 12}, report["languages"]["zh"]["latency_ns"])


if __name__ == "__main__":
    unittest.main()
