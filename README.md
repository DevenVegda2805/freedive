# Freedive

Freedive is an open-source Android agent for controlling your phone in natural language. The goal is fast, interruptible interaction that keeps screen content on your device.

**Try the prototype.** Ask “Where is Tide?” to highlight a row. Say or type “Open it”, then confirm to see the details. Change the list before confirming and Freedive discards the old approval.

[The first Android demo](https://github.com/LarryWg/freedive/pull/2) establishes the offline command loop. [The next prototype](https://github.com/LarryWg/freedive/pull/3) adds English and Chinese commands, Android handoffs and two builds.

| Build | What to try |
| --- | --- |
| Typed · Android 8+ | No requested permissions. Find a demo row or preview “打开相机” to open the camera. |
| Assistant · Android 12+ | Use on-device speech if available. Optionally select Freedive as the digital assistant and ask “Where is Display?” over Android Settings. |

The cross-app guide highlights labels in one snapshot. It cannot tap a third-party app or execute a multi-step plan. See [build and device instructions](https://github.com/LarryWg/freedive/blob/feat/guide-and-voice/ANDROID.md) for limitations. Check PR status before assuming a feature is on main.

## Why start here?

- **Make the common case cheap.** Match an explicit command to a visible target without starting a model.
- **Show the decision.** Preview the target, allow cancellation and check the screen again before acting.
- **Measure the outcome.** Separate a verified screen change from a request handed to another app. Publish failures alongside latency.

## Project guide

| To… | Start with |
| --- | --- |
| Build the first release or pick up a task | [Milestones and acceptance tests](ROADMAP.md) |
| Transfer the whole project to a new agent | [Engineering handoff](AGENT_HANDOFF.md) |
| Coordinate agents and understand the execution contract | [Project memory](AGENTS.md) |
| Compare Freefall, Android agents, runtimes and benchmarks | [Research notes](RESEARCH.md) |
| Open a focused PR | [Contributing](CONTRIBUTING.md) |
| Report a privacy or security concern | [Security](SECURITY.md) |

[MIT license](LICENSE). No account, server, root access or model download is planned for the first demo.
