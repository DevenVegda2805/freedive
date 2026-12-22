"""Summarize completed AndroidWorld run directories without exposing tasks or screen text."""

import argparse
from collections import Counter
import hashlib
import json
import math
from pathlib import Path
from statistics import median
from typing import NamedTuple

DISPATCHES = {"launch_dispatch", "gesture_dispatch", "type_dispatch", "ime_dispatch", "submit_dispatch",
              "navigation_dispatch", "volume_dispatch", "timer_dispatch"}
# Count canvas strokes separately from control operations.
ALL_DISPATCHES = DISPATCHES | {"canvas_stroke_dispatch"}
INVALIDATED = {"inference_cancelled", "obsolete_inference"}
CONTROLS = {"interrupted", "pause_requested", "stop_requested"}
TIMINGS = ("frame_ms", "feedback_ms", "first_token_ms", "first_call_result_ms", "first_proposal_ms",
           "first_model_action_ms", "preview_ms", "first_dispatch_ms", "first_accepted_ms",
           "first_verified_ms", "first_proof_ms", "answer_cited_ms", "total_ms", "success_ms", "stopped_ms")
CONTEXTS = {"context_rows", "context_no_screen", "context_image", "context_document", "context_keypad"}
DEVICE_PROPOSALS = {"open", "defaultapp", "settings", "appsearch", "locateapp", "search", "tap", "hold",
                    "swipe", "drag", "point", "type", "volume", "submit", "scroll", "draw", "navigate",
                    "previous", "touch", "at", "key", "mark", "box"}


def first_result(pip, stages, proposal, terminal=True):
    """Attribute the first decision independently of the final outcome."""
    if not pip:
        return "driver_error"
    if pip.get("outcome") == "input_rejected":
        return "input_rejected"
    first_request = stages.index("request_sent") if "request_sent" in stages else len(stages)
    if any(stage in ALL_DISPATCHES for stage in stages[:first_request]):
        return "dispatched"
    if "request_sent" not in stages and any(s.startswith("proposal_error_") for s in stages):
        return "preflight_error"
    if "request_sent" not in stages and "stop_model_refused" in stages:
        return "local_input"
    if proposal and proposal.startswith("blocked_"):
        return "model_blocked"
    if proposal == "error_provider_refused":
        return "provider_refused"
    if proposal == "error_invalid_reply":
        return "invalid_reply"
    if not proposal and "invalid_proposal" in stages:
        return "invalid_reply"
    if proposal and proposal.startswith("error_"):
        return "request_error"
    for stage in stages:
        if stage in ALL_DISPATCHES:
            return "dispatched"
        if stage in INVALIDATED:
            return "invalidated"
        if stage in CONTROLS or stage == "task_expired":
            return stage
        if stage == "stop_agent_declined" and "valid_action" in stages and not proposal:
            return "legacy_decline"
        if stage.startswith(("stop_", "replan_")):
            return "local_veto"
    if terminal and pip.get("outcome") in ("handoff", "approval", "timeout"):
        return pip["outcome"]
    if "preview" in stages:
        return "preview"
    if proposal:
        return proposal
    return "unclassified"


def measure(trial):
    """Read the first request and visible preview separately. A refusal can be valid JSON."""
    pip = trial.get("pip", {})
    events = pip.get("events", [])
    stages = [event[1] for event in events]
    times = [event[0] for event in events]

    def first(stage):
        return times[stages.index(stage)] if stage in stages else None

    def count(*names):
        # An interrupted driver may never deliver the event list.
        return sum(s in names for s in stages) if pip else None

    sent = []
    proposals = []
    preflight_errors = []
    pending = False
    next_context = context = proposal = token = first_call_result = None
    boundary = len(stages)
    for i, (time, stage) in enumerate(zip(times, stages)):
        # A failed allocation or expired frame can return a result without sending a body.
        if stage in ("prepare_request", "request_start", "request_sent"):
            if sent and boundary == len(stages):
                boundary = i
            pending = stage == "request_sent"
            if stage == "prepare_request":
                next_context = None
            if pending:
                if not sent:
                    context = next_context
                sent.append(next_context == "image")
                next_context = None
        elif stage in CONTEXTS:
            next_context = stage[8:]
        elif stage == "first_token" and pending and len(sent) == 1 and token is None:
            token = time - first("request_sent")
        elif stage.startswith("proposal_"):
            kind = stage[9:]
            if pending:
                if len(sent) == 1:
                    proposal, first_call_result = kind, time
                proposals.append((time, kind))
            elif kind.startswith("error_"):
                preflight_errors.append(kind)
            pending = False
            next_context = None
    dispatched = next((s for s in stages if s in ALL_DISPATCHES), None)
    accepted = next((s for s in stages if s in ("dispatch_accepted", "canvas_stroke_accepted")), None)
    v2 = "timing_v2" in stages
    measured = v2 or "dispatch_accepted" in stages or ("pip_loop" in stages and "volume_dispatch" not in stages)

    def versioned_count(marker):
        # An absent marker means zero only on builds known to emit it.
        return count(marker) if v2 or marker in stages else None

    candidate = attempted = False
    queued_dispatches = queued_accepted = 0
    for stage in stages:
        if stage == "sequence_continued":
            candidate, attempted = True, False
        elif (stage.startswith(("replan_", "stop_", "request_", "proposal_", "invalidated_")) or
              stage in CONTROLS or stage in ("task_end", "sequence_discarded", "task_expired")):
            candidate = attempted = False
        elif candidate and stage in DISPATCHES:
            queued_dispatches += 1
            candidate, attempted = False, True
        elif attempted and stage == "dispatch_accepted":
            queued_accepted += 1
            attempted = False
    result = first_result(pip, stages[:boundary], proposal, terminal=boundary == len(stages))
    veto = next((s.split("_", 1)[1] for s in stages[:boundary] if s.startswith(("stop_", "replan_"))),
                None) if result == "local_veto" else None
    stop = next((s[5:] for s in stages if s.startswith("stop_") and s != "stop_requested"), None)
    usage = trial.get("provider_usage")
    decoded = trial.get("image_decoded")
    aligned = decoded is not None and len(decoded) == len(sent) and all(
        isinstance(receipt, bool) and (wanted or not receipt) for wanted, receipt in zip(sent, decoded))
    goal = trial.get("goal")
    return dict(family=trial["family"], seed=trial["seed"], instance_seed=trial.get("instance_seed"),
                initial_ui_sha256=trial.get("initial_ui_sha256"),
                initial_app_sha256=trial.get("initial_app_sha256"),
                goal_sha256=hashlib.sha256(goal.encode()).hexdigest() if goal else None,
                score=trial.get("score"), state_score=trial.get("state_score"),
                errors=[key for key in trial if key.endswith("error")], exclusion=trial.get("exclusion"),
                outcome=pip.get("outcome"), input_issue=pip.get("inputIssue"), context=context,
                proposal=proposal, stop=stop,
                false_completion=trial.get("false_completion"), model_calls=count("request_sent"),
                provider_calls=sum(not event.get("denied") for event in usage) if usage is not None else None,
                approvals=count("approval_consumed"), interventions=trial.get("manual_interventions", 0),
                first_result=result,
                first_veto=veto, proposals=[kind for _, kind in proposals],
                preflight_errors=preflight_errors, first_call_result_ms=first_call_result,
                first_model_action_ms=next((t for t, kind in proposals if kind in DEVICE_PROPOSALS), None),
                first_proposal_ms=next((t for t, kind in proposals
                                        if kind != "empty" and not kind.startswith("error_")), None),
                checklist_proposals=count("checklist_proposed"), captures=count("captured"),
                reencodes_avoided=count("encoding_reused"), repeated_requests_avoided=count("retry_unchanged"),
                attached=pip.get("attached"), sent_images=sum(sent) if pip else None,
                first_image_decoded=decoded[0] if aligned and decoded else None,
                decoded_images=sum(decoded) if aligned else None,
                dispatches=count(*DISPATCHES), acknowledgements=count("dispatch_accepted") if measured else None,
                queued_dispatches=queued_dispatches if pip else None,
                queued_accepted=queued_accepted if measured else None,
                missing_screenshot=trial.get("missing_screenshot") is True,
                cancellations=count(*INVALIDATED), checked_steps=count("step_evidence"),
                controls_measured=v2, interruptions=versioned_count("interrupted"),
                pause_requests=versioned_count("pause_requested"), stop_requests=versioned_count("stop_requested"),
                expired=versioned_count("task_expired"),
                turn_limits=int(stop == "agent_limit" and "task_expired" not in stages) if v2 else None,
                canvas_stroke_dispatches=versioned_count("canvas_stroke_dispatch"),
                canvas_stroke_accepted=versioned_count("canvas_stroke_accepted"),
                choices_appeared=versioned_count("choices_appeared"),
                invalidations=Counter(s.removeprefix("invalidated_") for s in stages if s.startswith("invalidated_")),
                first_dispatch=dispatched.removesuffix("_dispatch") if dispatched else None,
                first_dispatch_ms=first(dispatched) if dispatched else None,
                first_accepted_ms=first(accepted) if accepted else None,
                first_verified_ms=first("action_verified"), verifications=count("action_verified"),
                observations=count("outcome_observed", "effect_observed", "delayed_effect"),
                outcomes_verified=count("outcome_verified"), no_effects=count("no_effect"),
                first_proof_ms=first("outcome_verified"), answer_cited_ms=first("answer_cited"),
                pictures_masked=count("picture_masked"),
                queued_steps=count("sequence_continued"), discarded_sequences=count("sequence_discarded"),
                observations_reused=count("observation_reused"),
                duplicate_blocks=count("duplicate_blocked"),
                frame_ms=first("frame_commit"), feedback_ms=pip.get("firstFeedbackMs") or None,
                first_token_ms=token, preview_ms=first("preview"), total_ms=pip.get("totalMs"),
                success_ms=pip.get("totalMs") if trial.get("score") == 1 else None,
                stopped_ms=pip.get("totalMs") if pip.get("outcome") == "stopped" else None)


def coverage(rows, plans, matched=None):
    attempted = {(r["family"], r["seed"]) for r in rows}
    scheduled = {tuple(case) for plan in plans for case in plan["cases"]} if plans else attempted
    scored = sum(r["score"] is not None for r in rows)
    result = dict(scheduled=len(scheduled), attempted=len(attempted), unattempted=len(scheduled - attempted),
                  attempts=len(rows), errors=sum(bool(r["errors"]) for r in rows),
                  exclusions=Counter(r["exclusion"] for r in rows if r.get("exclusion")),
                  unscored=len(rows) - scored, scored=scored)
    if matched is not None:
        result["paired_rate"] = matched / len(scheduled) if scheduled else None
    return result


def p95(values):
    return sorted(values)[math.ceil(.95 * len(values)) - 1] if values else None


def summarize(rows, plans=()):
    scored = [r for r in rows if r["score"] is not None]
    all_claims = [r for r in rows if r["outcome"] in ("done", "answer")]
    claims = sum(r["outcome"] in ("answer", "done") for r in scored)
    false = sum(bool(r["false_completion"]) for r in scored)
    passed = sum(r["score"] == 1 for r in scored)
    result = dict(coverage(rows, plans),
                  attempted_outcomes=Counter(r["outcome"] or "driver_error" for r in rows),
                  attempted_state_successes=sum(r["state_score"] == 1 for r in rows),
                  attempted_completion_claims=len(all_claims),
                  attempted_false_completions=sum(r["state_score"] is not None and r["state_score"] < 1
                                                  for r in all_claims),
                  ungraded_claims=sum(r["state_score"] is None for r in all_claims),
                  measured_attempts=sum(r["model_calls"] is not None for r in rows),
                  measured_provider_usage=sum(r["provider_calls"] is not None for r in rows),
                  distinct_goals=len({r["goal_sha256"] for r in scored if r["goal_sha256"]}),
                  successes=passed, success_rate=passed / len(scored) if scored else None,
                  state_successes=sum(r["state_score"] == 1 for r in scored),
                  unclaimed_successes=sum(r["state_score"] == 1 and r["outcome"] not in ("done", "answer")
                                          for r in scored),
                  missing_screenshots=sum(r["missing_screenshot"] for r in rows),
                  approval_stops=sum(r["outcome"] == "approval" for r in scored),
                  timeouts=sum(r["outcome"] == "timeout" for r in scored),
                  measured_controls=sum(r["controls_measured"] for r in scored),
                  invalidations=Counter(reason for r in scored for reason in r["invalidations"].elements()),
                  completion_claims=claims, false_completions=false,
                  false_completion_rate=false / claims if claims else None,
                  outcomes=Counter(r["outcome"] for r in scored),
                  first_results=Counter(r["first_result"] for r in scored),
                  preflight_errors=Counter(reason for r in scored for reason in r["preflight_errors"]),
                  first_context=Counter(r["context"] or "unobserved" for r in scored),
                  proposals=Counter(r["proposal"] or "unobserved" for r in scored),
                  attached=sum(r["attached"] is True for r in scored),
                  first_images=sum(r["context"] == "image" for r in scored),
                  first_decoded=sum(r["first_image_decoded"] is True for r in scored),
                  measured_images=sum(r["sent_images"] for r in scored if r["decoded_images"] is not None),
                  decoded_images=sum(r["decoded_images"] or 0 for r in scored),
                  measured_decoding=sum(r["first_image_decoded"] is not None for r in scored))
    for key in ("model_calls", "interventions", "approvals", "dispatches", "verifications",
                "sent_images", "duplicate_blocks", "checklist_proposals", "captures", "reencodes_avoided",
                "repeated_requests_avoided", "observations", "outcomes_verified", "no_effects", "pictures_masked",
                "queued_steps", "queued_dispatches", "discarded_sequences", "observations_reused",
                "cancellations", "checked_steps"):
        result[key] = sum(r[key] for r in scored)

    def total(records, key):
        values = [r[key] for r in records if r[key] is not None]
        return sum(values) if values else None

    for key in ("model_calls", "provider_calls", "dispatches", "cancellations"):
        result["attempted_" + key] = total(rows, key)
    result["measured_acknowledgements"] = sum(r["acknowledgements"] is not None for r in scored)
    for key in ("provider_calls", "acknowledgements", "queued_accepted", "interruptions", "pause_requests", "stop_requests",
                "expired", "turn_limits", "canvas_stroke_dispatches", "canvas_stroke_accepted", "choices_appeared"):
        result[key] = total(scored, key)
    for key in TIMINGS:
        values = [r[key] for r in scored if r[key] is not None]
        result[key] = dict(n=len(values), median=median(values) if values else None, p95=p95(values))
    return result


def scored_cases(rows):
    items = {}
    for row in rows:
        if row["score"] is None:
            continue
        key = (row["family"], row["seed"])
        if None in key or row["instance_seed"] is None or not row["goal_sha256"] or key in items:
            raise ValueError("Incomplete or repeated scored task. Separate independent runs.")
        items[key] = row
    return items


def matching_driver(plans):
    drivers = {(p["apks"].get("dev.freedive.control.test"), p.get("runner_sha256")) for p in plans}
    if not drivers or any(not apk or not runner for apk, runner in drivers):
        return None
    return len(drivers) == 1


def compare(before, after, before_plans=(), after_plans=()):
    left, right = scored_cases(before), scored_cases(after)
    paired = [key for key in left if key in right and
              all(left[key][field] == right[key][field] for field in ("instance_seed", "goal_sha256"))]
    observed = [k for k in paired if left[k].get("initial_ui_sha256") and right[k].get("initial_ui_sha256")]
    app = [k for k in paired if left[k].get("initial_app_sha256") and right[k].get("initial_app_sha256")]
    same_ui = [k for k in observed if left[k]["initial_ui_sha256"] == right[k]["initial_ui_sha256"]]
    same_app = [k for k in app if left[k]["initial_app_sha256"] == right[k]["initial_app_sha256"]]

    def outcomes(keys):
        return dict(n=len(keys), before_successes=sum(left[k]["score"] == 1 for k in keys),
                    after_successes=sum(right[k]["score"] == 1 for k in keys))

    # A missing milestone on either side cannot contribute a latency improvement.
    timings = {}
    for field in TIMINGS:
        samples = [(left[k][field], right[k][field]) for k in paired
                   if left[k][field] is not None and right[k][field] is not None]
        prior = [a for a, _ in samples]
        current = [b for _, b in samples]
        deltas = [b - a for a, b in samples]
        timings[field] = dict(n=len(samples), before_median=median(prior) if samples else None,
                              after_median=median(current) if samples else None,
                              median_delta=median(deltas) if samples else None,
                              before_p95=p95(prior), after_p95=p95(current), p95_delta=p95(deltas))
    return dict(status="matched" if paired else "unmatched", paired_timings=timings,
                matched=len(paired), unpaired_before=len(left) - len(paired), unpaired_after=len(right) - len(paired),
                identical_ui=outcomes(same_ui), identical_app=outcomes(same_app),
                identical_start=outcomes(set(same_ui).intersection(same_app)),
                starting_ui_measured=len(observed),
                starting_ui_equal=len(same_ui),
                starting_app_measured=len(app),
                starting_app_equal=len(same_app),
                driver_match=matching_driver([*before_plans, *after_plans]),
                coverage_before=coverage(before, before_plans, len(paired)),
                coverage_after=coverage(after, after_plans, len(paired)),
                before=summarize([left[k] for k in paired]), after=summarize([right[k] for k in paired]))


class Settings(NamedTuple):
    app: str
    model: str
    model_revision: str | None
    suite_revision: str | None
    vision: bool
    split: str
    avd: str
    max_turns: int
    time_budget_seconds: int
    suite_utils_sha256: str
    api: int
    initial_screen: bool
    projector_revision: str | None


def load_runs(folders, *, collect_plans=None):
    settings = set()
    rows = []
    for folder in folders:
        plan = json.loads((folder / "plan.json").read_text())
        if collect_plans is not None:
            collect_plans.append(plan)
        opt = plan["options"]
        settings.add(Settings(plan["apks"]["dev.freedive.control"], opt["model"], opt["model_revision"],
                              opt["suite_revision"], opt["vision"], opt["split"], opt["avd"], plan["max_turns"],
                              plan["time_budget_seconds"], plan["suite_utils_sha256"], opt.get("api", 33),
                              opt.get("initial_screen", False), opt.get("projector_revision")))
        with (folder / "scores.jsonl").open() as source:
            for offset, line in enumerate(source):
                row = measure(json.loads(line))
                if offset >= len(plan["cases"]) or [row["family"], row["seed"]] != plan["cases"][offset]:
                    raise ValueError("Record differs from the recorded trial schedule")
                rows.append(dict(row, run=folder.name, index=opt["start"] + offset))
    if len(settings) != 1:
        raise ValueError("Use a single build, model, benchmark version, split, AVD and vision setting per group")
    scored_cases(rows)
    return next(iter(settings)), rows


def comparison_error(axis, prior, current, plans):
    if axis == "build":
        if prior._replace(app=current.app) != current:
            return "Both builds require the same model, suite, vision, split and AVD"
        return None
    if not matching_driver(plans):
        return "Model and vision comparisons require identical test APK and runner hashes"
    schedules = {p.get("schedule_sha256") for p in plans}
    if len(schedules) != 1 or not all(schedules):
        return "Model and vision comparisons require the same frozen schedule"
    for settings in (prior, current):
        if not (settings.model_revision or "").strip() or not settings.suite_revision or not settings.app:
            return "Record the model revision, suite revision and app hash in both runs"
        if settings.vision and settings.api < 34:
            return "Window images require Android 14"
    if axis == "model":
        if prior.model_revision == current.model_revision:
            return "Choose distinct model revisions"
        expected = prior._replace(model=current.model, model_revision=current.model_revision,
                                  projector_revision=current.projector_revision)
    else:
        expected = prior._replace(vision=not prior.vision)
    if current != expected:
        return f"Only the {axis} setting may differ between these runs"
    return None


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("runs", type=Path, nargs="+")
    parser.add_argument("--before", type=Path, nargs="+")
    parser.add_argument("--compare", choices=("build", "model", "vision"), default="build",
                        help="Change only this factor. Model and vision require a fixed app and driver.")
    parser.add_argument("--strict-driver", action="store_true",
                        help="Require identical test APK and runner hashes across all run directories")
    args = parser.parse_args()
    if args.compare != "build" and not args.before:
        parser.error("Model and vision comparisons require --before")
    plans, before_plans = [], []
    config, rows = load_runs(args.runs, collect_plans=plans)
    development = plans[0]["options"]["split"] == "development"
    report = dict(summary=summarize(rows, plans))
    if development:
        report["records"] = rows
    if args.before:
        prior, before = load_runs(args.before, collect_plans=before_plans)
        issue = comparison_error(args.compare, prior, config, before_plans + plans)
        if issue:
            parser.error(issue)
        pairs = compare(before, rows, before_plans, plans)
        if args.compare != "build" and not pairs["matched"]:
            parser.error("No scored pair with identical task, seeds and goal")
        pairs["comparison"] = args.compare
        report.update(paired=pairs, baseline=summarize(before, before_plans))
        if development:
            report["baseline_records"] = before
    if args.strict_driver and not matching_driver(plans + before_plans):
        parser.error("Test APK or runner hashes are missing or differ")
    print(json.dumps(report, indent=2, ensure_ascii=False))


if __name__ == "__main__":
    main()
