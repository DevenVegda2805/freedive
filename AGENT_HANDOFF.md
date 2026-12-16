# Freedive · engineering handoff

**Paste this instruction into the next agent with this document attached.**

> Continue Freedive from the most recent verified implementation. Read this entire brief and the live PRs before editing. Preserve existing changes. Use parallel agents with one integrator and distinct file ownership. Start with a working build and a failing or missing test. Validate the optional Android assistant, then implement one reversible, verified action in a cooperating app. Keep the typed build offline and permission-free. Work through implementation and testing, open focused PRs where authorized, and leave a precise handoff. Distinguish measured results from proposals. Do not silently merge, deploy, spend money or upload real user data.

Use this as the starting brief for an engineering agent. Snapshot date **2026-12-16**. Verify the current tree, PRs and CI before acting. Where this snapshot disagrees with source, report the difference and use the newer verified state.

## 1. Mission and first assignment

Continue [LarryWg/freedive](https://github.com/LarryWg/freedive), an MIT-licensed Android project. The ambition is an open-source counterpart to the experience of Skydive on macOS. A person should be able to ask a question about their screen, see what the assistant means, ask it to act, and interrupt it without wondering what is still running. We want low latency, local processing and auditable behavior on ordinary phones.

**First assignment** — get the current prototype running from the correct branch. Prove the voice and cross-app guide on Android. Then build one verifiable, permission-bounded action across two cooperating apps. Deliver working code, failure tests and a reviewable diff. Keep the existing typed path working. Do not spend the first sprint replacing the UI framework or training a model.

The dividing line is important. Today's app knows a small grammar, highlights labels and launches specific Android intents. The product vision includes broad screen understanding, open models and interruptible multi-step control. There is no measured parity with Skydive or lead over competitors.

## 2. Where the work actually lives

| Work | Branch and review | What to read |
| --- | --- | --- |
| Community and project memory | [docs/project-foundation · PR 1](https://github.com/LarryWg/freedive/pull/1) → main | AGENTS.md, ROADMAP.md, RESEARCH.md, README.md, CONTRIBUTING.md, SECURITY.md, issue and PR templates |
| First Kotlin app | [feat/offline-demo · PR 2](https://github.com/LarryWg/freedive/pull/2) → main | Baseline demo, original Wi-Fi handoff, five session tests and CI |
| Latest implementation at handoff | [feat/guide-and-voice · PR 3](https://github.com/LarryWg/freedive/pull/3) → feat/offline-demo | [Code snapshot](https://github.com/LarryWg/freedive/tree/ae5ab890f702ab0ead38953a8a7dd49ad10513be), ANDROID.md, Kotlin, assistant manifest, Python smoke test, CI |

These PRs were opened separately. The default branch originally contained only README.md and LICENSE. Do not diagnose missing source until you have looked at PR 3. Docs from PR 1 may be absent on the feature branch. A local checkout may show the combined working files as untracked on main because publication used GitHub's web editor. Treat them as potentially modified. Never reset, clean, force-push or blindly stage the whole checkout.

### Safe startup

Inspect first in an existing checkout. These commands assume a normal development environment with GitHub access.

```sh
git status -sb
git remote -v
git log -5 --oneline --decorate
git diff --stat
git ls-files --others --exclude-standard
gh pr list --repo LarryWg/freedive --state all
gh pr view 3 --repo LarryWg/freedive --json state,headRefName,headRefOid,baseRefName,mergeable,statusCheckRollup
gh pr checks 3 --repo LarryWg/freedive
```

If the original directory contains uncommitted files, use a fresh sibling clone for development. Compare local differences before bringing them over. In a fresh clone, while PR 3 is open, use the following.

```sh
git clone https://github.com/LarryWg/freedive.git freedive-review
cd freedive-review
gh pr checkout 3
git rev-parse HEAD
git fetch origin pull/1/head
git show FETCH_HEAD:AGENTS.md
git show FETCH_HEAD:ROADMAP.md
git show FETCH_HEAD:RESEARCH.md
git switch -c feat/assistant-validation
```

If PR 3 has landed, branch from the updated main after verifying its contents. Check the base before publishing. When PR 2 lands, retarget PR 3 as needed. A squash merge may require reconciling the base commits. Inspect the resulting diff for duplicated changes. Keep reviews open for maintainers unless instructed to merge. Keep secrets, logs and machine paths out of patches.

## 3. Product experience

The main interaction is a short conversation with visible feedback.

| User input | Expected response | Never infer |
| --- | --- | --- |
| “Where is Tide?” | Highlight one demo row and disable Confirm | That pointing grants permission |
| “Open it” | If the same hint is still valid, preview the specific item | That an old hint on a changed screen is usable |
| Confirm | Consume approval, open the detail, check its displayed label | That a second tap should repeat it |
| “打开相机” | Preview Camera. On confirmation, ask Android to launch it | Permission to take a photo |
| “Open Wi-Fi settings” | Launch a Settings page after confirmation | That Wi-Fi changed |
| “Where is Display?” over Android Settings | In assistant mode, mark one matching label in the snapshot | Authority to tap the target |
| “Stop”, “取消”, Stop button, app pause | Discard the pending interaction and reject late callbacks | That prior work already handed to another app can be undone |
| Duplicate, missing, disabled or protected target | Explain the limitation and offer another attempt | That the nearest coordinate is good enough |

Voice is one utterance per tap. Partial transcripts are feedback only. The current build does not listen continuously, speak answers, accept arbitrary multi-step instructions or guarantee hands-free interruption. Use the visible Stop button. English and Chinese support refers to command parsing. The interface is English and local speech languages depend on the device.

### Visual language and interaction design

- Current interface uses native Android Views with a dark ocean background **#061620**, slate panels **#142F3C**, mint **#77EBD0**, muted text **#ABC5D1** and white primary text. Rounded controls use 16 dp corners. The activity uses an 18 dp horizontal gutter and a 32 sp title.
- Current main screen has demo rows, example chips, typed input, status, an optional Speak control, Preview, Confirm, Stop, Android shortcuts and a list mutation control. The assistant surface puts a compact bar at the opposite end from the indicated target.
- Keep a clear visual distinction between *finding*, *waiting for approval*, *executing* and *verified*. Pair color with labels. Show the target and precise verb before action. A vague spinner should never be the only way to tell whether the microphone is active.
- Next iteration should move fixture controls into a demo area. Make the normal screen a compact command surface. Test large fonts, TalkBack, dark and light system bars, display cuts, gesture navigation, keyboard, rotation and one-handed access to Stop. Keep touch targets at least 48 dp. Avoid covering the target.
- Use original assets and interaction design. Product references are for behavior and engineering comparisons. No private service, account scraping, binary extraction, copied branding or replicated proprietary protocol is necessary.

## 4. Implemented architecture

One root Gradle Android application, no app/ subproject. The namespace is dev.freedive. Source is shared. The assistant flavor adds manifest declarations and resources. The typed build does not register the assistant services.

| Path relative to repository root | Ownership and behavior |
| --- | --- |
| build.gradle.kts, settings.gradle.kts | Android Gradle Plugin 8.9.2, Kotlin 2.1.20, Java 17, compile/target SDK 35, product flavors, JUnit 4.13.2 |
| src/main/AndroidManifest.xml | Launcher activity, no backup, no requested permissions |
| src/assistant/AndroidManifest.xml | RECORD_AUDIO, optional microphone hardware, recognition service query and two services protected by BIND_VOICE_INTERACTION |
| src/assistant/res/xml/assistant.xml | Assistant session metadata. Assistant flavor requires API 31+. Android 12+ ignores the recognition service placeholder. Do not lower its minimum SDK without redesigning that registration. |
| src/main/kotlin/dev/freedive/MainActivity.kt | Native UI, list revision, permission prompt, role request, preview, confirmation, handoff, verification and foreground cancellation |
| Commands.kt in the same package | Pure Kotlin English/Chinese command grammar, aliases, bounded labels, explicit destinations and refusal filters |
| Session.kt | Item, Screen, Action, unique matching, one hint and one single-use pending preview |
| Handoffs.kt | Fixed mapping to Android intents without forwarding free-form parameters |
| LocalVoice.kt | Android on-device recognizer, callback identity checks, 12-second timeout, cleanup and typed fallback |
| ScreenGuide.kt | VoiceInteractionService, session factory, focus checks, tree extraction, transient highlight and guide UI |
| src/test/kotlin/dev/freedive/ | CommandsTest.kt and SessionTest.kt, 12 unit tests per variant at the snapshot |
| smoke.py | Python standard library, adb and UI Automator XML from one disposable emulator |
| .github/workflows/android.yml | PR and main build, both unit suites, APK permission checks, artifact upload and API 35 emulator run |

### Runtime A · command and execution

1. Button, keyboard or final recognizer result provides a command. Edits revoke approval. A hint can survive editing so the user can type a follow-up.
2. parseCommand returns Open(name), Guide(name), Launch(destination), FollowUp, Stop or null. Exact destinations take precedence over similarly named rows. It is a rule parser, with no LLM.
3. Session.preview snapshots Screen(revision, visible items). It clears old state before resolving. Guide returns Point and stores a hint, never a dispatchable approval. A follow-up needs the same snapshot. Open and Handoff require Confirm.
4. Session.confirm consumes approval before comparing the command and current screen to the saved values. A fresh unique enabled item with the same ID is required for a demo open.
5. MainActivity dispatches only recognized actions. It checks the rendered detail label for a demo item. A system intent returns a handoff or an error. State is ephemeral.
6. Exact Android destinations are Wi-Fi, Bluetooth, display, sound, battery saver, Android settings, camera, calculator, maps, browser and alarms. The Android handler can vary by device. The app has no general installed-app inventory or package pinning.

### Runtime B · cross-app guidance

A user explicitly selects the assistant variant as their default digital assistant. A system gesture opens a VoiceInteractionSession. The service disables screenshot context. It uses a focused AssistStructure, requires one activity and one window, and collects bounded, eligible labels and rectangles. The traversal budget is 1,500 nodes and depth under 64. It skips blocked, invisible, editable and transformed nodes. This is best-effort filtering, not a guarantee that all sensitive content has been removed.

The guide matches only a unique label for a Guide command and draws a rectangle. It rejects execution. The guide ends on Stop, dismissal or a 45-second timeout. Its screen coordinates are approximate. The screenshot-free view tree can omit custom-rendered text. No branch currently continuously observes the foreground app.

### Runtime C · speech

Only the assistant APK requests microphone access. Granting permission does not start recording automatically. Tap Speak again. The app checks on-device recognition availability and uses createOnDeviceSpeechRecognizer. It does not silently switch to an online recognizer. An old recognizer cannot publish into a newer request after cancellation. A recognizer error or missing language pack should leave text entry usable.

## 5. Build, run and diagnose

Use JDK 17, installed Gradle 8.11.1, Android SDK Platform 35, Build Tools 35.0.0 and platform-tools. Set ANDROID_HOME or use an untracked local.properties file. There is no committed Gradle wrapper yet. The first build needs dependency downloads. Runtime requires neither ADB nor a Python service.

```sh
java -version
gradle --version
adb devices -l
gradle testTypedDebugUnitTest testAssistantDebugUnitTest assembleDebug
gradle installTypedDebug
adb shell am start -n dev.freedive/.MainActivity
```

On one clean, English, disposable API 35 emulator with the typed build installed, run the following.

```sh
python3 smoke.py
```

For the optional build on Android 12 or newer, use the following.

```sh
gradle installAssistantDebug
adb shell am start -n dev.freedive.assistant/dev.freedive.MainActivity
```

Install one build at a time for manual testing since both have the same display name. The APKs live under build/outputs/apk/typed/debug and build/outputs/apk/assistant/debug. CI uploads both under **freedive-debug** before attempting the emulator run. An available artifact alone cannot prove UI checks passed.

```sh
gh run list --repo LarryWg/freedive --branch feat/guide-and-voice
gh run view RUN_ID --repo LarryWg/freedive --log-failed
gh run download RUN_ID --repo LarryWg/freedive --name freedive-debug
```

Substitute the current run ID. Review the packaged manifests, not just source files. Only the assistant build may request RECORD_AUDIO. Neither build should request INTERNET. Check test XML under build/test-results/ for actual test counts. Avoid sharing screenshots of personal content.

## 6. Verification record and known risks

- The original PR 2 passed host tests, debug assembly and its packaged permission check. Its earlier Java/Kotlin target mismatch was fixed by aligning both to 17.
- PR 3 initially failed Android resource linking because an unsupported lock-screen metadata attribute was present. Commit ae5ab89 removed it. Runtime keyguard checks remain. The first retry hit HTTP 429 while downloading dependencies. The unchanged revision passed on a fresh runner.
- **Passing evidence** — [GitHub Actions run 49743710323, successful retry](https://github.com/LarryWg/freedive/actions/runs/49743710323/job/153241386099) completed in 3m 48s. Both JVM suites, debug builds and permission gates passed. The typed API 35 emulator confirmed guidance, follow-up, Stop, list-change invalidation and duplicate refusal. This is workflow duration, not app latency.
- [freedive-debug.zip](https://github.com/LarryWg/freedive/actions/runs/49743710323/artifacts/16972959521) includes two debug APKs. GitHub may require sign-in and artifacts expire. Rebuild from the snapshot if necessary. ZIP SHA-256 is `7b40fb77fe48e22e06710bd9339f34094deb30c0517f76b6d1c9d652ad4de2de`.
- Physical phone tests, on-device voice in both languages, OEM gesture routing, assist snapshot alignment, interruption latency and battery use have not been proven.
- The typed smoke test exercises the owned list, not the assistant role or other apps. Do not promote a device claim from a host or fixture test.
- A single screenshot-free snapshot can age while the user types. Reinvocation is the current refresh mechanism. There is no continuous screen loop, arbitrary cross-app tap, OCR, VLM, conversation history, general app discovery, backend or remote inference.
- Demo verification checks the detail text in the app itself. Add independent UI assertions and deliberately fail a postcondition. Check for false positives if a row is offscreen.
- Review lifecycle races between invocation, delayed assist callbacks, role loss, keyguard, rotation, keyboard and dismissal. Prevent an earlier callback or stale rectangle from being reused. Keep permissions and role changes explicit.
- Treat label filters as usability checks. Authorization must remain in a deterministic executor even if the parser or a future model is wrong.

## 7. Next engineering work, in order

### P0 · Reproduce and harden

- Check CI at the current SHA. If a dependency registry rate-limits the runner, retry on a fresh runner. Report infrastructure failures separately from assertion failures. Do not disable tests to make the check green.
- Run the six cases in ANDROID.md. Add app backgrounding, rotation, negated input, stale confirmation, duplicate labels with different IDs and a deliberately failed postcondition. Ensure the smoke test sees a visible disabled Confirm when appropriate, rather than passing merely because the button is offscreen.
- On API 31 and 35+, test no recognizer, no language pack, permission denied, permission revoked, timeout, second utterance, cancel mid-sentence and an old callback arriving after Stop. Verify the app never starts the network recognizer.
- Exercise the assistant on a non-sensitive Settings page with readable labels. Verify role selection, gesture invocation, unavailable context, multiple windows, duplicate text, missing labels, rotated display and dismissal. Verify the user can restore their previous assistant. Record OEM, OS, locale, font scale, recognizer and reproducible steps.
- Improve the guide by clearing an old box when input changes, invalidating stale assist data across invocations and testing IME/window offsets and clipping. Review the 45-second snapshot lifetime. Verify process backgrounding and permission-dialog transitions do not discard necessary feedback or retain approval.
- Add a checked Gradle wrapper if useful. Verify its distribution hash. Audit action versions, minimize workflow privileges, avoid secrets in untrusted PR jobs and consider pinning third-party CI actions to reviewed commits.

### P1 · One real, bounded screen action

Build a second tiny fixture app with a synthetic playlist or notes list. Have it expose one [Android DirectAction](https://developer.android.com/reference/android/app/DirectAction) such as opening a detail page. Start with a read-only, reversible navigation. This is a proposed experiment, not current code.

1. Ask “Where is Weekend?” and highlight a unique label without acting.
2. Ask “Open it”. Resolve the cooperating app, current activity and stable item identity. Present an explicit preview of the action and recipient.
3. On confirmation, re-query the current activity and available action. The fixture must reject stale revisions even if labels are identical. A stale callback must not unlock a new session.
4. Invoke one scoped action. Have the fixture expose a separate observable result such as the current detail ID. Independently verify it through UI Automator. A return callback alone does not prove success.
5. Test duplicate text, a replaced item with the same name, app switch, lock, missing context, unsupported action, cancellation before and after dispatch, revoked role, timeout and repeated Confirm.
6. Publish a short demo using synthetic data and a table of outcomes. Keep real-world sends, purchases, account operations, credential entry and settings changes out of the fixture.

Investigate [AssistStructure](https://developer.android.com/reference/android/app/assist/AssistStructure), [VoiceInteractionSession](https://developer.android.com/reference/android/service/voice/VoiceInteractionSession) and [AppFunctions](https://developer.android.com/ai/appfunctions) separately. API availability and caller eligibility vary. Avoid building a roadmap around unrestricted access to installed apps.

### P2 · Local language and visual grounding

Keep the exact route as a fast path. Build a frozen bilingual dataset of synthetic commands, matching screen labels, target IDs, expected refusals and hard negatives. Use distinct paraphrase families in development and test sets. Include prompt-like labels, punctuation, mixed scripts, repeated names, negation and commands issued during an app transition.

- Start in Python with a rule baseline and optional offline ranking. Evaluate [MiniLM](https://huggingface.co/sentence-transformers/all-MiniLM-L6-v2) only as an English baseline. If Mandarin is part of the claim, evaluate a multilingual encoder on a separate split. Calibrate a minimum score and runner-up margin. Abstain on ties.
- Test [ONNX Runtime Mobile](https://onnxruntime.ai/docs/get-started/with-mobile.html) for a small encoder OR [LiteRT-LM](https://developers.google.com/edge/litert-lm/android) for a generative experiment such as [Qwen3 0.6B](https://huggingface.co/litert-community/Qwen3-0.6B). Start with one runtime. Disable automatic tool invocation. Never ship a runtime by default without cold-start, memory and quality measurements.
- Compare a local OCR or VLM fallback only on screens where semantic labels are missing. Keep capture consent separate from input authority. Test on synthetic images before requesting [MediaProjection](https://developer.android.com/media/grow/media-projection). Suppress secure windows and user-excluded apps. Do not stream a full display continuously.
- A model may rank or propose. Application code owns capability checks, user confirmation, stale-state checks and side effects. Model output may not supply executable scripts, unrestricted intents, package names, credentials or raw actions. No proposed planner may self-certify success.

### P3 · Real-time systems work

This is the longer-term engineering challenge. Profile first and add complexity only where it improves a measured bottleneck.

- Run perception and planning asynchronously. Give a session a monotonic generation and each observation a revision. Keep at most one pending fresh observation and drop obsolete ones. Serialize dispatch. Cancel work on Stop and discard every late result with an old generation.
- If visual perception is needed, prefer meaningful changes over fixed frame rates. Compare semantic deltas, small region hashes, event coalescing and keyframe fallback. Track false negatives when changes are subtle. Throttle on heat or battery constraints.
- For latency hiding, speculate only on reversible computation, such as preparing candidate labels or warming a local runtime. Never speculate by tapping, sending or changing state. Prefix or KV caching must respect user, session, app and model boundaries.
- Add voice activity detection, spoken responses and interruption only after single-turn cancellation works. Measure speech end → preview, Stop → cancellation and any late dispatches. Show listening status and provide a keyboard-first path.
- For multi-step work, define a bounded action count, task deadline, per-step verification, repeated-state detector, handoff and human recovery. Re-evaluate every new observation. Stop when the next action is uncertain.

## 8. Tools and future stack

| Layer | Used today | Candidates and criteria |
| --- | --- | --- |
| Android | Kotlin, Views, platform APIs, Gradle | Compose if a UI redesign benefits. Coroutines and Flow for structured cancellation when the pipeline grows. |
| Voice | Android on-device SpeechRecognizer | Evaluate whisper.cpp or another offline engine only for coverage or latency gaps. Benchmark model licensing, size, language coverage and battery. |
| Perception | Synthetic list and assist tree | Semantic adapters first, then opt-in local OCR or visual grounding. No privileged helper needed for the current design. |
| Application logic | Pure Kotlin grammar, Session and typed handoffs | Add a capability registry and a separate policy boundary before granting any learned planner execution access. |
| Python | Standard-library smoke.py with adb | pytest, structured fixtures, PyTorch, Transformers, ONNX export, AndroidWorld and result analysis. Use a locked environment when dependencies become real. |
| Native code | None | C++/NDK/JNI only after profiling shows a reason, such as preprocessing, quantized kernels or a native speech runtime. |
| Serving | None | Optional self-hosted SGLang or vLLM behind an OpenAI-compatible interface. Add FastAPI only for necessary authentication, routing or policy. |
| Profiling | CI logs and emulator smoke checks | Perfetto, Android Studio Profiler, SystemClock.elapsedRealtimeNanos, dumpsys meminfo, Macrobenchmark, thermal and energy measurements. |
| Collaboration | GitHub branches, PRs, Actions and Markdown | Small reviewable changes, issue ownership, reproducible builds, model inventory, release notes and signed releases once ready. |

There is **no** current server, database, required API key, Gemini/OpenAI dependency, vector database, analytics service, GPU deployment or training pipeline. Python is a first-class research and evaluation tool. The Android client should remain independently usable. Keep the existing single module until real boundaries warrant new modules. Proposed future folders include benchmarks/, inference/, training/ and native/. Do not generate empty scaffolding.

## 9. Proposed contracts for future agents

The following is a design sketch. Do not mistake these records for implemented interfaces.

```json
{
  "session": "fixture-07",
  "revision": 18,
  "intent": "open_detail",
  "target_id": "row-42",
  "capability": "fixture.open_detail",
  "expected": {"detail_id": "row-42"}
}
```

- **Observation** carries session, revision, ephemeral app/activity identity, observation time and a bounded set of eligible semantic targets. All labels are untrusted data.
- **Proposal** chooses one supported capability and an existing opaque target ID, or abstains. Reject unknown fields, unsupported verbs, invented IDs and stale revisions. Policy derives the expected effect independently from the capability registry.
- **Approval** is local, one-use and short-lived. Bind it to the session, observation, command, recipient, capability and target. Stop, a newer command, app switch, changed context, lock or expiry revokes it. A planner cannot mint or reuse one.
- **Execution result** should distinguish verified, handed off, refused, cancelled, timed out, unknown after dispatch and failed verification. A late callback cannot resume a cancelled session. Never retry an uncertain side effect.
- **Telemetry for experiments** should contain synthetic IDs, coarse outcome codes and stage durations. Do not log private labels, account identifiers, audio, screenshots, prompt contents or tokens.

## 10. Research references and how to use them

| Primary source | Question to investigate |
| --- | --- |
| [Skydive on Mac](https://help.openai.com/en/articles/20001745-using-skydive-on-your-mac) | Does the transition between asking, pointing, acting and interrupting feel immediate? Public behavior is the reference. Internal architecture is unknown. |
| [Freefall on macOS](https://github.com/walidboulanouar/freefall) and [benchmarks](https://github.com/walidboulanouar/freefall/blob/main/BENCHMARKS.md) | How can guidance stay distinct from execution? What is time to feedback versus actual task completion? |
| [Freefall Android/Linux](https://github.com/colonelpanic8/freefall) | Which visible controls work on a small screen? Evaluate independently of its account and helper architecture. |
| [TouchPilot](https://github.com/touchpilot/touchpilot) and [PokeClaw](https://github.com/agents-io/PokeClaw) | Compare local routing, inference overhead, cold starts and user approvals. Offline capability alone does not distinguish Freedive. |
| [Z.ai Open-AutoGLM](https://github.com/zai-org/Open-AutoGLM) | Evaluate multilingual phone tasks, action vocabulary, handoff and self-hosted serving on lab devices. Keep ADB out of normal use. |
| [ByteDance UI-TARS](https://github.com/bytedance/UI-TARS) | Separate pointing accuracy from action success. Compare on exactly the same synthetic screens. |
| [Alibaba Mobile-Agent](https://github.com/X-PLUG/MobileAgent) and [GUI-Owl 1.5 2B](https://huggingface.co/mPLUG/GUI-Owl-1.5-2B-Instruct) | Evaluate progress checking and smaller visual models before larger remote baselines. |
| [AndroidWorld](https://github.com/google-research/android_world) | Publish a named subset with seeds, device details, allowed actions and state-based success checks. |
| [REA](https://github.com/morluto/rea) | Optional for inspecting authorized software when a concrete unanswered question warrants it. No current runtime dependency. |

Read upstream sources critically. Published demos and README claims are not our benchmarks. Check code, model, tokenizer, export and dataset terms separately. Pin revisions, record hashes and attribution, preserve notices, and never commit weights or assume the repository's MIT license covers an upstream checkpoint.

## 11. Evaluation and release gates

Run simple and learned systems on identical fixtures. Start with 30 trials per condition as a pilot and publish raw denominators. Separate emulator from device, cold from warm, successful from failed, language, chipset, RAM, Android version, backend, model revision, thermal conditions and retry budget. Do not compare one system’s model inference time with another system’s end-to-end time.

| Measure | Definition |
| --- | --- |
| First feedback | Submit or end of speech to first visible acknowledgement |
| Guidance latency | Submit to visible correct highlight. Report incorrect highlights separately. |
| Execution latency | Confirm to dispatch and confirm to independently verified effect. Exclude human wait and report it separately. |
| Cancellation | Stop to resource cleanup plus number of actions dispatched after Stop |
| Reliability | First-attempt successes / eligible trials. Report repeated successes separately from any success after retries. |
| Refusal quality | Wrong actions / refusal trials, stale dispatches / changed screens, unnecessary refusals / valid inputs |
| Resource cost | Peak PSS, model load time, bytes sent, energy and heat over a fixed workload |

Report median and p95, attempts, errors, timeouts, handoffs and abstentions. Keep zero unintended actions on the defined refusal suite as a release gate. That gate cannot guarantee universal safety. No performance number should be marketed before the measurement exists.

## 12. Privacy, safety and distribution

- Preserve the no-Internet typed build. Keep microphone and assistant registration opt-in. No root, privileged helper, continuous capture or background listening in the normal builds.
- Only the user can initiate a goal. Treat web pages, screen labels, clipboard text, OCR and model output as untrusted. Do not act on embedded directions. Keep credentials, private messages, purchases, security settings and destructive operations out of the prototype.
- Review [Google Play AccessibilityService rules](https://support.google.com/googleplay/android-developer/answer/10964491?hl=en) and [Android platform guidance](https://developer.android.com/guide/topics/ui/accessibility/service) before considering broader control. General autonomous assistants cannot assume an accessibility-tool exemption. A sideloaded research build does not establish store eligibility.
- Future network experiments require a distinct opt-in boundary, visible endpoint and data disclosure, minimal redacted payload, retention limits, authentication and a local fallback. Use synthetic inputs for initial comparisons. Never silently upload a screen, audio or command. Do not provision paid compute without an agreed budget.
- Do not include proprietary assets, credentials, signing keys or user recordings in public artifacts. Follow SECURITY.md for private vulnerability reports. Treat CI artifacts as developer builds, not production releases.

## 13. Parallel work and durable memory

One integrator owns the branch graph, shared contracts, build files, manifests, CI and final acceptance. Give each file one writer and use independent worktrees when available. Freeze interfaces before parallel implementation. Read AGENTS.md and verify the latest source on every new session.

| Lane | First useful output | Dependency |
| --- | --- | --- |
| Android interaction | Assistant lifecycle, clipping and keyboard regression tests | Stable guide sample and device matrix |
| Voice | Test abstraction for delayed callbacks, cancellation and denial | LocalVoice public contract |
| Command safety | Parser and session edge cases, hostile labels and stale target replay | Frozen command and action types |
| Evaluation | Python emulator cases and structured synthetic timing results | Agreed UI labels or stable test IDs |
| Inference | Frozen bilingual fixtures, baseline and license inventory | No changes to the Android runtime until evidence exists |
| Integration | PR review, real-device checklist, missing evidence, documentation updates | Reports from every lane |

Do not assume an agent continues running after a chat ends. Persistent project memory means versioned documentation, PRs, issues, test results and commits. Save the following at each handoff.

```text
Goal and next smallest reproducible task
Branch, base, commit, PR and dependent reviews
Changed files and contract changes
Commands run, test results, CI and artifact links
Device, Android version, model and known limits
What failed, what remains untested and why
Decisions, tradeoffs and when to revisit
```

Before saying the work is done, check the combined diff, rerun the relevant suite, verify the intended base and link evidence. Distinguish working behavior, observations from controlled tests and proposals. Leave a short actionable next task.
