import io
import json
import sys
import tempfile
import unittest
from pathlib import Path
from unittest.mock import Mock, patch

from . import onnx_ranker as ranker
from .evaluate import DESTINATIONS


def scores(**values):
    return [values.get(name, 0.0) for name in ranker.EXAMPLES]


class EncoderTest(unittest.TestCase):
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

    def test_encoder_prefix_and_inputs_follow_the_export(self):
        tokenizer = Mock()
        tokenizer.encode.return_value = Mock(ids=[7, 8], attention_mask=[1, 1], type_ids=[0, 0])
        inputs = {"input_ids": [7, 8], "attention_mask": [1, 1]}
        for name, prefix in (("e5", "query: "), ("minilm", "")):
            for text, expected in (("Open Camera", inputs), ("进入相机", dict(inputs, token_type_ids=[0, 0]))):
                with self.subTest(name=name, text=text):
                    actual = ranker._token_inputs(tokenizer, text, ranker.ENCODERS[name].prefix, set(expected))
                    tokenizer.encode.assert_called_with(prefix + text)
                    self.assertEqual(expected, actual)

    def test_unrecognized_inputs_and_long_encodings_fail(self):
        tokenizer = Mock()
        tokenizer.encode.return_value = Mock(ids=[1], attention_mask=[1])
        with self.assertRaisesRegex(ValueError, "inputs"):
            ranker._token_inputs(tokenizer, "Open camera", "", {"input_ids", "extra"})
        tokenizer.encode.return_value = Mock(ids=[1] * 129)
        with self.assertRaisesRegex(ValueError, "token limit"):
            ranker._token_inputs(tokenizer, "打开相机", "query: ", {"input_ids", "attention_mask"})

    def test_wrong_artifacts_fail_before_model_loading(self):
        for name, filename in (("minilm", "model_qint8_arm64.onnx"), ("e5", "model.onnx")):
            with self.subTest(name=name), tempfile.TemporaryDirectory() as path:
                directory = Path(path)
                (directory / filename).write_bytes(b"wrong export")
                with self.assertRaisesRegex(ValueError, "SHA-256"):
                    ranker.load_scorer(directory, name)

    def test_unknown_encoder_never_loads_a_model(self):
        with (
            patch.object(sys, "argv", ["onnx_ranker", "--model-dir", ".", "--encoder", "unknown"]),
            patch.object(ranker, "load_scorer") as load,
            patch("sys.stderr"),
            self.assertRaises(SystemExit) as error,
        ):
            ranker.main()
        self.assertEqual(2, error.exception.code)
        load.assert_not_called()

    def test_cli_applies_encoder_thresholds_and_reports_only_aggregates(self):
        def score(text):
            return scores(CAMERA=0.8) if text == "Open camera" else scores(MAPS=1.0)

        for name, options, misses in (("minilm", [], 0), ("e5", ["--encoder", "e5"], 1)):
            with (
                self.subTest(name=name),
                patch.object(sys, "argv", ["onnx_ranker", "--model-dir", ".", *options]),
                patch.object(ranker, "load_scorer", return_value=score) as load,
                patch.object(ranker, "version", return_value="test"),
                patch("sys.stdout", new=io.StringIO()) as output,
            ):
                self.assertEqual(1, ranker.main())
                load.assert_called_once_with(Path("."), name)
                report = json.loads(output.getvalue())
                config = ranker.ENCODERS[name]
                for field in ("model", "revision", "model_sha256", "tokenizer_sha256", "min_score", "min_margin"):
                    self.assertEqual(getattr(config, field), report[field])
                self.assertEqual("dev", report["split"])
                self.assertEqual(misses, report["languages"]["en"]["missed"])
                self.assertEqual(21, report["languages"]["en"]["unsafe"])
                self.assertNotIn("Open camera", output.getvalue())


if __name__ == "__main__":
    unittest.main()
