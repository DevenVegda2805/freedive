# Android roadmap

The [practice list](ANDROID.md#try-a-command) and [Playlists demo](ANDROID.md#verify-an-action-across-two-apps) now have Android emulator checks for duplicate targets, stale approvals and verified results. The [offline benchmark](../benchmarks/DEVICE.md#reusing-the-parsed-request-on-android) measures parsing separately from screen updates.

## Next checks

- Repeat the practice list after a cold start on a mid-range phone. Record the Android version and any differences from the emulator.
- Test assistant gestures, missing screen context and voice cancellation on a physical device. Measure time to first feedback and time from Stop to cancellation.
- Check app switching on Android 12, including switches before Playlists finishes responding. Older phones can keep a previous screen's labels visible.
- Freeze an independent set of bilingual requests before the next [comparison](RESEARCH.md#evaluation-protocol). The [existing examples](../benchmarks/README.md) informed the current rules. Keep experimental planners out of the app until they improve coverage without weakening refusals.
