# Android roadmap

The [practice list](ANDROID.md#try-a-command) and [Playlists demo](ANDROID.md#verify-an-action-across-two-apps) now have Android emulator checks for duplicate targets, stale approvals and verified results. The [offline benchmark](../benchmarks/DEVICE.md#reusing-the-parsed-request-on-android) measures parsing separately from screen updates.

## Next checks

- Repeat the practice list after a cold start on a mid-range phone. Record the Android version and any differences from the emulator.
- Test assistant gestures, missing screen context and voice cancellation on a physical device. Measure time to first feedback and time from Stop to cancellation.
- Repeat the Playlists capture and switching checks on a phone. On Android 12 (API 31), other apps can leave marks visible until Stop or timeout.
- Compare longer spoken requests with the [independent bilingual samples](../benchmarks/FRESH.md). Freeze new examples before each [comparison](RESEARCH.md#evaluation-protocol). Keep experimental planners out of the app until they improve coverage without weakening refusals.
