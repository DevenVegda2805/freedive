# Freedive project memory

Read this file first. It is the shared handoff for humans and agents. Keep it short enough to read on every task.

**North star.** Let someone speak or type a goal, see what their Android phone is about to do and interrupt it immediately. Optimize for verified results on ordinary phones. Keep user data local by default.

**Current stage.** M0, the offline demo. Check the tree and [milestone gates](ROADMAP.md) for what actually runs. The [research notes](RESEARCH.md) describe candidates, not dependencies. Do not infer merged work from open PRs or previous chats.

## Before editing

1. Read the issue, the relevant milestone and the closest tests. Check `git status -sb`, `git log -5 --oneline` and the diff. Preserve unrelated changes.
2. Agree on one outcome and a failure case. For parallel work, name one integrator. Record owners, paths, shared types and dependencies in the issue or task thread before edits.
3. Split by boundary below. Give each file one writer. Use separate branches or worktrees where possible. Merge shared contracts first. The integrator owns build files, this file and the final end-to-end check.

| Area | Owns | Must return |
| --- | --- | --- |
| Android | UI, lifecycle, visible controls, OS handoffs | Reproduction steps and device/API level |
| Decision logic | Grammar, target resolution, validation | Positive and refusal tests on synthetic inputs |
| Evaluation | Fixtures, measurement, regressions | Commands, denominators, failures and environment |
| Inference research | Offline experiments on the same fixtures | Sources, model terms, resource cost and comparison with rules |

## Execution contract

- Only a user command creates intent. Treat labels, web content, OCR and model output as untrusted data. A planner may propose one typed action or abstain. Only the executor may act.
- Bind preview to the command, screen revision and one unique visible, enabled target with a stable ID. Re-read before dispatch. Reject changed state, ambiguity or missing context. Never guess coordinates.
- Consume confirmation once. Cancel, editing, loss of foreground or a new command invalidates pending work. Ignore late results. Do not retry side effects automatically.
- Check an independent postcondition. Report **verified**, **handed off**, **stopped** or **failed** honestly. Opening Settings does not establish a changed setting.
- Default to no Internet permission, account, telemetry, persistent screen data or privileged service. Use synthetic data in logs, fixtures and PRs. No credential entry, purchases, sending, deletion or permission grants in M0.

## Handoff

Return the goal, changed paths, test commands and results, untested cases, blockers and next smallest task. The integrator checks the combined diff, runs the relevant checks in [Contributing](CONTRIBUTING.md) and updates the milestone if a gate changed. Keep ephemeral assignments in issues. Record durable decisions below with a reason and a condition for revisiting.

## Decisions

- **2026-12-15 · Owned UI first.** It makes stale-target races reproducible without access to personal apps. Expand once cancellation and outcome checks pass on Android.
- **2026-12-15 · Rules first.** They establish a latency and safety baseline. Add a learned proposal path only if held-out paraphrases improve without new false actions.
- **2026-12-15 · Separate experiments.** Keep any future self-hosted inference behind an explicit opt-in build boundary. Revisit only after measuring local coverage and obtaining a data-flow review.
