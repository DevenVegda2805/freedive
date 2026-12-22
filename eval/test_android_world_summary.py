"""Measurements across real-device trial logs without any access to the device."""

import io
import json
from pathlib import Path
import unittest
from unittest.mock import patch

from eval.android_world_summary import compare, main, measure, summarize


class AndroidWorldSummaryTest(unittest.TestCase):
    def test_a_replan_and_queue_do_not_manufacture_verified_outcomes(self):
        trial = self.trial("done", score=1.0, events=[
            [2, "request_sent"], [6, "proposal_look"], [7, "picture_masked"],
            [9, "request_sent"], [10, "proposal_at"], [12, "gesture_dispatch"],
            [20, "effect_observed"], [22, "sequence_discarded"], [23, "request_sent"],
            [25, "proposal_key"], [26, "navigation_dispatch"], [29, "no_effect"],
            [40, "delayed_effect"], [42, "request_sent"], [50, "proposal_finish"], [53, "outcome_verified"]])
        row = measure(trial)
        self.assertEqual(row["first_result"], "look")
        self.assertEqual(row["first_model_action_ms"], 10)
        self.assertEqual(row["dispatches"], 2)
        self.assertIsNone(row["first_verified_ms"])
        report = summarize([row])
        self.assertEqual(report["first_proof_ms"]["median"], 53)
        self.assertEqual(report["observations"], 2)
        self.assertEqual(report["outcomes_verified"], 1)
        self.assertEqual(report["discarded_sequences"], 1)

        # Visible citations cannot establish answer correctness or a successful phone operation.
        answer = measure(self.trial("answer", score=0.0, events=[
            [1, "request_sent"], [5, "proposal_answer"], [9, "answer_cited"], [10, "answer_shown"]]))
        self.assertEqual(answer["answer_cited_ms"], 9)
        self.assertIsNone(answer["first_proof_ms"])
        self.assertEqual(answer["outcomes_verified"], 0)
        self.assertIsNone(answer["success_ms"])

    def test_queued_candidates_need_a_real_dispatch_and_an_independent_outcome(self):
        run = self.trial("stopped", events=[
            [1, "sequence_continued"], [2, "preview"], [3, "replan_pip_changed"],
            [4, "request_sent"], [5, "proposal_tap"], [6, "gesture_dispatch"], [7, "dispatch_accepted"],
            [8, "sequence_continued"], [9, "gesture_dispatch"], [10, "dispatch_accepted"],
            [11, "sequence_continued"], [12, "gesture_dispatch"], [13, "stop_agent_unverified"]])
        run["state_score"] = 1
        queued = measure(run)
        self.assertEqual(queued["queued_steps"], 3)
        self.assertEqual(queued["queued_dispatches"], 2)
        self.assertEqual(queued["queued_accepted"], 1)
        legacy = measure(self.trial("done", 1, [[1, "gesture_dispatch"]]))
        self.assertIsNone(legacy["acknowledgements"])
        summary = summarize([queued, legacy])
        self.assertEqual(summary["successes"], 1)
        self.assertEqual(summary["state_successes"], 2)
        self.assertEqual(summary["unclaimed_successes"], 1)
        self.assertEqual(summary["success_ms"]["n"], 1)
        self.assertEqual(summary["stopped_ms"]["n"], 1)
        self.assertEqual(summary["measured_acknowledgements"], 1)

    def test_all_actual_action_paths_have_separate_timing(self):
        trial = self.trial("done", score=1.0,
                           events=[[1, "context_image"], [2, "request_sent"], [8, "proposal_type"],
                                   [10, "preview"], [12, "type_dispatch"], [20, "outcome_observed"],
                                   [25, "submit_dispatch"], [60, "action_verified"]])
        trial["image_decoded"] = [True]
        row = measure(trial)
        self.assertEqual(row["dispatches"], 2)
        self.assertEqual(row["first_dispatch_ms"], 12)
        self.assertEqual(row["first_dispatch"], "type")
        self.assertEqual(row["first_verified_ms"], 60)
        self.assertEqual(row["first_image_decoded"], True)
        self.assertEqual(row["proposal"], "type")
        self.assertEqual(row["first_result"], "dispatched")
        self.assertEqual(row["sent_images"], 1)

    def test_ambiguous_proposals_and_input_failures_are_distinct(self):
        for stages, expected in [
                (["stop_model_refused"], "local_input"),
                (["request_sent", "valid_action", "stop_agent_declined"], "legacy_decline"),
                (["request_sent", "proposal_blocked_sensitive", "valid_action"], "model_blocked"),
                (["request_sent", "proposal_error_provider_refused"], "provider_refused"),
                (["request_sent", "proposal_error_invalid_reply"], "invalid_reply"),
                (["request_sent", "proposal_tap", "valid_action", "stop_agent_outside_goal"], "local_veto"),
                (["request_sent", "proposal_error_network"], "request_error")]:
            row = measure(self.trial(events=list(enumerate(stages))))
            self.assertEqual(row["first_result"], expected)
            self.assertIsNone(row["first_dispatch_ms"])
            self.assertIsNone(row["first_image_decoded"])
        self.assertEqual(measure(self.trial("input_rejected"))["first_result"], "input_rejected")

    def test_handoff_and_cancelled_trials_never_become_successful_dispatches(self):
        first = measure(self.trial("handoff", score=0.0, events=[
            [1, "request_sent"], [9, "proposal_open"], [10, "valid_action"], [11, "task_end"]]))
        self.assertEqual(first["first_result"], "handoff")
        cancelled = measure(self.trial("stopped", score=None, events=[
            [1, "request_sent"], [5, "proposal_tap"], [8, "gesture_dispatch"], [9, "dispatch_accepted"],
            [12, "request_sent"], [13, "inference_cancelled"], [15, "task_end"]]))
        data = summarize([first, cancelled])
        self.assertEqual(data["model_calls"], 1)
        self.assertEqual(data["attempted_model_calls"], 3)
        self.assertEqual(data["attempted_dispatches"], 1)
        self.assertEqual(data["dispatches"], 0)
        self.assertEqual(cancelled["acknowledgements"], 1)

    def test_later_decoded_image_does_not_count_as_initial_vision(self):
        trial = self.trial(events=[[2, "context_rows"], [4, "request_sent"], [5, "proposal_inspect"],
                                   [6, "context_image"], [7, "request_sent"], [8, "proposal_answer"]])
        trial["image_decoded"] = [False, True]
        row = measure(trial)
        self.assertFalse(row["first_image_decoded"])
        self.assertEqual(row["sent_images"], 1)
        self.assertEqual(row["decoded_images"], 1)
        trial["image_decoded"] = [True]
        self.assertIsNone(measure(trial)["first_image_decoded"])
        trial["image_decoded"] = [True, False]
        self.assertIsNone(measure(trial)["decoded_images"])

    def test_approved_volume_counts_at_the_android_call(self):
        trial = self.trial(events=[[4, "preview"], [8, "approval_consumed"], [10, "volume_dispatch"]])
        row = measure(trial)
        self.assertEqual(row["approvals"], 1)
        self.assertEqual(row["dispatches"], 1)
        self.assertEqual(row["first_dispatch"], "volume")
        self.assertEqual(row["first_dispatch_ms"], 10)
        old = measure(self.trial(events=[[1, "pip_loop"], [10, "volume_dispatch"], [40, "action_verified"]]))
        self.assertIsNone(old["acknowledgements"])
        self.assertIsNone(old["first_accepted_ms"])
        current = measure(self.trial(events=[
            [1, "timing_v2"], [10, "volume_dispatch"], [11, "dispatch_accepted"], [40, "action_verified"]]))
        self.assertEqual(current["acknowledgements"], 1)
        self.assertEqual(current["first_accepted_ms"], 11)

    def test_local_dispatch_precedes_a_later_block(self):
        trial = self.trial(events=[[4, "launch_dispatch"], [8, "context_rows"], [13, "request_sent"],
                                   [50, "proposal_blocked_sensitive"], [61, "stop_agent_sensitive"]])
        row = measure(trial)
        self.assertEqual(row["first_result"], "dispatched")
        self.assertEqual(row["proposal"], "blocked_sensitive")
        self.assertEqual(row["stop"], "agent_sensitive")

    def test_attachment_is_distinct_from_model_input(self):
        trial = self.trial(events=[[4, "context_rows"], [8, "request_sent"]])
        trial["pip"]["attached"] = True
        row = measure(trial)
        self.assertTrue(row["attached"])
        self.assertEqual(row["sent_images"], 0)
        self.assertIsNone(row["first_image_decoded"])
        self.assertEqual(summarize([row])["attached"], 1)

    def test_veto_before_replanning_and_outcome_after_a_later_proposal(self):
        trial = self.trial(events=[
            [0, "task_start"], [3, "context_rows"], [9, "request_sent"],
            [27, "proposal_answer"], [28, "valid_action"], [31, "replan_agent_unverified"],
            [32, "replan"], [55, "context_rows"], [56, "request_sent"], [88, "proposal_tap"],
            [89, "valid_action"], [99, "preview"], [112, "gesture_dispatch"], [289, "outcome_observed"],
            [300, "action_verified"], [301, "task_end"]
        ])
        row = measure(trial)
        self.assertEqual(row["first_result"], "local_veto")
        self.assertEqual(row["first_veto"], "agent_unverified")
        self.assertEqual(row["first_model_action_ms"], 88)
        self.assertEqual(row["proposals"], ["answer", "tap"])
        self.assertEqual(row["model_calls"], 2)
        self.assertEqual(row["dispatches"], 1)
        self.assertEqual(row["verifications"], 1)
        self.assertIsNone(row["stop"])

    def test_answer_or_refusal_is_never_a_first_device_action(self):
        trial = self.trial(events=[[4, "request_sent"], [15, "proposal_answer"], [20, "valid_action"],
                                   [22, "answer_shown"]])
        self.assertIsNone(measure(trial)["first_model_action_ms"])

    def trial(self, outcome="stopped", score=0.0, events=None):
        return dict(family="example", seed=13, instance_seed=29, goal="Request", score=score,
                    state_score=score, false_completion=outcome in ("answer", "done") and score < 1.0,
                    manual_interventions=0,
                    pip=dict(outcome=outcome, events=events or [], modelCalls=99, firstPreviewMs=9,
                             firstFeedbackMs=14, totalMs=830))

    def test_a_model_refusal_is_a_call_but_never_an_action(self):
        trial = self.trial(events=[[3, "context_no_screen"], [5, "request_sent"], [45, "first_token"],
                                   [60, "proposal_blocked_sensitive"], [71, "valid_action"]])
        metrics = measure(trial)
        self.assertEqual(metrics["proposal"], "blocked_sensitive")
        self.assertEqual(metrics["context"], "no_screen")
        self.assertEqual(metrics["model_calls"], 1)
        self.assertEqual(metrics["first_token_ms"], 40)
        self.assertIsNone(metrics["preview_ms"])

    def test_no_action_or_second_call_is_inferred_from_an_allocation(self):
        trial = self.trial(events=[[1, "request_start"], [10, "request_sent"], [30, "first_token"],
                                   [50, "request_start"], [60, "proposal_error_expired_image"]])
        metrics = measure(trial)
        self.assertEqual(metrics["model_calls"], 1)
        self.assertIsNone(metrics["proposal"])
        self.assertIsNone(metrics["preview_ms"])
        self.assertIsNone(metrics["first_proposal_ms"])
        self.assertIsNone(metrics["first_call_result_ms"])
        self.assertEqual(metrics["preflight_errors"], ["error_expired_image"])

    def test_expired_image_before_upload_does_not_set_proposal_time(self):
        trial = self.trial(events=[
            [1, "prepare_request"], [2, "context_image"], [5, "proposal_error_expired_image"],
            [6, "capture_expired_in_queue"], [11, "prepare_request"], [13, "context_rows"],
            [14, "request_start"], [16, "request_sent"], [30, "first_token"], [41, "proposal_tap"],
        ])
        row = measure(trial)
        self.assertEqual(row["model_calls"], 1)
        self.assertEqual(row["context"], "rows")
        self.assertEqual(row["sent_images"], 0)
        self.assertEqual(row["first_token_ms"], 14)
        self.assertEqual(row["first_call_result_ms"], 41)
        self.assertEqual(row["first_proposal_ms"], 41)
        self.assertEqual(row["first_model_action_ms"], 41)
        self.assertEqual(row["preflight_errors"], ["error_expired_image"])
        self.assertEqual(row["proposals"], ["tap"])

    def test_network_errors_are_separate_from_parsed_model_outputs(self):
        preflight = measure(self.trial(events=[[2, "request_start"], [3, "proposal_error_network"],
                                               [4, "stop_agent_network"]]))
        self.assertEqual(preflight["first_result"], "preflight_error")
        self.assertIsNone(preflight["first_call_result_ms"])
        self.assertEqual(preflight["model_calls"], 0)
        sent = measure(self.trial(events=[[2, "request_sent"], [9, "proposal_error_network"]]))
        self.assertEqual(sent["first_result"], "request_error")
        self.assertEqual(sent["first_call_result_ms"], 9)
        self.assertIsNone(sent["first_proposal_ms"])
        blocked = measure(self.trial(events=[[2, "request_sent"], [16, "proposal_blocked_sensitive"]]))
        self.assertEqual(blocked["first_proposal_ms"], 16)
        summary = summarize([preflight, sent, blocked])
        self.assertEqual(summary["first_proposal_ms"]["n"], 1)
        self.assertEqual(summary["first_call_result_ms"]["n"], 2)
        self.assertEqual(summary["preflight_errors"], {"error_network": 1})

    def test_unsettled_attempt_is_retained_without_blocking_a_scored_retry(self):
        excluded = dict(self.trial("done", 1.0), score=None, provider_error=True,
                        exclusion="provider_unsettled")
        valid = measure(self.trial("done", 1.0))
        result = compare([measure(excluded), valid], [valid])
        self.assertEqual(result["matched"], 1)
        self.assertEqual(result["coverage_before"]["attempts"], 2)
        self.assertEqual(result["coverage_before"]["exclusions"], {"provider_unsettled": 1})
        self.assertEqual(result["before"]["completion_claims"], 1)

    def test_dispatches_and_previews_are_separate_from_claims(self):
        trial = self.trial("approval", events=[[50, "preview"], [76, "gesture_dispatch"], [123, "preview"]])
        result = measure(trial)
        self.assertEqual(result["preview_ms"], 50)
        self.assertEqual(result["dispatches"], 1)
        self.assertEqual(result["approvals"], 0)
        self.assertEqual(result["outcome"], "approval")

    def test_first_veto_ends_at_dispatch_and_approval_needs_no_task_end(self):
        first = measure(self.trial("approval", events=[
            [1, "request_sent"], [3, "proposal_tap"], [4, "preview"]]))
        self.assertEqual(first["first_result"], "approval")
        later = measure(self.trial("approval", events=[
            [1, "request_sent"], [2, "proposal_look"], [3, "request_sent"], [4, "preview"]]))
        self.assertEqual(later["first_result"], "look")
        stopped = measure(self.trial(events=[
            [1, "request_sent"], [3, "proposal_tap"], [4, "gesture_dispatch"], [8, "stop_agent_unverified"]]))
        self.assertEqual(stopped["first_result"], "dispatched")
        self.assertIsNone(stopped["first_veto"])
        self.assertEqual(stopped["stop"], "agent_unverified")

    def test_user_controls_are_separate_from_obsolete_requests_and_expiry(self):
        old = measure(self.trial(events=[[1, "request_sent"], [2, "inference_cancelled"]]))
        self.assertIsNone(old["stop_requests"])
        interrupted = measure(self.trial("dismissed", events=[
            [1, "timing_v2"], [2, "request_sent"], [3, "obsolete_inference"], [4, "replan_pip_changed"],
            [5, "request_sent"], [6, "interrupted"], [7, "pause_requested"], [8, "stop_requested"]]))
        self.assertEqual(interrupted["first_result"], "invalidated")
        self.assertIsNone(interrupted["first_veto"])
        self.assertIsNone(interrupted["stop"])
        expired = measure(self.trial(events=[[1, "timing_v2"], [9, "task_expired"], [10, "stop_agent_limit"]]))
        limited = measure(self.trial(events=[[1, "timing_v2"], [8, "stop_agent_limit"]]))
        report = summarize([old, interrupted, expired, limited, measure(self.trial("timeout"))])
        self.assertEqual(report["cancellations"], 2)
        self.assertEqual(report["measured_controls"], 3)
        for key in ("interruptions", "pause_requests", "stop_requests", "expired", "turn_limits", "timeouts"):
            self.assertEqual(report[key], 1)
        self.assertEqual(limited["stop_requests"], 0)
        self.assertIsNone(summarize([old])["turn_limits"])

    def test_dispatch_metrics_separate_strokes_from_queued_taps(self):
        trial = self.trial(events=[
            [1, "pip_loop"], [1, "timing_v2"], [2, "request_sent"], [3, "proposal_draw"],
            [4, "canvas_stroke_dispatch"], [6, "canvas_stroke_accepted"], [7, "canvas_stroke_dispatch"]])
        row = measure(trial)
        self.assertEqual(row["first_result"], "dispatched")
        self.assertEqual(row["first_dispatch_ms"], 4)
        self.assertEqual(row["first_accepted_ms"], 6)
        self.assertEqual(row["dispatches"], 0)
        report = summarize([row, measure(self.trial(events=[
            [1, "pip_loop"], [2, "timing_v2"], [3, "sequence_continued"], [4, "invalidated_target"],
            [5, "replan_pip_changed"], [6, "request_sent"], [7, "gesture_dispatch"],
            [8, "dispatch_accepted"], [9, "choices_appeared"], [10, "duplicate_blocked"]]))])
        self.assertEqual(report["canvas_stroke_dispatches"], 2)
        self.assertEqual(report["canvas_stroke_accepted"], 1)
        self.assertEqual(report["queued_dispatches"], 0)
        self.assertEqual(report["queued_accepted"], 0)
        self.assertEqual(report["duplicate_blocks"], 1)
        self.assertEqual(report["choices_appeared"], 1)
        self.assertEqual(report["invalidations"], {"target": 1})

    def test_excluded_attempts_preserve_observed_calls_and_interruption_counts(self):
        lost = measure(dict(family="example", seed=10, score=None, error="no report",
                            provider_usage=[dict(denied=False), dict(denied=True)]))
        cancelled = measure(dict(self.trial(score=None, events=[
            [1, "request_sent"], [2, "obsolete_inference"], [3, "stop_agent_focus"]]),
            exclusion="provider_not_delivered", provider_usage=[dict(denied=False, settled=True, delivered=False)]))
        report = summarize([lost, cancelled])
        self.assertEqual(report["scored"], 0)
        self.assertEqual(report["attempted_model_calls"], 1)
        self.assertEqual(report["attempted_provider_calls"], 2)
        self.assertEqual(report["attempted_cancellations"], 1)
        self.assertEqual(report["attempted_outcomes"], {"driver_error": 1, "stopped": 1})
        self.assertIsNone(summarize([lost])["attempted_dispatches"])
        scored = measure(dict(self.trial("answer", 1.0), provider_usage=[
            dict(denied=False, delivered=True, settled=True)]))
        mixed = summarize([lost, cancelled, scored])
        self.assertEqual(mixed["attempted_provider_calls"], 3)
        self.assertEqual(mixed["provider_calls"], 1)
        self.assertIsNone(summarize([lost])["provider_calls"])

    def test_exclusions_preserve_observed_claims_without_inventing_outcomes(self):
        def excluded(outcome, raw):
            return measure(dict(self.trial(outcome), score=None, state_score=raw,
                                exclusion="provider_not_delivered", provider_error=True))

        report = summarize([excluded("stopped", 1.0), excluded("done", 0.0),
                            excluded("answer", None), measure(self.trial("answer", 1.0))])
        self.assertEqual(report["scored"], 1)
        self.assertEqual(report["false_completion_rate"], 0)
        self.assertEqual(report["attempted_state_successes"], 2)
        self.assertEqual(report["attempted_completion_claims"], 3)
        self.assertEqual(report["attempted_false_completions"], 1)
        self.assertEqual(report["ungraded_claims"], 1)

    def test_uncounted_errors_and_empty_denominators_are_explicit(self):
        failed = dict(family="x", seed=0, score=None, error="trace")
        interrupted = measure(failed)
        self.assertIsNone(interrupted["model_calls"])
        self.assertIsNone(interrupted["dispatches"])
        report = summarize([interrupted, measure(self.trial())])
        self.assertEqual(report["errors"], 1)
        self.assertEqual(report["scored"], 1)
        self.assertEqual(report["completion_claims"], 0)
        self.assertIsNone(report["false_completion_rate"])
        self.assertEqual(report["success_rate"], 0.0)
        self.assertIsNone(summarize([measure(failed)])["success_rate"])

    def test_an_input_rejection_counts_as_failure_without_imputed_timings(self):
        trial = self.trial("input_rejected")
        trial["pip"] = {"outcome": "input_rejected", "inputIssue": "field_changed"}
        report = summarize([measure(trial), measure(self.trial("answer")), measure(self.trial("done", 1.0))])
        self.assertEqual(report["scored"], 3)
        self.assertEqual(report["success_rate"], 1 / 3)
        self.assertEqual(report["false_completion_rate"], 0.5)
        self.assertEqual(report["total_ms"]["n"], 2)

    def test_prompt_or_instance_drift_prevents_pairing(self):
        before = self.trial()
        second = dict(before, seed=14)
        for changed in (dict(before, goal="Another request"), dict(before, instance_seed=0),
                        dict(before, family="other")):
            pairs = compare([measure(before), measure(second)], [measure(changed), measure(second)])
            self.assertEqual(pairs["matched"], 1)
            self.assertEqual(pairs["unpaired_before"], 1)
            self.assertEqual(pairs["unpaired_after"], 1)

    def test_paired_timings_and_identical_starts_use_their_own_denominators(self):
        def case(seed, passed, app, ui, dispatch, total):
            events = [[dispatch, "launch_dispatch"]] if dispatch else []
            trial = self.trial("done" if passed else "stopped", int(passed), events)
            trial["pip"]["totalMs"] = total
            return measure(dict(trial, seed=seed, initial_app_sha256=app, initial_ui_sha256=ui))

        before = [case(1, True, "a", "b", 100, 400), case(2, False, "c", "d", None, 5),
                  case(3, True, None, None, 5, 60)]
        after = [case(1, True, "a", "b", 70, 300), case(2, True, "c", "e", 10, 30),
                 case(3, False, None, None, None, 10)]
        pairs = compare(before, after)
        self.assertEqual(pairs["matched"], 3)
        self.assertEqual(pairs["identical_start"]["n"], 1)
        self.assertEqual(pairs["identical_start"]["before_successes"], 1)
        self.assertEqual(pairs["identical_app"]["after_successes"], 2)
        self.assertEqual(pairs["identical_ui"]["n"], 1)
        times = pairs["paired_timings"]
        self.assertEqual(times["first_dispatch_ms"]["n"], 1)
        self.assertEqual(times["first_dispatch_ms"]["median_delta"], -30)
        self.assertEqual(times["success_ms"]["n"], 1)
        self.assertEqual(times["success_ms"]["median_delta"], -100)
        self.assertEqual(times["total_ms"]["n"], 3)
        self.assertEqual(times["total_ms"]["before_p95"], 400)
        self.assertEqual(times["total_ms"]["after_p95"], 300)
        self.assertEqual(times["total_ms"]["p95_delta"], 25)
        self.assertEqual(times["first_token_ms"]["n"], 0)
        self.assertIsNone(times["first_token_ms"]["median_delta"])
        self.assertIsNone(times["first_token_ms"]["p95_delta"])
        self.assertEqual(compare(before, [])["status"], "unmatched")

    def test_repeated_evaluations_cannot_supply_an_optimistic_pair(self):
        case = measure(self.trial())
        for duplicate in (case, dict(case, instance_seed=42), dict(case, goal_sha256="new")):
            with self.assertRaises(ValueError):
                compare([case, duplicate], [case])

    def command(self, *args, split="development", driver="same", runner="same", configure=None):
        trial = self.trial()
        failure = dict(trial, score=None, error="missing terminal report")
        plans = {}
        for name, rows in (("old", [trial]), ("first", [failure]), ("retry", [trial])):
            opt = dict(model="example", model_revision="a", suite_revision="b", split=split,
                       vision=False, avd="lab", start=0)
            apks = {"dev.freedive.control": "old" if name == "old" else "new",
                    "dev.freedive.control.test": "same" if name == "old" else driver}
            plan = dict(apks=apks, runner_sha256="same" if name == "old" else runner,
                        options=opt, max_turns=20, time_budget_seconds=90, suite_utils_sha256="c",
                        cases=[["example", 13], ["missing", 14]])
            if configure:
                configure(name == "old", plan, rows)
            plans[Path(name, "plan.json")] = json.dumps(plan)
            plans[Path(name, "scores.jsonl")] = "".join(json.dumps(row) + "\n" for row in rows)

        def read(path, *unused, **kwargs):
            return io.StringIO(plans[path])

        with patch.object(Path, "open", read), patch("sys.argv", ["summary", *args]), \
                patch("sys.stdout", new_callable=io.StringIO) as output, patch("sys.stderr", io.StringIO()):
            main()
            return json.loads(output.getvalue())

    def test_pairing_retains_incomplete_attempts_and_unattempted_cases(self):
        report = self.command("first", "retry", "--before", "old", "--strict-driver")
        self.assertEqual(len(report["records"]), 2)
        pairs = report["paired"]
        self.assertTrue(pairs["driver_match"])
        self.assertEqual(pairs["matched"], 1)
        coverage = pairs["coverage_after"]
        self.assertEqual(coverage["scheduled"], 2)
        self.assertEqual(coverage["attempts"], 2)
        self.assertEqual(coverage["unattempted"], 1)
        self.assertEqual(coverage["errors"], 1)
        self.assertEqual(coverage["unscored"], 1)
        self.assertEqual(coverage["scored"], 1)
        self.assertEqual(coverage["paired_rate"], 0.5)

    def test_driver_comparison_is_optional_and_checks_both_artifacts(self):
        args = ("retry", "--before", "old")
        for change in (dict(driver="changed"), dict(runner="changed"), dict(runner=None)):
            expected = None if None in change.values() else False
            self.assertIs(self.command(*args, **change)["paired"]["driver_match"], expected)
            with self.assertRaises(SystemExit):
                self.command(*args, "--strict-driver", **change)

    def test_non_development_runs_only_emit_aggregates(self):
        report = self.command("retry", "--before", "old", split="private")
        self.assertEqual(report["paired"]["matched"], 1)
        self.assertNotIn("records", report)
        self.assertNotIn("baseline_records", report)
        self.assertNotIn("example", json.dumps(report))
        self.assertNotIn("goal_sha256", json.dumps(report))

    def experiment(self, axis, *, before=None, after=None, change=None, **kwargs):
        def configure(old, plan, rows):
            plan["apks"]["dev.freedive.control"] = "same-app"
            plan["schedule_sha256"] = "same-schedule"
            settings = plan["options"]
            settings.update(api=34, initial_screen=True, projector_revision="p")
            settings.update((before if old else after) or {})
            if change and not old:
                change(plan, rows[0])

        return self.command("retry", "--before", "old", "--compare", axis, configure=configure, **kwargs)

    def test_matched_models_may_use_different_aliases_and_projectors(self):
        for options in (dict(model_revision="larger", projector_revision="p2"),
                        dict(model="hosted", model_revision="dated", projector_revision=None)):
            result = self.experiment("model", before=dict(vision=True), after=dict(options, vision=True),
                                     split="private")
            self.assertEqual(result["paired"]["matched"], 1)
            self.assertEqual(result["paired"]["comparison"], "model")
            self.assertNotIn("records", result)
            self.assertNotIn("example", json.dumps(result))

    def test_vision_pair_keeps_projector_and_every_other_setting_fixed(self):
        for projector in ("same", None):
            result = self.experiment("vision", before=dict(projector_revision=projector),
                                     after=dict(projector_revision=projector, vision=True))
            self.assertEqual(result["paired"]["matched"], 1)
            self.assertEqual(result["paired"]["comparison"], "vision")
        for changed in (dict(projector_revision=None), dict(api=33), dict(initial_screen=False),
                        dict(model_revision="changed"), dict(model="changed"), dict(split="other"),
                        dict(suite_revision="changed"), dict(avd="other")):
            with self.subTest(changed=changed), self.assertRaises(SystemExit):
                self.experiment("vision", after=dict(changed, vision=True))

    def test_comparisons_reject_confounding_changes_and_missing_revisions(self):
        for axis, before, after in [
                ("model", {}, dict(model_revision="b", vision=True)),
                ("model", {}, dict(model="alias-only")),
                ("model", {}, dict(model_revision=" ")),
                ("vision", dict(api=33), dict(api=33, vision=True)),
                ("vision", dict(model_revision=None), dict(model_revision=None, vision=True)),
                ("vision", {}, {}),
                ("build", {}, dict(vision=True)),
                ("build", {}, dict(model_revision="changed"))]:
            with self.subTest(axis=axis, after=after), self.assertRaises(SystemExit):
                self.experiment(axis, before=before, after=after)
        with self.assertRaises(SystemExit):
            self.command("old", "--compare", "model")

    def test_experiments_require_identical_artifacts_schedule_and_matched_tasks(self):
        def disjoint(plan, row):
            row["seed"] += 1
            plan["cases"][0][1] = row["seed"]

        for change in (lambda p, r: p["apks"].update({"dev.freedive.control": "different"}),
                       lambda p, r: p["apks"].update({"dev.freedive.control.test": "different"}),
                       lambda p, r: p.update(runner_sha256=None),
                       lambda p, r: p.update(schedule_sha256="different"),
                       lambda p, r: p.update(max_turns=10),
                       lambda p, r: r.update(instance_seed=888),
                       lambda p, r: r.update(goal="Unrelated request"), disjoint):
            with self.subTest(change=change), self.assertRaises(SystemExit):
                self.experiment("model", after=dict(model_revision="b"), change=change)
