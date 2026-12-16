# Android roadmap

The [Android guide](ANDROID.md) covers the commands available today. Use its [practice list](ANDROID.md#try-a-command) to check that confirmation works and that a changed target stops the action.

## Next checks

- Repeat the practice list after a cold start on a mid-range phone. Record the Android version and any differences from the emulator.
- Test assistant gestures, missing screen context and voice cancellation on a physical device. Measure time to first feedback and time from Stop to cancellation.
- Exercise the [Playlists demo](ANDROID.md#verify-an-action-across-two-apps) with duplicate labels, changed items and a failed result check. Verify that an old approval cannot open a new target.
- Compare offline suggestions with the [command baseline](../benchmarks/README.md) using the [evaluation protocol](RESEARCH.md#evaluation-protocol). Keep experimental planners out of the app until they improve coverage without weakening refusals.
