# What to verify before a stable release

The current [device evidence](device-testing.md) covers one physical Pixel walkthrough and separate Android regression tests. Use the [evaluation protocol](RESEARCH.md#evaluation-protocol) for repeatable comparisons.

- Install a production-signed build over its predecessor on physical devices. Cover Android 12, a current Pixel and a mid-range phone from another manufacturer. Check larger text, right-to-left input and rotation.
- Exercise ChatGPT and OpenRouter with dedicated test accounts, including revocation and account switching. Test Gemini Nano on phones that report it ready and unavailable. Compare the same tasks with and without optional screenshots.
- Record speech recognition through a physical microphone in quiet and background noise. Check missing language packs, mistaken transcripts and interruption during a slow request.
- Test more drawing apps and brushes. Compare the lines a user sees with the strokes Android accepted. Confirm a floating keyboard, moved canvas and Stop interrupt the next stroke.
- Measure completion rate, false success, time to first action and cancellation latency across repeated runs. Report battery and thermal behavior during sustained use.
- Review the [distribution path](ANDROID.md#publish-an-update) for each Android build before making it available to a broader audience.
