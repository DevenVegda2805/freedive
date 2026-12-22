# AndroidWorld development runs

[Pip’s runner](android_world_eval.py) gives the Android app only the generated goal through its normal input panel. [Google AndroidWorld](https://github.com/google-research/android_world/tree/55ddaf5edc6f6c25673aed343907d5b9dca66f84) initializes each case, reads the resulting state and tears it down. This is a development subset with Pip’s own 90-second and 20-turn limits. Do not compare it directly with a full leaderboard run.

Use a **fresh disposable emulator with synthetic data only**. Setup needs root, changes device time and permissions, installs apps and replaces enabled accessibility services. Never sign in or use keys. The instrumentation shares screen text with a local model. Only pass `--vision` to share images with an image-capable model. The runner can still save terminal screenshots locally. Keep goals, logs, screenshots and model files outside Git.

## Prepare the lab

Use one shell at the Freedive root on Apple Silicon, with Java 17, [uv](https://docs.astral.sh/uv/), Android SDK 36 for building and the emulator, platform tools and command-line tools installed. Set `ANDROID_HOME` to the SDK. Allow about 15 GB of disk space plus the model. Use free ports and a unique emulator serial.

```sh
set -eu
umask 077
LAB=$(mktemp -d /tmp/pip-aw.XXXXXXXX)
export ANDROID_AVD_HOME="$LAB/avd" ANDROID_SERIAL=emulator-5650
export PATH="$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$PATH"
mkdir -p "$ANDROID_AVD_HOME" "$LAB/home" "$LAB/tmp"
AVD=PipAWPixel6
ADB="$PWD/eval/android_world/adb"
REV=55ddaf5edc6f6c25673aed343907d5b9dca66f84
git clone https://github.com/google-research/android_world.git "$LAB/upstream"
git -C "$LAB/upstream" checkout --detach "$REV"
uv venv --python 3.11.8 "$LAB/env"
PY="$LAB/env/bin/python"
PINS="$PWD/eval/android_world/constraints.txt"
uv pip install --python "$PY" -c "$PINS" -r "$LAB/upstream/requirements.txt" setuptools wheel imageio-ffmpeg
uv pip install --python "$PY" -c "$PINS" --no-build-isolation "$LAB/upstream"
uv pip check --python "$PY"
ln -s "$("$PY" -c 'from imageio_ffmpeg import get_ffmpeg_exe
print(get_ffmpeg_exe())')" "$LAB/env/bin/ffmpeg"
image=$(printf 'system-images\073android-33\073google_apis\073arm64-v8a')
sdkmanager --install "$image"
printf 'no\n' | avdmanager create avd -d pixel_6 -n "$AVD" -k "$image" -p "$ANDROID_AVD_HOME/$AVD.avd"
./gradlew assembleControlDebug assembleControlDebugAndroidTest
emulator -avd "$AVD" -port "${ANDROID_SERIAL#emulator-}" -grpc localhost:8555 \
  -no-snapshot -no-window -no-boot-anim -no-audio -memory 3072 -cores 4 -gpu host > "$LAB/emulator.log" 2>&1 &
```

The tested Google APIs ARM64 image was API 33 revision 17. On emulator 37.3.10 [Google’s localhost form](https://developer.android.com/studio/run/emulator-console) selected **127.0.0.1:8650** despite requesting 8555. A bare numeric port exposed a wildcard listener. Check the actual log and listener before continuing. Stop the disposable emulator if the control port is externally reachable.

```sh
grep 'Started GRPC server' "$LAB/emulator.log"
GRPC=8650
lsof -nP -iTCP:"$GRPC" -sTCP:LISTEN
adb -s "$ANDROID_SERIAL" shell getprop sys.boot_completed
```

Adjust `GRPC` to the observed local port and wait for boot to return `1`. Keep `lsof` on the lab PATH. The runner checks that the console and gRPC listeners belong to the same local process. The [ADB helper](android_world/adb) scopes AndroidEnv startup and retry probes to this emulator instead of restarting the host server. It adds `--pct-syskeys 0` to single-event Monkey launches because the stock image rejects physical system keys. The empty environment prevents AndroidEnv from logging inherited secrets.

```sh
pip_aw_python() {
  env -i HOME="$LAB/home" PATH="$LAB/env/bin:/usr/bin:/bin:/usr/sbin:/sbin" \
    TMPDIR="$LAB/tmp" ANDROID_SERIAL="$ANDROID_SERIAL" ANDROID_SDK_ROOT="$ANDROID_HOME" \
    ANDROID_AVD_HOME="$ANDROID_AVD_HOME" LANG=en_US.UTF-8 "$PY" "$@"
}
test "$(adb -s "$ANDROID_SERIAL" shell getprop ro.boot.qemu.avd_name)" = "$AVD"
test "$(adb -s "$ANDROID_SERIAL" shell getprop ro.build.version.sdk)" = 33
adb -s "$ANDROID_SERIAL" root
adb -s "$ANDROID_SERIAL" wait-for-device
adb -s "$ANDROID_SERIAL" shell ip route get 10.0.2.2
pip_aw_python - "$ADB" "$GRPC" <<'PY'
import os
import sys
from android_world.env import env_launcher

env = env_launcher.load_and_setup_env(
    console_port=int(os.environ["ANDROID_SERIAL"].split("-")[1]),
    adb_path=sys.argv[1], grpc_port=int(sys.argv[2]), emulator_setup=True)
try:
    env.reset(go_home=True)
    state = env.get_state(wait_to_stabilize=True)
    assert state.pixels.shape == (2400, 1080, 3) and state.ui_elements
finally:
    env.close()
PY
adb -s "$ANDROID_SERIAL" install -r -t build/outputs/apk/control/debug/freedive-control-debug.apk
adb -s "$ANDROID_SERIAL" install -r -t build/outputs/apk/androidTest/control/debug/freedive-control-debug-androidTest.apk
```

Run app setup once per fresh AVD. AndroidWorld downloads its own fixtures and fetches its accessibility forwarder on each controller launch. Leave only the forwarder enabled. The test temporarily adds Pip and requires Quick navigation on. The runner creates its own port mapping.

## Opt in to one local development trial

Set `MODEL_FILE` to a local GGUF and start [llama.cpp](https://github.com/ggml-org/llama.cpp/tree/master/tools/server) in a separate terminal with `llama-server --model "$MODEL_FILE" --alias pip-local --host 127.0.0.1 --port 8080 -c 8192`. Set the same variable in the lab shell. Use an unused output directory for every launch.

```sh
curl -fsS http://127.0.0.1:8080/v1/models
pip_aw_python eval/android_world_eval.py --split development --count 1 --start 0 --limit 1 \
  --out "$LAB/run-1" --adb "$ADB" --avd "$AVD" --serial "$ANDROID_SERIAL" --grpc "$GRPC" \
  --model pip-local --model-revision "$(shasum -a 256 "$MODEL_FILE" | awk '{print $1}')" \
  --suite-revision "$REV" --port 8080
```

`--count` repeats the schedule with new seeds. `--start` and `--limit` select a range. Keep tuning on development only. Record the model server version and flags alongside `plan.json`. In `scores.jsonl`, `state_score` comes directly from AndroidWorld. Pip must finish or answer to earn that credit. The harness never approves a step. Investigate errors before resuming in a fresh output directory.

If the accessibility feed reports `UNAVAILABLE`, verify the route to `10.0.2.2`. If missing, run `adb -s "$ANDROID_SERIAL" shell svc wifi disable`, then `adb -s "$ANDROID_SERIAL" shell svc wifi enable` and recheck. For setup warnings, check the actual permission state and follow the upstream onboarding choices. A mismatched first VLC ABI is expected if the official ARM64 fallback succeeds. Stop the local model and run `adb -s "$ANDROID_SERIAL" emu kill` when finished.

## Compare builds

Keep the emulator image, hardware allocation, display, host load, system settings, model server flags and input method fixed. Record the full app and test APK hashes. Use the same driver on both sides when compatible. Keep a separate directory for each attempt, including a setup failure. Resume from its index in a new directory. Don’t rerun scored cases to replace a low result.

```sh
python3 -B -m unittest -q eval.test_android_world_eval eval.test_android_world_summary
python3 -B eval/android_world_summary.py --strict-driver "$LAB/after" --before "$LAB/before" > "$LAB/paired.json"
```

Pass additional run directories for a resumed batch. The summary matches family, suite seed, generated instance seed and the exact goal digest. Use `--strict-driver` to require the same instrumentation APK and Python runner. Omit it for a diagnostic comparison and check `driver_match`. A setup error is unscored. An input refusal or pending approval receives zero. Repeated wording stays in the trial count. A matching seed alone doesn’t guarantee identical app state. Inspect the source records for unpaired cases, incomplete setup and partial scores.

Coverage counts a retried seed once, while attempts and errors include the original failure. Two scored attempts for one family and seed are rejected even if they generated different goals. Keep repeated experiments in separate comparisons. Only development reports include individual records by default.

### Reading the results

Treat a whole user goal as the unit of evaluation. Keep both the independent AndroidWorld score and the score gated on Pip reporting an answer or completion. A state can be correct even if Pip stopped. False completion is the fraction of answer or completion claims below full independent credit. It is undefined without claims.

* Start with the first decision, the observed app, image availability, number of visible rows and the first reason for replanning. A parsed proposal can still be refused, cancelled or stale. Check the last observation and AndroidWorld state before attributing a failure.
* Time starts just before the driver taps Submit. These measurements include Android UI automation time. Keep them separate from the direct local launch benchmark. Frame commit, first token after upload and first preview are independent events. A buffered relay cannot measure provider time to first token.
* Compare the first attempted dispatch with the first Android acknowledgement, the first verified effect and final outcome. Count canvas strokes separately. Review the trace for actual repeated operations and activity after Stop. A duplicate blocked locally never reached Android.
* On builds that emit `answer_cited`, `answer_cited_ms` measures the time to recheck the visible source of an answer. Only the independent grader can decide whether that answer is right. Earlier builds also emitted `outcome_verified` for answers. Compare those timings only within the same measurement protocol.
* Calls count HTTP request bodies sent. The `attempted_` totals also cover excluded trials. Compare them with provider receipts when available. The summary leaves unavailable acknowledgement, control and expiry counters null on older builds.
* A dropped response can follow cancellation of an obsolete request. Inspect delivery and cancellation together. `attempted_false_completions` counts claims with an independent score below one even on excluded trials. `ungraded_claims` counts claims with no score from AndroidWorld. The primary success and false completion rates use scored trials only.
* At timeout the driver ends timing before it stops Pip. AndroidWorld checks the device before the optional transfer of the terminal screenshot. Run unattended in isolation. The zero in `manual_interventions` records the protocol, since the driver cannot detect every external input.
* Each timing includes the number of measurements, median and nearest-rank p95. `paired_timings` uses only trials with both measurements. Deltas are calculated per pair, after minus before. Inspect `identical_start` separately when the initial UI or app differs. Never report the median duration of an early refusal as time to successful completion.

Use `--compare model` or `--compare vision` with the same app, driver, goal schedule and other settings to isolate one factor. Keep host credentials, task definitions and grading records outside the Android app. Never send a grader's answer or state to the planner.

Freeze code and settings before running the disjoint held-out split. Use the reserve split if you tune afterwards. Run the mixed split last because those families can span several apps. No model, prompt or app routing choice should depend on the split or seed.

[AndroidWorld](https://github.com/google-research/android_world/blob/55ddaf5edc6f6c25673aed343907d5b9dca66f84/LICENSE) and [AndroidEnv](https://github.com/google-deepmind/android_env/blob/main/LICENSE) use Apache 2.0. [imageio-ffmpeg](https://github.com/imageio/imageio-ffmpeg/blob/main/LICENSE) uses BSD-2-Clause and bundles [FFmpeg](https://ffmpeg.org/legal.html). [llama.cpp](https://github.com/ggml-org/llama.cpp/blob/master/LICENSE) uses MIT. Model weights, SDK images and fixture apps have their own licenses.
