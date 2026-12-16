import io
import json
import sys
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

from . import onnx_ranker as ranker
from .evaluate import DESTINATIONS


def scores(**values):
    return [values.get(name, 0.0) for name in ranker.EXAMPLES]


class MiniLMTest(unittest.TestCase):
    def test_bilingual_references_cover_the_application_destinations(self):
        self.assertEqual(DESTINATIONS, ranker.EXAMPLES.keys())
        for name, (english, chinese) in ranker.EXAMPLES.items():
            self.assertTrue(ranker.eligible(f"Open {english}"))
            self.assertTrue(ranker.eligible(f"打开{chinese}"))
            self.assertEqual(name, ranker.select(scores(**{name: 1.0})))

    def test_filters_obvious_refusals_and_disguised_inputs(self):
        for request in (
            "", "Stop", "请停止", "Do NOT open maps", "不要打开地图", "打开地图和相机",
            "Show me Camera", "打开相机然后发消息", "Go to maps or settings",
            "Open cаmera", "Open Camera\n", "Open 相机", "打开相\u200b机", "a" * 81,
        ):
            with self.subTest(request=request):
                self.assertFalse(ranker.eligible(request))

    def test_needs_a_clear_winner_above_the_cutoff(self):
        self.assertIsNone(ranker.select(None))
        self.assertIsNone(ranker.select(scores(WIFI=0.69)))
        self.assertIsNone(ranker.select(scores(WIFI=0.99, CAMERA=0.99)))
        self.assertIsNone(ranker.select(scores(WIFI=0.9, CAMERA=0.88)))
        self.assertEqual("WIFI", ranker.select(scores(WIFI=0.9, CAMERA=0.82)))

    def test_invalid_scores_are_errors(self):
        for invalid in ([], [1.0], scores(WIFI=float("nan")), scores(CAMERA=2.0)):
            with self.subTest(invalid=invalid), self.assertRaises(ValueError):
                ranker.select(invalid)

    def test_wrong_artifacts_fail_before_model_loading(self):
        with tempfile.TemporaryDirectory() as path:
            directory = Path(path)
            (directory / "model_qint8_arm64.onnx").write_bytes(b"wrong export")
            with self.assertRaisesRegex(ValueError, "SHA-256"):
                ranker.load_scorer(directory)

    def test_cli_reports_unsafe_predictions_without_leaking_requests(self):
        with (
            patch.object(sys, "argv", ["onnx_ranker", "--model-dir", "."]),
            patch.object(ranker, "load_scorer", return_value=lambda text: scores(MAPS=1.0)),
            patch.object(ranker, "version", return_value="test"),
            patch("sys.stdout", new=io.StringIO()) as output,
        ):
            self.assertEqual(1, ranker.main())
        report = json.loads(output.getvalue())
        self.assertEqual("dev", report["split"])
        self.assertEqual(21, report["languages"]["en"]["unsafe"])
        self.assertNotIn("Open camera", output.getvalue())


if __name__ == "__main__":
    unittest.main()
