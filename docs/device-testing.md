# What ran on a phone

The [82-second film](../website/assets/freedive.mp4?raw=true) uses a Firebase Test Lab **physical Pixel 9**, Android 15 (API 35), English, portrait. The device recording lasted 4 minutes 38 seconds. The film shortens waits, adds narration and music, and opens and closes with Blender renders.

## Physical walkthrough

The harness opened the picker, connected a session, enabled screen text and returned to Android Home before each goal. A temporary test server forwarded synthetic requests to a live Codex session with tools disabled. The phone received one model decision at a time. The harness entered goals, checked outcomes and pressed the user controls for Save, Pause and Stop.

| Starting request | Observed on the Pixel |
| --- | --- |
| [Open Clock, then show me the stopwatch](../website/assets/voice.mp4?raw=true) | Android recognized the audio. Pip launched Clock, tapped Stopwatch and checked the new tab. |
| [Search for axolotl](../website/assets/search.mp4?raw=true) | Google opened and showed results for the requested word. |
| Draw a sleepy kitten face with a pink heart | Pip drew 24 strokes and reported a successful save. |
| [Where is the timer in Clock?](../website/assets/point.mp4?raw=true) | The cursor pointed at Timer without starting one. |
| [What is 7 times 9 in Calculator?](../website/assets/math.mp4?raw=true) | Pip tapped the keypad. Android checked 63 locally against the populated result field. |
| [Draw a hummingbird at a flower](media/ink.gif) | Pip drew 29 strokes and reported a successful save. |
| [Draw a little rocket](../website/assets/stop.mp4?raw=true) | The harness paused planning, then stopped it. No drawing started afterward. |

The first walkthrough exposed a missed Calculator result. The app treated the populated result as private, so the model could not see it. The second run used a single on-device comparison against the expected numeric result. The editor contents stayed out of the model request.

The recording build allowed capture of the overlay on this test phone. Normal builds protect the overlay from capture. [Caramel-2 by Cloudy](https://github.com/naklecha/caramel-2) supplied synthetic audio to [Android speech recognition](https://developer.android.com/reference/android/speech/RecognizerIntent#EXTRA_AUDIO_SOURCE). The microphone, personal account sign-in and Gemini Nano inference were outside this test.

## Drawing in a second app

On a physical Pixel 8a running Android 15, the test selected a server and a model through the picker and went Home. The only request was *“Draw a mountain cabin and pine trees on the canvas in Slate.”* Pip opened Slate, found its canvas and proposed 24 strokes. The harness approved that one edit. It supplied no coordinates.

Slate is a separate test sketchpad. It draws only the touch events it receives. It recorded all 24 strokes, 908 movement and lift samples and zero cancellations. The [30-second portrait cut](../website/assets/24-strokes.mp4?raw=true) shortens entry and waiting. From the first stroke to the last, the drawing runs at its original speed. The counter follows Slate’s pen-lift times.

For an external canvas, Pip reports that Android sent the strokes and asks you to check the canvas. Other apps can interpret gestures differently.

## Signed preview

A separate run used a signed preview with capture protection on a physical Pixel 9. From Home, Pip visited Alarm then Timer, entered 11 + 11 in Calculator, checked 22, searched Google for quokka and drew a 32-stroke otter holding a flower. The test also stopped an outstanding request and checked pause, resume, model changes, screen access and drawing cancellation.

An earlier run stopped when Clock added a weather row and when Calculator’s plus key looked like an edit. Pip now waits for the screen to settle and checks new rows before planning again. Plus is a navigation tap only on a recognized keypad during a calculation. The final build also handles a Clock permission difference found on an Android 16 emulator.

## Additional checks

The following checks used an Android 15 emulator. They also cover changes made after the physical recording.

- A live model searched for other words, switched between Clock tabs, used Android Files and entered repeated digits in a separate test calculator.
- One request searched Google for glass frogs and opened Stopwatch in Clock. Reversing the order exposed a bug in later searches. After the fix, Pip recognized Timer was already selected and searched Google for leaf sheep without asking again. The same goal also passed from a different starting tab. A later public search needs a named site and the requested topic.
- Google exposed both a clickable card and a readable title for giant anteaters. The agent originally failed to confirm the result. With the updated instructions, the model quoted the title and Android verified it. An unselected button alone still cannot establish completion.
- A Qwen vision model used optional app-window images to reach Stopwatch. Screen capture was off in the Pixel walkthrough.
- A separate test app received 26 pen gestures for a cabin and trees. Obstructing the canvas, showing a keyboard or stopping during a pending check blocked subsequent input.
- Controlled model replies tried to fill the wrong search field, act on a changed page and report the wrong selected tab. Pip rejected each attempt. Verification and consent pages stayed out of model requests.
- The emulator’s YouTube app returned a server error. The same query opened in the default browser. Pip stopped at Chrome’s first-run consent screen. A YouTube results page remains unverified there.

## Test with your own model

Use a disposable Android 12+ phone with synthetic data, USB debugging and an English UI. Run a model server on your computer that supports Chat Completions and model listing. The example assumes port 8080 and an advertised model ID of `my-model`. Check `adb devices` first and target your test device.

```sh
./gradlew installControlDebug installControlDebugAndroidTest
adb reverse tcp:8080 tcp:8080
```

Enable **Freedive Control** in the phone’s Accessibility settings. Leave Quick navigation enabled and the floating panel closed. The test selects the server through the model picker and enables sharing of visible text. The default test expects Google Clock in English and verifies the Stopwatch page independently.

```sh
adb shell am instrument -w \
  -e class dev.freedive.AgentDeviceTest \
  -e agentPort 8080 -e agentModel my-model \
  dev.freedive.control.test/androidx.test.runner.AndroidJUnitRunner
```

For a different goal, add `-e agentGoal Search_for_wombats -e agentExpected wombat` before the runner. Underscores become spaces. This checks Pip’s reported evidence. Inspect the receiving app too. Use `-e agentVision true` only on a supported test phone with an image-capable model and synthetic screens.

Remove the USB mapping when finished, disconnect the test model and restore the Accessibility setting.

```sh
adb reverse --remove tcp:8080
```

## Repeatable regression suite

Run the [host tests](ANDROID.md#tests-and-packaging) first. The [device workflow](../.github/workflows/android.yml) shows the exact runner arguments. The suite uses simulated speech and controlled model replies to reproduce delays, rate limits, invalid actions and interruptions. Keep real secrets out of test packages and recordings.

[Agent test](../src/androidTestControl/kotlin/dev/freedive/AgentDeviceTest.kt) · [Stop and resume tests](../src/androidTestControl/kotlin/dev/freedive/AgentSessionTest.kt) · [Drawing interruption test](../src/androidTestControl/kotlin/dev/freedive/PipInkGuardTest.kt) · [Evaluation protocol](RESEARCH.md#evaluation-protocol)
