# From a safe tap to a real-time Android agent

Use these gates to decide what to build next. A proposal is not a shipped feature. Mark a gate complete only with a merged change and evidence.

The typed APK owns the M0 gate. A parallel [assistant experiment](https://github.com/LarryWg/freedive/pull/3) brings forward a limited M1/M2 test of screen labels and speech. Its microphone permission and user-selected role stay separate from the typed APK. It does not complete the physical-device or learned-planner milestones.

## M0 · Prove the loop offline

Build a native Android screen with a small synthetic list. A developer should be able to demonstrate a successful action and a prevented mistake in under a minute, in airplane mode.

| Starting point | User action | Observable result |
| --- | --- | --- |
| One Tide item | Type “open Tide”, preview and confirm | Detail view identifies Tide. Report verified only after checking the result. |
| Preview visible | Change the list, then attempt to confirm | No old target opens. Request a fresh preview. |
| Two Tide items | Ask to open Tide | No dispatch. Explain the ambiguity. |
| Preview visible | Cancel, edit, rotate or leave the app | Old approval cannot be used. |
| List visible | Ask for a missing item or “delete Tide” | No action. Show supported examples. |
| Android device | Preview and confirm “open Wi-Fi settings” | Hand off to Settings or explain unavailability. Never toggle Wi-Fi. |

**Exit criteria**

- [ ] A clean checkout builds a debug APK and runs host tests in CI.
- [ ] A reviewer runs every row on an emulator or phone, records the API level and repeats after a cold start.
- [ ] The packaged manifest has no Internet, screen capture, microphone or accessibility service access. The demo works offline without root or ADB at runtime.
- [ ] A failed verification cannot report success. Every refusal case above yields zero unintended actions.

## M1 · Measure and widen coverage

1. **Evaluation** — automate the table with Android UI Automator. Introduce reordered lists, disabled targets, lookalike labels, negations and hostile text. Include a deliberately failed postcondition.
2. **Android** — add a second cooperating test app. Prototype a user-invoked assistant session with a semantic action offered by that app. Test missing or protected context and app switches. Keep an ordinary intent fallback where appropriate.
3. **Inference** — use the same action types for a local paraphrase ranker in suggestion-only mode. Compare against the rules on a frozen split. Keep the model out of the default APK until the [evaluation protocol](RESEARCH.md) shows a benefit.

The lanes can run in parallel once the M0 action and result types are stable. Join them in a single demo with a visible Stop control, a stale-result test and a published device report.

## M2 · Interruptible perception and voice

Sample changed screen regions only with explicit consent. Prefer semantic targets. Evaluate local vision when semantic coverage fails. Coalesce old observations, attach a session and revision to each proposal and serialize dispatch. Test cancellation during inference and app switching before expanding the action set.

Add push-to-talk before continuous speech. Measure time to first feedback and time from interruption to cancellation. Compare local inference with a separate opt-in self-hosted build only on synthetic inputs. Evaluate selected AndroidWorld tasks that match supported actions.

**Still open** — which mid-range phone is the reference device, which cooperating app is first, and which distribution channel fits the final permissions? Resolve each with evidence in an issue before treating it as a release requirement.
