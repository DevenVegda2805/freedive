# Freedive on Android

Freedive understands a small English and Chinese command grammar. It can guide you to a label, open an item in the demo, or ask Android to open an app or Settings page. It does not generate plans, tap arbitrary apps or change settings.

| Debug APK | Device | Capabilities |
| --- | --- | --- |
| typed | Android 8+ | No requested permissions. Local list guidance, follow-ups and confirmed Android handoffs. |
| assistant | Android 12+ | Adds optional microphone access and a user-selected digital assistant for one-screen guidance. Separate application ID ending in .assistant. |

Neither APK requests Internet or an accessibility service. Android and destination apps control their own network access. Both apps are labeled Freedive. Install one at a time for easier testing.

## Build or install

Use JDK 17, Gradle 8.11.1 and Android SDK Platform 35 with Build Tools 35.0.0. Set ANDROID_HOME or use an untracked local.properties file. The first build downloads dependencies. No Gradle wrapper is bundled.

```sh
gradle testTypedDebugUnitTest testAssistantDebugUnitTest assembleDebug
gradle installTypedDebug
# Alternatively
gradle installAssistantDebug
```

GitHub Actions also packages both variants in the **freedive-debug** artifact after the host tests and permission checks pass. Debug keys can differ across builds.

## Try a command

- Tap **Where is Tide?** to highlight the row. **Open it** creates a fresh preview. Confirm once and check for *High water at noon*. Try **珊瑚礁在哪里？** and **打开它**.
- Preview **Open Reef**, then press **Stop**. Repeat with **Change list**, editing, rotating and leaving the app. Each must disable Confirm. With two Tide items, guidance must refuse the ambiguity.
- Try **Open Wi-Fi settings**, **打开相机** or **Open calculator**. Confirm to hand off. Other destinations include Bluetooth, display, sound, battery saver, Android settings, browser, maps and alarms. Availability depends on installed handlers. A handoff cannot prove a downstream change.
- Try **delete Tide**, **open Ti** and **do not open Reef**. No action should be available.

On a fresh English API 35 emulator with the typed APK installed, run `python3 smoke.py`. This uses adb and temporary UI hierarchy dumps on the disposable emulator. No bridge is required for normal use.

## Optional assistant

1. Launch the assistant build. Tap **Speak** to request microphone access. Tap again and say “Open camera”. Only a final transcript can produce a preview. Stop cancels listening. Recognition times out after 12 seconds. If your device has no on-device speech engine or language pack, type instead.
2. To try cross-app guidance, tap **Choose digital assistant**. This changes your default assistant only if you accept Android’s prompt. Use the system assistant gesture on a non-sensitive screen with a distinct label, for example Settings. Enable screen context in Android if required.
3. Type or speak “Where is Display?” using a label visible on your device. The guide marks an approximate rectangle on the snapshot. Stop closes the guide. Interact with the underlying app yourself. Invoke again after any screen change.
4. Restore the previous assistant under Android’s default apps settings. Microphone access can be revoked independently.

Android may expose app text and layout to the selected assistant. Freedive disables screenshot context and uses a single assist structure in memory. It skips editable, blocked and transformed subtrees and declines multi-window snapshots. Some apps omit labels. Coordinates can be inaccurate with custom layouts, keyboards or scrolling. The session clears on dismissal or after 45 seconds. No screen text becomes an instruction.

The guide over another app only finds labels. Confirmed handoffs and “Open it” are confined to the main activity. Voice, assistant role selection and highlight alignment require device testing. No learned model is bundled.
