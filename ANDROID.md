# Run the offline Android demo

This is a single-module Kotlin application with a synthetic two-item list. It matches a small English grammar locally. It cannot read other apps, operate arbitrary screens, change Wi-Fi or send requests to a model.

## Build

Use JDK 17, Gradle 8.11.1 and Android SDK Platform 35 with Build Tools 35.0.0. Set ANDROID_HOME or use an untracked local.properties file for the SDK path. The first build needs network access for dependencies. The APK requests no permissions. There is no bundled Gradle wrapper yet.

```sh
gradle testDebugUnitTest assembleDebug
gradle installDebug
```

For installation, connect an emulator or development phone running Android 8.0 (API 26) or later. Launch Freedive from the app drawer. Neither a computer nor a network is needed during the demo.

## Check the behavior

1. In airplane mode, type **Open Tide**. Tap Preview then Confirm. Look for the high-water detail and the verified status. Confirm must disable itself.
2. Preview **Open Reef**. Add a second Tide. The old preview must expire even though Reef still exists.
3. Try **Open Tide** with both items present. The app should explain the duplicate and block confirmation. Remove the duplicate.
4. Preview **Open Reef** again. Test Cancel, editing, rotating and leaving the app separately. None should preserve approval.
5. Try **delete Tide**, **open Ti** and **do not open Reef**. None should execute.
6. Confirm **Open Wi-Fi settings**. Expect the system panel or an unavailable message. Return without changing settings. A handoff cannot prove that a setting changed.

Repeat after a cold start. Report Android version, device and any unexpected actions. Host tests exercise the session logic. They cannot establish that a screen rendered or that the OS accepted an intent.
