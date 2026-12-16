# Freedive

Freedive is an open-source Android agent for controlling your phone in natural language. The goal is fast, interruptible interaction that keeps screen content on your device.

**First milestone · offline Android prototype.** Type “Open Tide”, review which item Freedive found, then confirm. Now try changing the list between preview and confirmation. Freedive should stop, explain why and let you try again. A correct tap on yesterday’s screen is a wrong tap today.

The prototype targets a small set of English commands on a built-in demo screen and a handoff to Android Wi-Fi settings. General screen control, voice and learned inference are future work. No performance claims yet.

## Why start here?

- **Make the common case cheap.** Match an explicit command to a visible target without starting a model.
- **Show the decision.** Preview the target, allow cancellation and check the screen again before acting.
- **Measure the outcome.** Separate a verified screen change from a request handed to another app. Publish failures alongside latency.

## Project guide

| To… | Start with |
| --- | --- |
| Build the first release or pick up a task | [Milestones and acceptance tests](ROADMAP.md) |
| Coordinate agents and understand the execution contract | [Project memory](AGENTS.md) |
| Compare Freefall, Android agents, runtimes and benchmarks | [Research notes](RESEARCH.md) |
| Open a focused PR | [Contributing](CONTRIBUTING.md) |
| Report a privacy or security concern | [Security](SECURITY.md) |

[MIT license](LICENSE). No account, server, root access or model download is planned for the first demo.
