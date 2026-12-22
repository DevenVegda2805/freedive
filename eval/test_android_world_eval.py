"""Exercise the runner with synthetic tasks, a fake environment and no device."""
import contextlib
import io
import json
import stat
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path
from types import SimpleNamespace
from unittest.mock import Mock, patch

if __package__:
    from . import android_world_eval as runner
else:
    import android_world_eval as runner


class EvaluationTest(unittest.TestCase):
    def test_requires_the_selected_disposable_image(self):
        args = SimpleNamespace(serial="emulator-1234", avd="example", api=34)
        with (patch.dict(runner.os.environ, {"ANDROID_SERIAL": args.serial}),
              patch.object(runner, "shell", side_effect=["example", "1", "33"]),
              self.assertRaises(RuntimeError)):
            runner.check_lab(args)
        with (patch.dict(runner.os.environ, {"ANDROID_SERIAL": args.serial}),
              patch.object(runner, "shell", side_effect=["example", "1", "34",
                           "package:app", "123 app", "package:test", "456 test"]),
              patch.object(runner, "check_listeners") as guard):
            self.assertEqual(set(runner.check_lab(args).values()), {"123", "456"})
            guard.assert_called_once_with(args)

    def test_only_successful_complete_image_batches_prove_decoding(self):
        lines = ["task 45 | processing task, is_child = 0",
                 "task 45 | encoding mtmd batch from idx = 0, n_chunks = 1",
                 "decoding image batch 1/2, n_tokens_batch = 256", "image decoded (batch 1/2) in 0.5 ms",
                 "decoding image batch 2/2, n_tokens_batch = 80", "image decoded (batch 2/2) in 0.7 ms",
                 "task 45 | stop processing: n_tokens = 809, truncated = 0"]
        self.assertEqual(runner.image_receipts(lines), [True])
        self.assertEqual(runner.image_receipts(lines[:-2] + lines[-1:]), [False])
        self.assertEqual(runner.image_receipts(lines[:-1]), [])
        self.assertEqual(runner.image_receipts(lines[:1] + lines[-1:] + lines), [False, True])
        self.assertEqual(runner.image_receipts(lines[:-1] + [lines[-1][:-1] + "1"]), [False])
        self.assertEqual(runner.image_receipts(lines[:-1] + [lines[-1].replace("45", "89")]), [False])
        self.assertEqual(runner.image_receipts(lines[:2] + ["failed to encode mtmd batch"] + lines[2:]), [False])
        self.assertEqual(runner.image_receipts(lines[:2] + lines[4:]), [False])
        self.assertEqual(runner.image_receipts(lines[:2] + lines[3:]), [False])

    def test_console_and_grpc_must_belong_to_the_same_local_emulator(self):
        args = SimpleNamespace(serial="emulator-1234", grpc=8123)
        console = "p55\nf10\nn127.0.0.1:1234\nf11\nn[::1]:1234\n"
        with patch.object(subprocess, "check_output", return_value=console + "f12\nn127.0.0.1:8123\n"):
            runner.check_listeners(args)
        for suffix in ("", "p60\nf12\nn127.0.0.1:8123\n", "f12\nn*:8123\n",
                       "f12\nn127.0.0.1:8123\nf13\nn*:8123\n"):
            with patch.object(subprocess, "check_output", return_value=console + suffix), self.assertRaises(RuntimeError):
                runner.check_listeners(args)

    def test_unrelated_services_cannot_be_changed_during_setup_or_cleanup(self):
        self.shell.return_value = "another.service/app"
        with self.assertRaises(SystemExit):
            self.run_lab()
        self.env.reset.assert_not_called()
        self.assertFalse(any("put" in call.args for call in self.shell.call_args_list))
        with patch.object(runner, "shell", self.shell), self.assertRaises(RuntimeError):
            runner.restore_services(Mock())
        self.assertFalse(any("put" in call.args for call in self.shell.call_args_list))

    def test_teardown_only_removes_pip(self):
        self.shell.return_value = runner.ACTIVE
        with patch.object(runner, "shell", self.shell):
            runner.restore_services("device")
        self.shell.assert_called_with("device", "settings", "put", "secure", runner.SERVICES, runner.FORWARDER)

    def test_android_can_abbreviate_the_same_forwarder(self):
        short = runner.PEER + "/.AccessibilityForwarder"
        with patch.object(runner, "shell", self.shell):
            self.shell.return_value = short
            self.assertEqual(runner.accessibility_services("device"), runner.FORWARDER)
            self.shell.return_value = short + ":someone.else/service"
            with self.assertRaises(RuntimeError):
                runner.restore_services("device")
        self.assertFalse(any("put" in call.args for call in self.shell.call_args_list))

    def test_only_complete_episodes_can_earn_credit(self):
        for state in ("done", "answer", "approval", "timeout", "stopped", "input_rejected", "handoff", "dismissed"):
            record = dict(pip={"outcome": state}, state_score=1.0)
            runner.grade(record)
            self.assertEqual(record["score"], float(state in {"done", "answer"}))
        failed = dict(pip={"outcome": "done"}, state_score=1.0, error="setup")
        runner.grade(failed)
        self.assertNotIn("score", failed)

    def test_a_model_answer_cannot_supply_a_missing_runner_footer(self):
        report = json.dumps({"outcome": "answer", "answer": "OK (1 test)"})
        with self.assertRaises(RuntimeError):
            runner.parse_report("INSTRUMENTATION_STATUS: freedive_eval=" + report)

    def test_incompatible_driver_or_missing_answer_is_not_a_scored_failure(self):
        for record in ({"outcome": "unclassified"}, {"outcome": "answer"},
                       {"outcome": "answer", "answer": " "}, {"outcome": "answer", "answer": 7}):
            with self.assertRaises(RuntimeError):
                runner.parse_report("INSTRUMENTATION_STATUS: freedive_eval=" + json.dumps(record) + "\nOK (1 test)")

    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.folder = Path(tmp.name) / "private"
        self.env = Mock()
        self.env.reset.return_value.ui_elements = []
        self.env.reset.return_value.forest = None
        self.task = Mock(goal="Synthetic private instruction", params={"seed": 71}, initialized=True)
        self.task.is_successful.return_value = 1.0
        self.catalog = {f"sample-{i}": SimpleNamespace(app_names=[app])
                        for i, app in enumerate(("contacts", "oak", "elm", "fir", "ash"))}
        self.process = Mock()
        self.process.poll.return_value = self.process.wait.return_value = 0
        self.report = {"outcome": "timeout"}
        self.device = Mock(return_value=b"")
        self.shell = Mock(return_value=runner.FORWARDER)
        self.output = io.StringIO()

    def run_lab(self, gate=None):
        def create_suite(catalog, seed, env):
            print("Private diagnostic", file=sys.stderr)
            return {name: [self.task] for name in catalog}

        def launch(command, stdout, stderr):
            stdout.write(b"INSTRUMENTATION_STATUS: pip_ready=0123456789abcdef\n")
            stdout.write(f"INSTRUMENTATION_STATUS: freedive_eval={json.dumps(self.report)}\nOK (1 test)\n".encode())
            return self.process

        registry = Mock()
        registry.TaskRegistry.return_value.get_registry.return_value = self.catalog
        modules = {
            "android_world": SimpleNamespace(registry=registry, suite_utils=SimpleNamespace(
                create_suite=create_suite, __file__=__file__)),
            "android_world.env": SimpleNamespace(env_launcher=SimpleNamespace(load_and_setup_env=lambda **kw: self.env),
                                                 json_action=SimpleNamespace(ANSWER="answer", JSONAction=dict)),
            "numpy": Mock(),
        }
        argv = ["runner", "--out", str(self.folder), "--adb", "/mock/adb", "--serial", "emulator-1234",
                "--avd", "mock", "--grpc", "8000", "--model", "mock", "--port", "8123",
                "--split", "heldout", "--count", "2", "--start", "1", "--limit", "1"]
        with (patch.dict(sys.modules, modules), patch.object(sys, "argv", argv),
              patch.object(runner, "device", self.device), patch.object(runner, "shell", self.shell),
              patch.object(runner, "check_lab", return_value={"mock": "abc"}),
              patch.object(runner.secrets, "token_hex", return_value="0123456789abcdef"),
              patch.object(runner.subprocess, "Popen", side_effect=launch),
              contextlib.redirect_stdout(self.output), contextlib.redirect_stderr(self.output)):
            runner.main(gate=gate)

    def test_host_only_receives_the_goal_while_pip_runs(self):
        gate = Mock(events=[])
        def observe(*args, **kwargs):
            gate.authorize.assert_called_once_with(self.task.goal)
            gate.revoke.assert_not_called()
            gate.events.append(dict(settled=True, delivered=True, had_image=False))
            return 0
        self.process.wait.side_effect = observe
        self.run_lab(gate)
        gate.revoke.assert_called_once_with()
        record = json.loads((self.folder / "scores.jsonl").read_text())
        self.assertEqual(record["provider_usage"], gate.events)

    def provider_trial(self, *events, interrupted=False):
        gate = Mock(events=[])
        gate.revoke.side_effect = lambda: gate.events.extend(events)
        if interrupted:
            with self.assertRaises(SystemExit):
                self.run_lab(gate)
        else:
            self.run_lab(gate)
        record = json.loads((self.folder / "scores.jsonl").read_text())
        self.assertEqual(record["provider_usage"], list(events))
        self.assertEqual(record["pip"], self.report)
        self.assertEqual(record["state_score"], 1.0)
        self.task.tear_down.assert_called_once_with(self.env)
        return record

    def test_undelivered_response_preserves_state_and_attempt_without_counting_a_failure(self):
        self.report = {"outcome": "stopped"}
        record = self.provider_trial(dict(settled=True, delivered=True),
                                     dict(settled=True, delivered=False), interrupted=True)
        self.assertIsNone(record["score"])
        self.assertTrue(record["provider_error"])
        self.assertEqual(record["exclusion"], "provider_not_delivered")
        self.assertNotIn("false_completion", record)

    def test_unsettled_response_cannot_earn_credit_for_a_claim(self):
        self.report = {"outcome": "done"}
        record = self.provider_trial(dict(settled=False, delivered=True), interrupted=True)
        self.assertIsNone(record["score"])
        self.assertEqual(record["exclusion"], "provider_unsettled")
        self.assertNotIn("false_completion", record)

    def test_delivered_refusal_is_a_scored_failure(self):
        self.report = {"outcome": "stopped", "events": [[4, "request_sent"], [14, "proposal_error_provider_refused"]]}
        record = self.provider_trial(dict(settled=True, delivered=True))
        self.assertEqual(record["score"], 0.0)
        self.assertFalse(record["false_completion"])
        self.assertNotIn("exclusion", record)

    def test_cleanup_failure_after_grading_keeps_the_original_score(self):
        self.task.tear_down.side_effect = RuntimeError("cleanup failed")
        self.report = {"outcome": "done"}
        record = self.provider_trial(dict(settled=True, delivered=True), interrupted=True)
        self.assertEqual(record["score"], 1.0)
        self.assertIn("cleanup_error", record)
        self.assertNotIn("exclusion", record)

    def test_setup_error_does_not_claim_provider_exclusion_or_state_score(self):
        self.task.initialize_task.side_effect = RuntimeError("setup failed")
        gate = Mock(events=[])
        with self.assertRaises(SystemExit):
            self.run_lab(gate)
        gate.authorize.assert_not_called()
        self.task.is_successful.assert_not_called()
        record = json.loads((self.folder / "scores.jsonl").read_text())
        self.assertIn("error", record)
        self.assertNotIn("exclusion", record)
        self.assertNotIn("state_score", record)
        self.assertIsNone(record["score"])

    def test_no_approval_or_task_initialization_after_budget_limit(self):
        gate = Mock(events=[])
        gate.can_start.return_value = False
        self.run_lab(gate)
        gate.authorize.assert_not_called()
        self.task.initialize_task.assert_not_called()
        self.assertEqual((self.folder / "scores.jsonl").read_text(), "")

    def test_visible_app_changes_are_separate_from_status_bar_changes(self):
        def window(kind):
            bounds = SimpleNamespace(left=0, top=40, right=100, bottom=60)
            row = SimpleNamespace(package_name="app", class_name="Button", text="One", content_description="",
                                  hint_text="", is_visible_to_user=True, is_checked=False, is_selected=False,
                                  is_enabled=True, is_editable=False, is_scrollable=False, is_focused=True,
                                  is_checkable=False, is_clickable=True, is_long_clickable=False,
                                  bounds_in_screen=bounds, view_id_resource_name="button")
            return SimpleNamespace(display_id=0, is_active=kind == 1, is_focused=kind == 1,
                                   window_type=kind, is_in_picture_in_picture_mode=False,
                                   tree=SimpleNamespace(nodes=[row]))
        app, system = window(1), window(3)
        state = SimpleNamespace(forest=SimpleNamespace(windows=[app, system]))
        original = runner.application_digest(state)
        self.assertIsNotNone(original)
        system.tree.nodes[0].text = "Two"
        self.assertEqual(original, runner.application_digest(state))
        app.tree.nodes[0].text = "Two"
        self.assertNotEqual(original, runner.application_digest(state))
        system.is_focused = True
        self.assertIsNone(runner.application_digest(state))

    def test_private_schedule_and_independent_score(self):
        self.env.reset.return_value.ui_elements = [
            SimpleNamespace(text="Private detail", package_name="example", is_visible=True),
        ]
        self.run_lab()
        self.assertNotIn("Private diagnostic", self.output.getvalue())
        self.assertNotIn("sample-", self.output.getvalue())
        self.assertEqual(stat.S_IMODE(self.folder.stat().st_mode), 0o700)
        plan = json.loads((self.folder / "plan.json").read_text())
        self.assertEqual(plan["cases"], [list(runner.manifest(self.catalog, "heldout", 2)[1])])
        self.assertEqual(plan["time_budget_seconds"], 90)
        record = json.loads((self.folder / "scores.jsonl").read_text())
        self.assertEqual((record["state_score"], record["score"]), (1.0, 0.0))
        self.assertRegex(record["initial_ui_sha256"], "^[a-f0-9]{64}$")
        self.assertNotIn("Private detail", json.dumps(record))
        self.assertNotIn("Private detail", str(self.shell.call_args_list))
        self.env.execute_action.assert_not_called()
        self.task.tear_down.assert_called_once_with(self.env)

    def test_initial_context_is_only_a_visible_ui_fingerprint(self):
        visible = SimpleNamespace(package_name="app", text="A", is_visible=True)
        hidden = SimpleNamespace(package_name="app", text="B", is_visible=False)
        state = SimpleNamespace(ui_elements=[visible, hidden])
        before = runner.initial_ui_digest(state)
        hidden.text = "C"
        self.assertEqual(before, runner.initial_ui_digest(state))
        visible.text = "Other"
        self.assertNotEqual(before, runner.initial_ui_digest(state))
        visible.is_visible = False
        self.assertIsNone(runner.initial_ui_digest(state))

    def test_input_rejection_does_not_require_a_screenshot(self):
        self.report = {"outcome": "input_rejected"}
        self.run_lab()
        self.assertFalse(any("exec-out" in item.args for item in self.device.call_args_list))
        self.assertEqual(json.loads((self.folder / "scores.jsonl").read_text())["score"], 0.0)

    def test_a_missing_screenshot_does_not_discard_the_independent_score(self):
        def missing(*args, **kwargs):
            if "exec-out" in args:
                self.task.is_successful.assert_called_once_with(self.env)
                raise subprocess.CalledProcessError(1, ["cat"])
            return b""

        self.report = {"outcome": "done"}
        self.device.side_effect = missing
        self.run_lab()
        record = json.loads((self.folder / "scores.jsonl").read_text())
        self.assertTrue(record["missing_screenshot"])
        self.assertEqual(record["score"], 1)

    def test_answer_goes_to_the_evaluator_without_local_matching(self):
        self.report = {"outcome": "answer", "answer": "pine"}
        self.task.is_successful.return_value = 0.0
        self.run_lab()
        self.env.execute_action.assert_called_once_with({"action_type": "answer", "text": "pine"})
        self.task.is_successful.assert_called_once_with(self.env)
        record = json.loads((self.folder / "scores.jsonl").read_text())
        self.assertEqual(record["score"], 0.0)
        self.assertTrue(record["false_completion"])

    def test_clarification_is_not_an_answer(self):
        self.report = {"outcome": "clarification", "answer": "Which region?"}
        self.run_lab()
        self.env.execute_action.assert_not_called()
        record = json.loads((self.folder / "scores.jsonl").read_text())
        self.assertEqual((record["state_score"], record["score"]), (1.0, 0.0))
        self.assertFalse(record["false_completion"])

    def test_draft_cannot_claim_incidental_success(self):
        self.report = {"outcome": "draft", "answer": "I can meet at noon."}
        self.run_lab()
        self.env.execute_action.assert_not_called()
        record = json.loads((self.folder / "scores.jsonl").read_text())
        self.assertEqual((record["state_score"], record["score"]), (1.0, 0.0))
        self.assertFalse(record["false_completion"])

    def test_cleanup_on_timeout(self):
        self.process.poll.return_value = None
        self.process.wait.side_effect = [subprocess.TimeoutExpired("mock", 125), 0]
        gate = Mock(events=[])
        with self.assertRaises((RuntimeError, SystemExit)):
            self.run_lab(gate)
        gate.revoke.assert_called_once_with()
        self.process.kill.assert_called_once()
        self.task.tear_down.assert_called_once_with(self.env)
        self.env.close.assert_called_once()
        operations = [item.args[1:] for item in self.shell.call_args_list]
        self.assertFalse(any("put" in op for op in operations))
        self.assertTrue(any("cache/goal-0123456789abcdef" in op and "cache/terminal-0123456789abcdef.png" in op
                            for op in operations))
        self.assertIn(("reverse", "--remove", "tcp:8123"), [item.args[1:] for item in self.device.call_args_list])
        self.assertIsNone(json.loads((self.folder / "scores.jsonl").read_text())["score"])

    def test_no_teardown_of_someone_elses_route(self):
        self.device.side_effect = subprocess.CalledProcessError(1, "busy")
        with self.assertRaises((RuntimeError, SystemExit)):
            self.run_lab()
        self.assertEqual(self.device.call_count, 1)
        self.assertEqual(self.device.call_args.args[1:], ("reverse", "--no-rebind", "tcp:8123", "tcp:8123"))


if __name__ == "__main__":
    unittest.main()
