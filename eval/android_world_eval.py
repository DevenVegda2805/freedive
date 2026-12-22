"""Give Pip an AndroidWorld goal and let AndroidWorld grade it under Pip's time and turn limits."""
import argparse
import hashlib
import json
import math
import os
import random
import re
import secrets
import shlex
import subprocess
import sys
import time
import traceback
from contextlib import ExitStack, redirect_stderr, redirect_stdout
from pathlib import Path

APP = "dev.freedive.control"
PIP = APP + "/dev.freedive.ControlService"
PEER = "com.google.androidenv.accessibilityforwarder"
FORWARDER = PEER + "/" + PEER + ".AccessibilityForwarder"
SERVICES = "enabled_accessibility_services"
ACTIVE = FORWARDER + ":" + PIP
PARTITIONS = ("development", "heldout", "reserve")
SEEDS = dict(development=482710, heldout=798073, reserve=304239, mixed=993512)
SPLIT_SEED = 20261219


def split_tasks(catalog):
    # Disjoint apps, including all variants of a task. Keep the SDK smoke app in development.
    apps = sorted({task.app_names[0] for task in catalog.values() if len(task.app_names) == 1})
    random.Random(SPLIT_SEED).shuffle(apps)
    apps.remove("contacts")
    apps.insert(0, "contacts")
    groups = {app: PARTITIONS[i % len(PARTITIONS)] for i, app in enumerate(apps)}
    result = {name: [] for name in SEEDS}
    for name, task in sorted(catalog.items()):
        owners = task.app_names
        split = groups[owners[0]] if len(owners) == 1 else "mixed"
        result[split].append(name)
    for name, tasks in result.items():
        random.Random(SEEDS[name]).shuffle(tasks)
    return result


def manifest(catalog, split, count):
    families = split_tasks(catalog)[split]
    return [(name, SEEDS[split] + 1000000 * i) for i in range(count) for name in families]


def parse_report(output):
    lines = [line.strip() for line in output.split("\n")]
    reports = [json.loads(line.split("=", 1)[1]) for line in lines
               if line.startswith("INSTRUMENTATION_STATUS: freedive_eval=")]
    if len(reports) != 1 or lines.count("OK (1 test)") != 1:
        raise RuntimeError("Incomplete Pip trial. See instrumentation log.")
    report = reports[0]
    if "verified" in report:
        raise RuntimeError("Local expected-answer checks must be disabled")
    outcome = report.get("outcome")
    if outcome not in {"done", "answer", "approval", "timeout", "stopped", "input_rejected",
                       "handoff", "dismissed", "clarification", "draft"}:
        raise RuntimeError("Pip and the test driver did not identify a terminal state")
    answer = report.get("answer")
    if outcome == "answer" and (not isinstance(answer, str) or not answer.strip()):
        raise RuntimeError("Missing displayed answer for grading")
    return report


def grade(record):
    """Match the suite's termination rule while preserving the evaluator's raw state."""
    outcome = record.get("pip", {}).get("outcome")
    raw = record.get("state_score")
    if raw is None or not outcome or "error" in record or record.get("provider_error"):
        return
    claimed = outcome in {"done", "answer"}
    record["score"] = raw if claimed else 0.0
    record["false_completion"] = claimed and raw < 1.0
    record["needs_approval"] = outcome == "approval"


def device(args, *argv, data=None, timeout=30):
    result = subprocess.run([args.adb, "-s", args.serial, *argv], capture_output=True, input=data,
                            timeout=timeout, check=True)
    return result.stdout


def shell(args, *argv, data=None):
    return device(args, "shell", shlex.join(argv), data=data).decode().strip()


def check_listeners(args):
    # AndroidWorld opens its screen connection separately from the selected ADB device.
    console = int(args.serial.split("-")[1])
    listeners = subprocess.check_output(
        ["lsof", "-nP", f"-iTCP:{console}", f"-iTCP:{args.grpc}", "-sTCP:LISTEN", "-Fpn"],
        text=True, timeout=10)
    owners, ports = set(), set()
    for line in listeners.splitlines():
        if line.startswith("p"):
            owners.add(line[1:])
        if line.startswith("n"):
            host, _, port = line[1:].rpartition(":")
            if host not in {"127.0.0.1", "[::1]"}:
                raise RuntimeError("Emulator console and gRPC must be loopback only")
            ports.add(int(port))
    if len(owners) != 1 or len(ports) != 2 or ports != {console, args.grpc}:
        raise RuntimeError("Emulator console and gRPC must belong to the same local process")


def check_lab(args):
    if (os.environ.get("ANDROID_SERIAL") != args.serial or
            not re.fullmatch("emulator-[0-9]{4,5}", args.serial) or
            shell(args, "getprop", "ro.boot.qemu.avd_name") != args.avd or
            shell(args, "getprop", "ro.boot.qemu") != "1" or
            shell(args, "getprop", "ro.build.version.sdk") != str(args.api)):
        raise RuntimeError(f"Requires the named disposable API {args.api} AndroidWorld emulator")
    check_listeners(args)
    hashes = {}
    for package in [APP, APP + ".test"]:
        path = shell(args, "pm", "path", package)
        if not path.startswith("package:") or "\n" in path:
            raise RuntimeError(f"Missing single APK for {package}")
        hashes[package] = shell(args, "sha256sum", path.removeprefix("package:")).split()[0]
    return hashes


def accessibility_services(args):
    raw = shell(args, "settings", "get", "secure", SERVICES)
    # Android may abbreviate the component when re-binding the forwarder.
    previous = ":".join(FORWARDER if item == PEER + "/.AccessibilityForwarder" else item for item in raw.split(":"))
    if previous not in {FORWARDER, ACTIVE}:
        raise RuntimeError("Unexpected accessibility configuration")
    return previous


def restore_services(args):
    if accessibility_services(args) == ACTIVE:
        shell(args, "settings", "put", "secure", SERVICES, FORWARDER)


def begin(args, log, nonce):
    if accessibility_services(args) != FORWARDER:
        raise RuntimeError("Start with the AndroidWorld forwarder only")
    command = ["am", "instrument", "-w", "-r", "-e", "class", "dev.freedive.AgentDeviceTest",
               "-e", "agentRound", nonce, "-e", "agentModel", args.model, "-e", "agentPort", str(args.port),
               "-e", "agentVision", str(args.vision).lower(),
               "-e", "agentCurrentScreen", str(args.initial_screen).lower(),
               APP + ".test/androidx.test.runner.AndroidJUnitRunner"]
    return subprocess.Popen([args.adb, "-s", args.serial, "shell", shlex.join(command)],
                            stdout=log, stderr=subprocess.STDOUT)


def image_receipts(lines):
    """Match complete, sequential image batches to one dedicated llama.cpp slot."""
    receipts = []
    task = None
    for line in lines:
        if match := re.search(r"task (\d+) \| processing task, is_child = 0", line):
            if task is not None:
                receipts.append(False)
            task = match[1]
            encoded = invalid = False
            expected = pending = completed = 0
        elif task is None:
            continue
        elif match := re.search(r"task (\d+) \| encoding mtmd batch from idx = \d+, n_chunks = ([1-9]\d*)", line):
            encoded = match[1] == task
        elif match := re.search(r"decoding image batch (\d+)/(\d+), n_tokens_batch = ([1-9]\d*)", line):
            index, total = int(match[1]), int(match[2])
            invalid |= pending != 0 or index != completed + 1 or expected not in (0, total)
            pending, expected = index, total
        elif match := re.search(r"image decoded \(batch (\d+)/(\d+)\)", line):
            invalid |= not pending or (pending, expected) != (int(match[1]), int(match[2]))
            completed, pending = pending, 0
        elif match := re.search(r"task (\d+) \| stop processing: n_tokens = (\d+), truncated = ([01])", line):
            receipts.append(encoded and not invalid and match[1] == task and int(match[2]) > 0 and
                            match[3] == "0" and pending == 0 and expected == completed > 0)
            task = None
        elif "failed" in line:
            invalid = True
    return receipts


def initial_ui_digest(state):
    """Record visible setup differences without giving the driver any state."""
    fields = ("package_name", "class_name", "text", "content_description", "hint_text",
              "is_checked", "is_selected", "is_enabled", "is_editable", "is_scrollable")
    rows = []
    for element in state.ui_elements:
        if element.is_visible is False:
            continue
        bounds = getattr(element, "bbox_pixels", None)
        box = None if bounds is None else [bounds.x_min, bounds.y_min, bounds.x_max, bounds.y_max]
        rows.append([getattr(element, name, None) for name in fields] + [box])
    return hashlib.sha256(json.dumps(rows, default=str).encode()).hexdigest() if rows else None


def application_digest(state):
    """Keep clock and overlay drift separate from the underlying visible app."""
    if not state.forest:
        return None
    windows = [w for w in state.forest.windows if w.display_id == 0 and (w.is_active or w.is_focused)
               and w.window_type not in (2, 4)]
    if len(windows) != 1 or windows[0].window_type != 1 or windows[0].is_in_picture_in_picture_mode:
        return None
    rows = []
    for node in windows[0].tree.nodes:
        if node.is_visible_to_user:
            box = node.bounds_in_screen
            rows.append((node.package_name, node.class_name, node.view_id_resource_name, node.text,
                         node.content_description, node.hint_text, node.is_checked, node.is_selected,
                         node.is_enabled, node.is_editable, node.is_scrollable, node.is_focused,
                         node.is_checkable, node.is_clickable, node.is_long_clickable,
                         (box.left, box.top, box.right, box.bottom)))
    return hashlib.sha256(json.dumps(rows, separators=(",", ":")).encode()).hexdigest() if rows else None


def trial(args, env, catalog, name, seed, folder, gate=None):
    from android_world import suite_utils
    from android_world.env import json_action
    import numpy as np

    nonce = secrets.token_hex(8)
    goal = "cache/goal-" + nonce
    terminal = "cache/terminal-" + nonce + ".png"
    path = folder / "instrumentation.log"
    record = dict(family=name, seed=seed, score=None, manual_interventions=0)
    task = process = None
    initialized = False
    started = time.monotonic()
    try:
        random.seed(seed)
        np.random.seed(seed)
        env.reset(go_home=True)
        task = suite_utils.create_suite({name: catalog[name]}, seed=seed, env=env)[name][0]
        record["instance_seed"] = task.params["seed"]
        with path.open("xb") as log:
            process = begin(args, log, nonce)
        until = time.monotonic() + 120
        while f"pip_ready={nonce}" not in path.read_text(errors="replace"):
            if process.poll() is not None or time.monotonic() > until:
                raise RuntimeError("Pip setup failed. See instrumentation log.")
            time.sleep(0.1)
        task.initialize_task(env)
        initialized = True
        initial = env.reset(go_home=task.start_on_home_screen)
        record["initial_ui_sha256"] = initial_ui_digest(initial)
        record["initial_app_sha256"] = application_digest(initial)
        del initial
        env.hide_automation_ui()
        record["goal"] = task.goal
        offset = args.image_events.stat().st_size if args.image_events else None
        # An optional host-side budget gate sees only the original instruction.
        if gate is not None:
            start = len(gate.events)
            gate.authorize(record["goal"])
        try:
            # Write atomically so that a partial command cannot reach the input field.
            shell(args, "run-as", APP, "sh", "-c", f"cat > {goal}.tmp && mv {goal}.tmp {goal}",
                  data=record["goal"].encode())
            if process.wait(timeout=125) != 0:
                raise RuntimeError("Instrumentation process failed")
        finally:
            if gate is not None:
                gate.revoke()
                usage = gate.events[start:]
                record["provider_usage"] = usage
                if any(not event["settled"] for event in usage):
                    record["exclusion"] = "provider_unsettled"
                elif any(not event["delivered"] for event in usage):
                    record["exclusion"] = "provider_not_delivered"
                if "exclusion" in record:
                    record["provider_error"] = True
        report = parse_report(path.read_text(errors="replace"))
        record["pip"] = report
        if offset is not None:
            with args.image_events.open("rb") as events:
                events.seek(offset)
                record["image_decoded"] = image_receipts(events.read().decode().splitlines())
        if report["outcome"] == "answer" and report.get("answer"):
            env.execute_action(json_action.JSONAction(action_type=json_action.ANSWER, text=report["answer"]))
    except Exception:
        record["error"] = traceback.format_exc()
    finally:
        if process is not None and process.poll() is None:
            try:
                shell(args, "am", "force-stop", APP)
            except Exception:
                record["stop_error"] = traceback.format_exc()
            finally:
                process.kill()
                process.wait()
        if initialized and "error" not in record:
            try:
                score = float(task.is_successful(env))
                if not math.isfinite(score):
                    raise ValueError("Non-finite evaluator score")
                record["state_score"] = score
                grade(record)
            except Exception:
                record["score_error"] = traceback.format_exc()
        # Grade before transferring the optional image. The app may still be changing.
        if "pip" in record and record["pip"]["outcome"] != "input_rejected":
            try:
                image = device(args, "exec-out", "run-as", APP, "cat", terminal)
                if image.startswith(b"\x89PNG"):
                    (folder / "terminal.png").write_bytes(image)
                else:
                    record["missing_screenshot"] = True
            except (subprocess.SubprocessError, OSError):
                record["missing_screenshot"] = True
        if process is not None:
            try:
                shell(args, "run-as", APP, "rm", "-f", goal, goal + ".tmp", terminal)
            except Exception:
                record["cache_error"] = traceback.format_exc()
        if task and task.initialized:
            try:
                task.tear_down(env)
            except Exception:
                record["cleanup_error"] = traceback.format_exc()
        record["wall_ms"] = round(1000 * (time.monotonic() - started))
        (folder / "result.json").write_text(json.dumps(record, indent=2, ensure_ascii=False) + "\n")
    return record


def main(gate=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--split", choices=SEEDS, required=True)
    parser.add_argument("--out", type=Path, required=True, help="New private directory for goals, logs and screenshots")
    parser.add_argument("--adb", required=True, help="Absolute path to isolated adb")
    parser.add_argument("--avd", required=True)
    parser.add_argument("--api", type=int, choices=[33, 34], default=33,
                        help="33 is upstream. 34 is an experimental Android 14 comparison.")
    parser.add_argument("--serial", required=True)
    parser.add_argument("--grpc", type=int, required=True)
    parser.add_argument("--model", required=True)
    parser.add_argument("--model-revision", help="Model artifact or serving configuration revision")
    parser.add_argument("--suite-revision", help="AndroidWorld revision used to build the installed package")
    parser.add_argument("--port", type=int, required=True)
    parser.add_argument("--vision", action="store_true")
    parser.add_argument("--initial-screen", action="store_true", help="Attach through the typed panel each time")
    parser.add_argument("--projector-revision", help="SHA-256 of the loaded multimodal projector")
    parser.add_argument("--image-events", type=Path, help="Filtered local llama.cpp events, one dedicated slot")
    parser.add_argument("--count", type=int, default=1)
    parser.add_argument("--start", type=int, default=0, help="Zero-based offset into the frozen schedule")
    parser.add_argument("--limit", type=int)
    args = parser.parse_args()
    if args.vision and args.api < 34:
        parser.error("Window images require Android 14. Use a separate experimental API 34 emulator.")
    if args.image_events and not args.image_events.is_file():
        parser.error("Missing model event log")
    if args.projector_revision and not re.fullmatch("[0-9a-f]{64}", args.projector_revision):
        parser.error("Use a SHA-256 digest for the projector")
    if args.count < 1 or args.start < 0 or args.limit is not None and args.limit < 1:
        parser.error("Invalid range")
    if not 1 <= args.port <= 65535:
        parser.error("Invalid planner port")
    if not 1 <= args.grpc <= 65535 or args.grpc == args.port:
        parser.error("Invalid emulator gRPC port")
    args.out.mkdir(mode=0o700, parents=True, exist_ok=False)
    console = sys.stdout
    if args.split == "development":
        return run(args, console, gate)
    # Suite imports, diagnostics and exception messages can reveal the test cases.
    with (args.out / "framework.log").open("x") as log, redirect_stdout(log), redirect_stderr(log):
        try:
            run(args, console, gate)
        except (Exception, SystemExit):
            traceback.print_exc(file=log)
            raise SystemExit("Evaluation interrupted. Details are in the private run directory.") from None


def run(args, console, gate=None):
    from android_world import registry, suite_utils
    from android_world.env import env_launcher

    registry_ = registry.TaskRegistry()
    catalog = registry_.get_registry(registry_.ANDROID_WORLD_FAMILY)
    schedule = manifest(catalog, args.split, args.count)
    cases = schedule[args.start:][:args.limit]
    if not cases:
        raise ValueError("No tasks selected")
    hashes = check_lab(args)
    plan = dict(apks=hashes, options=vars(args), cases=cases, time_budget_seconds=90, max_turns=20,
                schedule_sha256=hashlib.sha256(json.dumps(schedule).encode()).hexdigest(),
                runner_sha256=hashlib.sha256(Path(__file__).read_bytes()).hexdigest(),
                suite_utils_sha256=hashlib.sha256(Path(suite_utils.__file__).read_bytes()).hexdigest())
    (args.out / "plan.json").write_text(json.dumps(plan, default=str, indent=2) + "\n")
    with ExitStack() as cleanup:
        if accessibility_services(args) != FORWARDER:
            raise RuntimeError("Start with the AndroidWorld forwarder only")
        cleanup.callback(restore_services, args)
        env = env_launcher.load_and_setup_env(console_port=int(args.serial.split("-")[1]), grpc_port=args.grpc,
                                              adb_path=args.adb, emulator_setup=False)
        cleanup.callback(env.close)
        port = f"tcp:{args.port}"
        device(args, "reverse", "--no-rebind", port, port)
        cleanup.callback(device, args, "reverse", "--remove", port)
        with (args.out / "scores.jsonl").open("x") as out:
            for i, (name, seed) in enumerate(cases, args.start):
                if gate is not None and not gate.can_start():
                    print("Budget limit reached before the next trial", file=console, flush=True)
                    break
                if check_lab(args) != hashes:
                    raise RuntimeError("Installed APKs changed")
                folder = args.out / f"{i:03d}"
                folder.mkdir()
                record = trial(args, env, catalog, name, seed, folder, gate)
                print(json.dumps(record, ensure_ascii=False), file=out, flush=True)
                if args.split == "development":
                    print(i, name, record["score"], record.get("pip", {}).get("outcome"), file=console, flush=True)
                else:
                    print(f"Trial {i} recorded", file=console, flush=True)
                if any(key.endswith("error") for key in record):
                    raise RuntimeError(f"Investigate trial {i} before continuing")


if __name__ == "__main__":
    main()
