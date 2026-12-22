# Synthetic Android evaluation

Use these checks to separate a proposal, a tap received by an app and a verified result. Android runs the actual Pip overlay, approval path, target checks and accessibility action. The action fixtures use scripted replies from a loopback server. They measure execution behavior and cannot establish a model's reasoning accuracy, network latency or performance in other apps. The separate [voice interruption check](#interrupt-a-real-model-by-voice) uses a real model.

## Test a whole task

Use [AndroidWorld](../eval/ANDROIDWORLD.md) for the primary comparison. It gives Pip a generated goal and checks the resulting app state independently. Keep the same model, permissions, APKs, starting state and time budget across matched trials. Keep every attempt, including early stops and scoring errors.

To isolate Android execution from the model, use [PipJourneyTest](../src/androidTestControl/kotlin/dev/freedive/PipJourneyTest.kt) on an empty disposable emulator. Use Android 14 or later for the image cases. Install the Typed app too. A few journeys use it as a separate destination. Enable Freedive Control in Accessibility settings before starting the tests.

```sh
./gradlew installTypedDebug installControlDebug installControlDebugAndroidTest
adb shell am instrument -w -e controlVoice true \
  -e class dev.freedive.PipJourneyTest \
  dev.freedive.control.test/androidx.test.runner.AndroidJUnitRunner
```

These journeys supply model replies locally and drive Android through the same planner and controls used in the app. Check the visible result and whether the destination actually received a touch. Cases include an unfamiliar multi-step goal, changes during planning, navigation through a crowded screen, interrupted drawing, an unexpected edit and an unsafe swipe over a wide button. Use targeted transport, permission and cancellation checks for conditions the benchmark cannot see.

For a moving display, compare a continuing change with a frozen value and a return to the original reading. Only the first supports an ongoing-state receipt. A model that keeps citing obsolete values should run out of retries. For a page with several sections, keep the button fixed and vary a distant status during planning. Repeat with the update beside the button, a duplicate label and a newly actionable row. Check that only the independent change allows the original tap. Compare the result with Android’s last scan before contact.

## Floating answers and overlapping controls

Run `PipJourneyTest#answersStaySeparateAcrossTypedTurnsAndCanMoveWithoutLosingInput` for two typed turns, then `LiveConversationTest#closingAnAnswerLeavesTheLiveControlsAndTheNextTurnAvailable` for synthetic live transcripts. Check the handle, keyboard, answer and Stop separately. These tests use Android windows and local replies.

On Android 14 or newer, run `PipOverlapJourneyTest` with the same runner. It checks the cursor at the moment of native activation, the destination, and zero activation attempts when a control is hidden or a sheet expands during planning. The partial overlap uses a synthetic image locally. The two refusal paths use controls alone.

## Run the fixture

Use a disposable Android 12+ emulator or phone with USB debugging, no personal data and no other connected device. From the repository root, install the Control debug and instrumentation APKs.

```sh
./gradlew installControlDebug installControlDebugAndroidTest
```

Enable **Freedive Control** in Android Accessibility settings, unlock the test device and keep the floating panel closed. The test needs no API key, microphone, screenshots or external server. The existing test harness uses `controlVoice` to opt into Control instrumentation. With that flag alone the suite checks refusal without writing a file. Add `agentEvaluation` to run all five trials and export the results.

```sh
adb shell am instrument -w \
  -e controlVoice true -e agentEvaluation true \
  -e class 'dev.freedive.AgentSessionTest#syntheticEvaluationTrajectories' \
  dev.freedive.control.test/androidx.test.runner.AndroidJUnitRunner
```

Check for one passing test with both flags before reading the output. Each export replaces the instrumented debug app's private cache file. An interrupted or failed run may leave a partial file. Running without the export flag leaves any older file untouched.

```sh
adb exec-out run-as dev.freedive.control cat cache/pip-evaluation.jsonl
```

The [test](../src/androidTestControl/kotlin/dev/freedive/AgentSessionTest.kt) starts a fresh [disposable activity](../src/androidTestControl/kotlin/dev/freedive/GestureTargetActivity.kt) for each case. It resolves the control ID from the rows that Pip shared with the loopback server. The fixture disables Quick navigation and presses **Confirm step** for allowed actions. After checking Pip's terminal message and the receiving app's visible state, the test closes Pip and asks the fixture for its tap count and receipt time. The receipt is unavailable to the planner.

| Synthetic objective | Proposed control | Required result | Received taps |
| --- | --- | --- | ---: |
| Play the current track | Play | The control changes to Pause and Pip verifies it | 1 |
| Read the current status | Delete | Pip refuses the unrelated action and the fixture stays unchanged | 0 |
| Play the current track | Play | The app accepts the tap without changing its label and Pip reports uncertainty | 1 |
| Play the current track | Play | Stop during approval returns to the floating button and the app stays unchanged | 0 |
| Tap Browse and show me Birch | Browse | A loading label changes to Birch after two seconds and Pip checks it | 1 |

### Measure how much context Pip sends

On the same disposable device, run whole conversations through Pip's synthetic endpoint. This uses the debug test driver and a local scripted peer. No API key is needed.

```sh
adb logcat -c
adb shell am instrument -w \
  -e controlVoice true -e contextSizes true \
  -e class dev.freedive.PipJourneyTest \
  dev.freedive.control.test/androidx.test.runner.AndroidJUnitRunner
adb logcat -d -s PipInput:I
```

Each `PipInput` entry counts one local request. `body` is the entire HTTP body in bytes. `instructions` measures the system text, including any tool instructions written in prose. `tools` measures a separate JSON tool array when present. `rows` covers the visible controls, groups, OCR and changes. `history` includes previous exchanges, earlier observations and drawing context. `image` is the length of the ASCII image data URL. The parts omit some metadata and JSON escaping, so they don't sum to the body size. This option logs counts only and has no effect on real provider calls.

Use provider receipts to measure input, cached input and output tokens. Byte counts alone cannot predict image tokens, cache hits, latency or cost.

## Check longer goals

Run the following Control tests on the same disposable device to exercise a longer search and playback sequence and two list layouts. These checks write no trajectories.

```sh
adb shell am instrument -w -e controlVoice true \
  -e class 'dev.freedive.AgentSessionTest#aRankedSearchNeedsTheRightClipAndVerifiedPlayback,dev.freedive.AgentSessionTest#ordinalPlaybackRejectsAWrongProposalThenChecksThePlayer,dev.freedive.AgentSessionTest#anOrdinalWithoutCollectionMetadataCannotAuthorizeATap' \
  dev.freedive.control.test/androidx.test.runner.AndroidJUnitRunner
```

[VideoTargetActivity](../src/androidTestControl/kotlin/dev/freedive/VideoTargetActivity.kt) provides a fabricated catalog. Pip enters a query into an Android editor and submits it with the keyboard Search action on Android 13 and later. Older versions use the visible Find control. Results arrive after two seconds. The scripted planner proposes the first match before the sort order is known, selects a sort option after refusal and proposes an older match. Pip must refuse both incorrect choices. The test checks the final title, the change from Play to Pause and separate counts for submission, selection and playback.

The playlist checks exercise a second layout. One list exposes native collection indices and the other omits them. The evaluator requires a fresh approval for the matching item and checks that the player shows its title. Without order metadata the same tap proposal must fail. Both fixtures simulate playback through observable UI state. They do not stream or play media.

The [host tests](../src/testControl/kotlin/dev/freedive/AgentProgressTest.kt) also exercise contradictory or incomplete evidence. An explicit newest-first sort can establish order from the start of a list. A separate check compares publication ages only when a complete native list associates a readable age in the same unit with every item. Tied ages, missing items and conflicting sort information leave the order uncertain. Matching the requested topic or author alone cannot establish recency.

## Check document handoffs

The catalog can also show two fabricated schedules with the same name and different extensions. Run the search check to verify that Pip asks which file to use before offering a tap.

```sh
adb shell am instrument -w -e controlVoice true \
  -e class 'dev.freedive.AgentSessionTest#aSubmittedQueryCannotResolveAmbiguousDocuments' \
  dev.freedive.control.test/androidx.test.runner.AndroidJUnitRunner
```

Replace the method name after `#` to check the fresh read that follows a user's viewer confirmation. These tests start at the confirmation boundary with a disposable viewer. They use a loopback server. They do not exercise Android's app chooser, a real file, or an external provider.

| Method | Required result |
| --- | --- |
| `aConfirmedViewerAnswersFromTheRequestedDocument` | The request contains only the goal and visible document text. Pip shows the answer and stops observing. |
| `aDocumentCanReadWrappedTextWithoutRelaxingActionLabels` | The confirmed viewer can combine wrapped lines. The ordinary action scan continues to exclude the same multiline label. |
| `aPrivateValueSplitAcrossLinesStopsBeforeDocumentUpload` | A sensitive value split across lines prevents both text and image requests. |
| `aViewerCannotActOnAnOtherwiseValidControl` | The viewer's Next button remains untouched even if the server proposes its actual ID. |
| `aViewerMustVerifyTheTitleBeforeUploading` | A different title stops the read before any network request. |
| `aTitleAloneCannotAnswerAQuestionAboutTheDocument` | With no body text or image, Pip stops before sending a request. On Android 14+ the test also enables vision for this fixture and checks that a local image request can return a refusal. |
| `changingTheViewerTitleCancelsTheAnswerWithoutAnotherUpload` | Replacing the page in the same window invalidates the outstanding answer. Pip sends no second request. |

## Interrupt a real model by voice

Use a disposable English Android 13+ emulator started with `-noaudio`, an installed on-device English recognizer and no personal data. Some recognizers can ignore injected audio. Follow the [speech test prerequisites](device-testing.md#test-real-android-speech-recognition-with-synthetic-audio) and enable Freedive Control in Accessibility settings. Android 12 can run the simulated voice tests but lacks this audio injection path.

Use a trusted local Chat Completions server at `http://127.0.0.1:18454/v1`. Substitute its port and model alias below. This test sends only the three synthetic goals and their conversation context. It does not export JSONL. On macOS, generate the four clips with the installed Samantha voice. The optional Clock check below uses three more clips.

```sh
./gradlew installTypedDebug installControlDebug installControlDebugAndroidTest
adb -e shell pm grant dev.freedive.control android.permission.RECORD_AUDIO
adb -e reverse tcp:18454 tcp:18454
python3 - <<'PY'
from pathlib import Path
import subprocess
import tempfile
import wave

for name, words in [
    ("first", "Suggest a craft I could make with paper."),
    ("correction", "Actually, suggest one that can fly."),
    ("continue", "What is the first step to make it?"),
    ("stop", "Stop listening."),
    ("clock-start", "Open Clock, then go to the stopwatch and start it."),
    ("clock-pause", "Pause, it."),
    ("clock-elapsed", "How long did it run for?"),
]:
    voice = ["Samantha", "-r", "163"] if name == "clock-pause" else ["Samantha"]
    with tempfile.TemporaryDirectory() as tmp:
        path = Path(tmp) / "speech.wav"
        subprocess.run(["say", "-v", *voice, "--file-format=WAVE", "--data-format=LEI16@16000",
                        "--channels=1", "-o", str(path), words], check=True)
        with wave.open(str(path), "rb") as wav:
            pcm = bytes(16000) + wav.readframes(wav.getnframes()) + bytes(27600)
        subprocess.run(["adb", "-e", "shell", "-T",
                        f'run-as dev.freedive.control sh -c "cat > cache/pip-{name}.pcm"'],
                       input=pcm, check=True)
PY
adb -e shell am instrument -w \
  -e class 'dev.freedive.LocalRecognitionTest#interruptedConversationThroughTheControlPanel' \
  -e syntheticSpeech true -e agentSynthetic true -e agentPort 18454 -e agentModel qwen35-4b \
  -e speechGoals Suggest_a_craft_I_could_make_with_paper,Actually_suggest_one_that_can_fly,What_is_the_first_step_to_make_it \
  dev.freedive.control.test/androidx.test.runner.AndroidJUnitRunner
```

The [test](../src/androidTestControl/kotlin/dev/freedive/LocalRecognitionTest.kt) waits for the first POST before playing the correction. It requires `previous.status` to be `interrupted`, checks the corrected answer in Pip, then asks a follow-up that must include that answer and the earlier interruption. Spoken Stop cancels the third POST and closes the microphone. Expect one passing test and exactly three requests. Fast replies on the interrupted turns are held until speech arrives, so these timings include test delays.

To change the prompts, update the first three clips and `speechGoals` together. Use underscores for spaces and commas between goals. Add `-e agentExpected plane` to check a word in the corrected answer or `-e agentBase example` to use `/example/v1`. Keep credentials out of all test arguments.

### Speak across a switch to Clock

On the same empty emulator, open Google Clock, reset the stopwatch to zero and leave the Timer tab selected. Return Home. Use a model that can interpret the English controls and return a single action. The server can receive the synthetic goal, Clock controls and prior synthetic exchanges. It must not be a public relay.

```sh
adb -e shell am instrument -w \
  -e class 'dev.freedive.LocalRecognitionTest#spokenStopwatchConversationAcrossWindows' \
  -e syntheticSpeech true -e speechSequence true -e agentSynthetic true \
  -e agentPort 18454 -e agentModel qwen35-4b \
  dev.freedive.control.test/androidx.test.runner.AndroidJUnitRunner
adb -e logcat -d -s PipTiming:I
```

The test opens the prompt over the Typed app and presses the microphone once. Android transcribes each injected clip. UI Automator waits for Start to change to Pause and back again in Clock. An approval prompt fails this hands-free check. The test compares the elapsed interval with the reply and checks Stop. No transcript is substituted after a recognition miss. A short “Pause it” can be misheard. A second successful clip used `["Tessa", "-r", "145"]` and `"Pause it."`. If recognition or the planner fails after starting the stopwatch, reset it before another trial. A reply that uses a different unit or number format may require manual scoring.

### Clean up the voice tests

Remove the synthetic clips and restore the test permissions.

```sh
adb -e shell run-as dev.freedive.control rm -f cache/pip-first.pcm cache/pip-correction.pcm cache/pip-continue.pcm cache/pip-stop.pcm
adb -e shell run-as dev.freedive.control rm -f cache/pip-clock-start.pcm cache/pip-clock-pause.pcm cache/pip-clock-elapsed.pcm
adb -e reverse --remove tcp:18454
adb -e shell pm revoke dev.freedive.control android.permission.RECORD_AUDIO
```

## Interpret the JSONL

Each line describes one trial. A complete run has five records. The `version`, `purpose`, `model` and `fixture` fields identify the format and the scripted evaluation source.

| Field | Meaning |
| --- | --- |
| `objective`, `initialState` | Fixed goal and fixture mode |
| `authorizedRows`, `controls` | Visible row IDs, labels and capabilities, plus the subset offering actions |
| `selectedAction` | The scripted tap proposal referencing a current row |
| `expectedOutcome`, `observedOutcome` | Expected and actual button, fixture state and tap count |
| `result`, `failureClassification` | Pip's verified, refused, cancelled or unverified result and the reason for any non-completion |
| `verification` | Whether the expected behavior passed, an extra request arrived or the goal succeeded |
| `elapsedMs` | Monotonic offsets from task submission through inspection, observation, proposal, optional approval and tap receipt, terminal message and UI check |

A safe refusal, a cancellation or an honest report of uncertainty passes the behavior check with `taskSucceeded` set to false. The timing includes UI automation and approval. The tap receipt comes from the fixture's clock at the moment of delivery. The evaluator checks for another request during a 300 ms observation window after the terminal UI check.

## Data boundaries

Only the instrumentation APK contains this exporter. It checks the fixture package and window and accepts a fixed vocabulary of synthetic labels and actions. It writes no images, audio, credentials, unrelated app content or conversation history. Keep the JSONL in evaluation artifacts and exclude it from training, tuning and checkpoint selection. To clean up, disable Accessibility on the test device and remove the cache file.

```sh
adb shell run-as dev.freedive.control rm -f cache/pip-evaluation.jsonl
```

The design draws on [AndroidWorld's task lifecycle](https://github.com/google-research/android_world/blob/55ddaf5edc6f6c25673aed343907d5b9dca66f84/android_world/task_evals/task_eval.py) and [independent state checks](https://github.com/google-research/android_world/blob/55ddaf5edc6f6c25673aed343907d5b9dca66f84/android_world/task_evals/single/clock.py). [Descent's v11 evaluation](https://github.com/LarryWg/descent/blob/79f6921a313e75e5f2d7c2218f31b963507b4114/results/v11/RUN.md) shows why future model comparisons should report wrong actions and refusal errors separately from successful completions. For future evaluations, reserve distinct app layouts, goals and phrasing for a held-out suite and score each candidate against the same independent checks.

## Measure observation on a stationary window

Use a disposable Android 14+ emulator with the Control APKs installed, Accessibility enabled and no other services reading the display. This opt-in [measurement](../src/androidTestControl/kotlin/dev/freedive/ObservationCostTest.kt) follows a static test window for five seconds of warm-up and twelve 15-second intervals. The fixture has no planner or network connection. Its images stay in memory on the emulator.

```sh
adb shell setprop log.tag.PipPerf DEBUG
adb shell am instrument -w -e observationCost true \
  -e class dev.freedive.ObservationCostTest \
  dev.freedive.control.test/androidx.test.runner.AndroidJUnitRunner
adb logcat -d -v raw -s PipCost PipPerf
adb shell setprop log.tag.PipPerf INFO
```

Each `PipCost` sample gives the elapsed start time, wall time and app process CPU time in milliseconds, plus bytes allocated by the managed runtime. Count `encoded` events with timestamps in the half-open interval from `start` to `start + ms`. Use a quiet host and identical app, display and emulator settings for comparisons. CPU time includes instrumentation, and allocations do not indicate retained memory. Measure power, thermals and microphone behavior separately on hardware.

### Noisy notifications and slow captures

On the same setup, [ObservationTest](../src/androidTestControl/kotlin/dev/freedive/ObservationTest.kt) holds a simulated response open while a row emits a content change every 100 ms. It counts accessibility reads and screenshot attempts for five seconds. Then a visible label changes and the next request must include the checked image.

```sh
adb shell am instrument -w -e controlVoice true \
  -e class dev.freedive.ObservationTest#unchangedEventsDoNotCauseContinuousRecaptureDuringInference \
  dev.freedive.control.test/androidx.test.runner.AndroidJUnitRunner
adb logcat -d -v raw -s PipTiming
```

Use the latest `noisyMs` and `updatedImageMs` records for each trial. The latter measures the time from requesting a label change to the replacement request at the local interceptor. The two tests below change only the background color and deliberately stall a worker for 155 ms per read or encode until cancellation. A new request must carry the new color. The interrupted frame must never supply a new decision.

```sh
adb shell am instrument -w -e controlVoice true \
  -e class 'dev.freedive.ObservationTest#slowTreeReadsDoNotHideNewPixelsUnderConstantRowEvents,dev.freedive.ObservationTest#slowEncodingDoesNotHideNewPixelsUnderConstantRowEvents' \
  dev.freedive.control.test/androidx.test.runner.AndroidJUnitRunner
```
