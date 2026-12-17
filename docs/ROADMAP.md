# Android roadmap

The [v0.2.1 prerelease](https://github.com/LarryWg/freedive/releases/tag/v0.2.1) is **emulator-tested only**. [Control](control-commands.md) adds foreground actions, short sequences and an optional [model client](custom-models.md). [Typed and Assist](ANDROID.md) keep their offline permission sets. The [Android timing test](../benchmarks/DEVICE.md) measures the command parser separately from drawing or switching apps.

## Next milestone: finish a goal without a script

In the synthetic Playlists app, ask “How long is Sea Glass?” without naming any controls. Start once on the list and once with Search already open. The assistant should choose only the steps still needed and read **4:08** from the matching row. Change the duration in a test fixture and the answer must change with it. This is a proposed test, not a claim about the prerelease.

Start with read-only tasks in our own apps. Check that the assistant accepts corrections, abandons stale work and places notes without covering the target. Use the [same scenarios](RESEARCH.md#goal-level-tests) for local rules and model suggestions before expanding what can run without review.

## Before a stable release

- Install the signed build over the previous version on physical phones. Test Typed at the Android 8 minimum and Assist and Control on Android 12 and a recent Android version. Include a mid-range device. Record the model, Android version, time to first feedback, battery use and sustained thermal behavior.
- Check the real microphone, missing speech packs, assistant gesture, foreground interruptions and recognition errors. Check that Stop blocks both queued and late results. Test language switching, large text, a right-to-left keyboard and both orientations.
- Use [Playlists](ANDROID.md#verify-an-action-across-two-apps) with synthetic data. Check the search result, an already filled editor, duplicate controls and edits during review. Switch apps during capture, after marking a label and while waiting for the next action. Check that no stale action runs on return.
- Record where manufacturers limit Accessibility or on-device recognition. Keep models optional. Add new [blind evaluations](RESEARCH.md#evaluation-protocol) before promoting any planner or expanding immediate actions.

## Longer-term work

Evaluate screen understanding on views that lack accessible names. Any new data source needs clear consent, a way to stop capture and a test for protected windows. Compare useful task completions, incorrect actions, refusals and latency on the same screen states. Keep device-specific findings separate from the [synthetic model results](../benchmarks/CONTROL.md).
