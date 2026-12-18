# Freedive on Android

**The [v0.2.1 GitHub prerelease](https://github.com/LarryWg/freedive/releases/tag/v0.2.1) has emulator testing only.** We also tested the [source build on a Pixel 10 Pro](#pixel-10-pro). The [stable release](https://github.com/LarryWg/freedive/releases/tag/v0.1.0) has no Control APK.

| APK | Device | Capabilities |
| --- | --- | --- |
| `Freedive.apk` | Android 8+ | Type commands, get guidance and local answers, start timers or open Android destinations. No requested permissions. |
| `Freedive-Assist.apk` | Android 12+ | Adds an optional microphone and digital assistant for one-screen guidance. |
| `Freedive-Control.apk` | Android 12+ | Includes Assist. Adds [screen commands](control-commands.md) through an optional Accessibility service and a [model picker](custom-models.md) in source builds. |
| `Playlists.apk` | Android 12+ | Practice a search or a verified handoff with a local, invented song library. No requested permissions. |

The apps have separate package IDs. Only Control requests Internet access. Android and other apps handle their own network use. The interface supports English and Simplified Chinese. See [language examples](languages.md) for fixed commands in 32 languages.

## Pixel 10 Pro

Watch [a Google search from Home (13 seconds)](media/search-from-home.mp4?raw=true) or [three requests in one take (38 seconds)](media/pixel-from-home.mp4?raw=true). Firebase Test Lab recorded both on a physical Pixel 10 Pro running Android 16. The test typed each request into the manta on the launcher and pressed Run. Freedive used Android intents to search Google for axolotl, open Clock and search YouTube for manta rays. The test returned Home between requests. It never opened a destination app or tapped a result.

Both clips play at normal speed. The recording build allowed screen capture of the overlay. The longer run started with YouTube notifications declined. These [direct requests](control-commands.md#search-from-home) use no model.

### Model and screen control walkthrough

We tested Control on a physical Pixel 10 Pro running Android 16 through Firebase Android Device Streaming. Checks covered model selection, request approval, stopping actions and switching apps. Gemini Nano was unavailable on this device. The live model requests used Qwen2.5 1.5B Instruct running on a Mac through llama.cpp and ADB port forwarding.

Watch the [59-second highlights](media/pixel-highlights.mp4?raw=true) or the [full walkthrough (5:03)](media/pixel-tour.mp4?raw=true). A separate recording build allowed screen capture. The videos use scripted taps, sample data, example token prices and simulated speech transcripts. We trimmed pauses and adjusted playback speed. Real microphone input remains unverified.

## Build or install

Download the APKs and `SHA256SUMS` from the [v0.2.1 release page](https://github.com/LarryWg/freedive/releases/tag/v0.2.1). To check one file on a computer, run `shasum -a 256 Freedive-Control.apk` and compare the complete hash with the same filename in `SHA256SUMS`. With all four files present, use `shasum -a 256 -c SHA256SUMS`.

Open the APK in Android's file manager and review the installation prompt. Temporarily allow the installer if necessary, then turn that permission off. A signed release can update the same signed app from v0.2.0 or v0.1.0. A debug build uses a different signing key. Uninstalling it erases that app's data.

In a source build of Control, open **Screen controls and models → Choose a model**. Pick a provider and a chat model, or select Gemini Nano when it is ready on your phone. [Model setup](custom-models.md) works without Accessibility. Control includes Google ML Kit for Gemini Nano. Its manifest adds the Android AICore binding, network state access and an app-specific receiver permission. The other builds do not include ML Kit.

For screen actions, [read the disclosure and try the floating manta](control-commands.md) before using it with personal apps. Some phones restrict Accessibility for sideloaded applications. Read [Android's restricted settings guidance](https://support.google.com/android/answer/12623953?hl=en) before deciding whether to allow access.

<p align="center">
  <a href="media/manta-listen.gif"><img src="media/manta-listen.gif" width="32%" alt="Activate the microphone in the compact prompt"></a>
  <a href="media/manta-tap.gif"><img src="media/manta-tap.gif" width="32%" alt="Follow the cursor as it opens Search in Playlists"></a>
  <a href="media/manta-confirm.gif"><img src="media/manta-confirm.gif" width="32%" alt="Check the text before it goes into Song"></a>
</p>

[Try the floating manta](control-commands.md#type-speak-and-stop) on an Android 12 or newer device. The close-ups use emulator recordings with simulated speech.

### Build from source

Use JDK 17 and Android SDK Platform 35 with Build Tools 35.0.0. The Python smoke tests require Python 3.10 or later. Set ANDROID_HOME or use an untracked local.properties file. The first build downloads dependencies and checks the Gradle 8.11.1 distribution against its pinned SHA-256. On Windows, use `gradlew.bat` in place of `./gradlew`.

```sh
python3 -m unittest -q test_smoke
./gradlew testTypedDebugUnitTest testAssistantDebugUnitTest testControlDebugUnitTest :playlist:testDebugUnitTest assembleDebug lintTypedDebug lintAssistantDebug lintControlDebug :playlist:lintDebug
./gradlew installTypedDebug
# Alternatively
./gradlew installAssistantDebug
# To use the floating manta
./gradlew installControlDebug
```

GitHub Actions also packages the debug builds in the **freedive-debug** artifact after the host tests and permission checks pass. Debug keys can differ across builds.

To compare builds from a Git checkout and a source archive, use the same revision, JDK and Android SDK. Run `./gradlew assembleRelease :playlist:assembleRelease` in each directory. Release builds omit the checkout-specific Git metadata. Compare the unsigned APKs before signing. The download checksums apply to the signed files.

To check a signed download against your own build, put Android Build Tools 35.0.0 on your PATH. We used [apksigcopier](https://github.com/obfusk/apksigcopier) 1.1.1 with Python 3.12. The command copies the public signature onto a temporary copy of your unsigned build, then checks that signature. No private key is needed.

```sh
apksigcopier compare --unsigned Freedive-Control.apk build/outputs/apk/control/release/freedive-control-release-unsigned.apk
```

### Publish an update

1. Increase `freediveVersionCode` and set `freediveVersionName` in [gradle.properties](../gradle.properties). All four apps share these values. Debug builds append `-dev`.
2. From a clean checkout, run the checks below. The APKs under `build/outputs/apk/{typed,assistant,control}/release/` and `playlist/build/outputs/apk/release/` are unsigned.
3. Check alignment with `zipalign -c -P 16 4`. Sign the aligned APKs with the original release key using Android Build Tools 35.0.0 and `apksigner sign --alignment-preserved true` to preserve the archive layout. Keep the key and its password outside the repository. Use `apksigner verify --print-certs` to compare the certificate with the previous release.
4. Check permissions with `aapt dump permissions` and test installation over the previous release on a disposable emulator. Run `python3 smoke.py` with the signed Typed app installed. Select Assist as the default assistant before running the same command with the option `--check-assistant`. Test Control against a synthetic app and check the refusal paths. Document device coverage in the release notes.
5. Keep the asset names below so the README links work. Run the checksum command in the folder with the signed APKs. Attach all four signed APKs and `SHA256SUMS` to the matching GitHub release tag.

```sh
python3 -m unittest discover -q
./gradlew testTypedReleaseUnitTest testAssistantReleaseUnitTest testControlReleaseUnitTest :playlist:testReleaseUnitTest assembleRelease :playlist:assembleRelease lintTypedRelease lintAssistantRelease lintControlRelease :playlist:lintRelease
```

```sh
shasum -a 256 Freedive.apk Freedive-Assist.apk Freedive-Control.apk Playlists.apk > SHA256SUMS
```

## Try a command

These examples use Typed or Assist in the default preview mode. Control starts with **Run direct requests for apps, pages and new timers** enabled. When enabled, an exact request submitted with **Run**, the keyboard or a final voice result can launch a destination or start a new timer immediately. Turn it off to preview first. Follow-ups, data sent to another app and replacing a running timer still need review. The floating manta has a separate **Quick navigation** setting. Control saves both switches independently on the device. Turning either off keeps review enabled there until you turn it back on. Typed and Assist start new command screens in preview mode.

Tap **Circle Tide** in the practice list. The button changes to the next example. Tap through all six, or type **Point to Reef**, **给潮汐画下划线** or **Draw a wave** and press Enter. You can also search for **ink** in Browse commands. This only draws on the practice cards. It works without changing the default assistant.

Tap **Stop**, edit the command, scroll or change the list to clear the mark. With duplicate Tide cards, **Circle Tide** must refuse to choose. Drawing never activates **Confirm** or creates a target for **Open it**.

Type **Open Tide** and press Enter to preview it. Enter also submits a timer duration, a place or a question in the assistant. Actions still need **Confirm**.

- Tap **Where is Tide?** to highlight the row. **Open it** creates a fresh preview. Confirm once and check for *High water at noon*. Try **珊瑚礁在哪里？** and **打开它**.
- Try **Please open Tide**, **Can you open Wi-Fi settings?** or **请打开珊瑚礁**. Each still requires Confirm. Try **请问潮汐在哪里？** for guidance only. Only the demo translates its two item names.
- Preview **Open Reef** and scroll to the bottom of a short screen. **Stop** stays available during a preview or active countdown, including in the tool dialogs while a countdown is running. Press it to cancel. Repeat the preview with **Change list**, editing, rotating and leaving the app. Each must disable Confirm. With two Tide items, guidance must refuse the ambiguity.
- On Android 8, type **Open Reef** in the command field and tap **Preview**. Swipe to the last row before confirming. The page should stay there with **Stop** visible. You can tap the field again to edit.
- Try **Open Wi-Fi settings**, **打开相机** or **Open calculator**. Confirm to hand off. Other destinations include Bluetooth, display, sound, battery saver, Android settings, browser, maps and alarms. Availability depends on installed handlers. A handoff cannot prove a downstream change.
- Try **delete Tide**, **open Ti** and **do not open Reef**. No action should be available.

Run `python3 smoke.py` on a disposable English emulator with the typed APK installed. Use API 31, 35 or 36. With multiple emulators, select one with `ANDROID_SERIAL=emulator-5554 python3 smoke.py`, substituting its serial from `adb devices`. The test cold-starts Freedive, checks the rendered detail and Confirm button, edits a preview, backgrounds the app, rotates the display and opens Wi-Fi settings without toggling Wi-Fi. It restores the rotation policy and removes temporary UI dumps. Normal use requires no adb connection.

### Full emulator suite

Use a disposable English API 35 emulator with screen context enabled. After installing all four debug apps, select Freedive Assist in Android settings before running the tests. CI makes that selection only on its temporary emulator. The runner discovers functional tests in each APK. Timing experiments run separately.

The Assist suite includes a [speech interruption test](../src/androidTestAssistant/kotlin/dev/freedive/VoiceStopTest.kt). It feeds synthetic partial and final transcripts into the home screen, presses Stop and delivers a late result. It also checks typing, a second utterance, timeout, going Home and a Mandarin follow-up. It uses no microphone or audio. Test recognition and language packs separately on a phone.

```sh
./gradlew installTypedDebug installAssistantDebug installControlDebug :playlist:installDebug
./gradlew assembleTypedDebugAndroidTest assembleAssistantDebugAndroidTest assembleControlDebugAndroidTest :playlist:assembleDebugAndroidTest
adb install -r build/outputs/apk/androidTest/typed/debug/*.apk
adb install -r build/outputs/apk/androidTest/assistant/debug/*.apk
adb install -r build/outputs/apk/androidTest/control/debug/*.apk
adb install -r playlist/build/outputs/apk/androidTest/debug/*.apk
# Select Freedive Assist in Android settings now.
adb shell am instrument -w -e playlist true -e notClass dev.freedive.InteractionTimingTest,dev.freedive.SuggestionTimingTest,dev.freedive.ControlDemoTest,dev.freedive.ControlModelDemoTest dev.freedive.test/androidx.test.runner.AndroidJUnitRunner
adb shell am instrument -w -e notClass dev.freedive.InteractionTimingTest dev.freedive.assistant.test/androidx.test.runner.AndroidJUnitRunner
adb shell am instrument -w -e playlist true dev.freedive.playlist.test/androidx.test.runner.AndroidJUnitRunner
```

Next run the Control tests. Use an isolated test emulator with no other Accessibility services enabled. The cross-app tests operate on synthetic screens. The last test needs the microphone permission to exercise the voice UI and substitutes synthetic recognition events. It does not test audio capture.

```sh
adb shell am instrument -w -e notClass dev.freedive.InteractionTimingTest,dev.freedive.ControlVoiceTest dev.freedive.control.test/androidx.test.runner.AndroidJUnitRunner
```

Launch **Freedive Control** and enable its service in Android Accessibility settings on the test emulator. Enable the software keyboard even when a hardware keyboard is present. Keep Playlists installed.

```sh
adb shell am instrument -w -e control true -e class dev.freedive.ControlDemoTest dev.freedive.test/androidx.test.runner.AndroidJUnitRunner
adb shell pm grant dev.freedive.control android.permission.RECORD_AUDIO
adb shell am instrument -w -e controlVoice true -e class dev.freedive.ControlVoiceTest dev.freedive.control.test/androidx.test.runner.AndroidJUnitRunner
adb shell pm revoke dev.freedive.control android.permission.RECORD_AUDIO
```

Check each test summary for failures. Disable the test service and restore the previous assistant when finished. The [CI workflow](../.github/workflows/android.yml) runs Control on API 31 and 35. The [model review tests](../src/androidTestControl/kotlin/dev/freedive/ModelReviewTest.kt) use a synthetic server on the emulator.

CI also runs the typed app on Android 8, its oldest supported version. This catches differences in keyboard focus, scrolling and error messages. To repeat that check on a disposable English API 26 emulator, install only the typed app and its tests.

```sh
./gradlew installTypedDebug assembleTypedDebugAndroidTest
adb install -r build/outputs/apk/androidTest/typed/debug/*.apk
adb shell am instrument -w -r -e notClass dev.freedive.InteractionTimingTest,dev.freedive.SuggestionTimingTest dev.freedive.test/androidx.test.runner.AndroidJUnitRunner
```

### Voice on a physical phone

The emulator speech tests inject transcripts. To verify the microphone and the phone's recognition engine, use a spare or dedicated test phone with Freedive Assist or Control installed. Record the Freedive revision, phone model, Android version, speech provider and selected language. Start with a recent Pixel and a lower-cost phone from a different manufacturer if available.

1. Install the test language pack through the phone's speech settings, if the provider offers it. Select the same language in Freedive. Android 12 can report that an on-device recognizer exists, but the provider can still lack the selected language. On Android 13 or later, providers that implement [recognition support](https://developer.android.com/reference/android/speech/RecognitionSupport) can report installed, pending and downloadable languages.
2. Speak a harmless command such as **Set a timer for two minutes** or **设一个两分钟的计时器**. Check the recognized text and the exact timer duration. Record whether the command reaches the expected preview or running timer for the current app settings.
3. Repeat with a supported language that is not installed, where available. The phone might not provide a result; verify that typing still works. A missing pack, an unsupported language and a provider that cannot report support are different outcomes. Verify Stop during startup and mid-utterance prevents a timer from starting.
4. Restore any test settings and report results for each phone and language.

[Firebase Test Lab](https://firebase.google.com/docs/test-lab/android/firebase-console#instrumentation_test) can run instrumentation on physical devices after APK uploads. This is useful for device compatibility, but a synthetic transcript or injected recording is not a physical microphone test.

## Launch shortcuts

Long-press the Freedive or Freedive Assist icon and choose the timer, command catalog or place search. For a blank command, edit Android’s Quick Settings tiles and add **New command**. Unlock the phone when asked.

For all four shortcuts together, long-press an empty spot on your home screen, open **Widgets** and add **Freedive shortcuts**. Each button opens its tool with no command submitted. The widget shows no command history and needs no periodic updates.

Each shortcut opens a screen. It clears any previous approval, ignores supplied command text and leaves confirmation to you.

## Open an installed app

For common Android destinations, try **Open my alarms**, **Open the Contacts app**, **打开 Wi-Fi 设置** or **启动计算器**. Check the named destination and tap **Confirm** or **Stop**. In Mandarin, ask for **打开蓝牙设置** or **打开 Wi-Fi 设置**. The shorter **打开蓝牙** and **打开 Wi-Fi** could mean turning the radios on, so Freedive declines them. You can also ask for a Settings page by name, such as **Open the sound section in Settings** or **打开系统设置里的应用管理**.

Try **Open Playlists** or **打开歌单** using the app name shown on your phone. For an unfamiliar label, tap **Look up** to check for an exact match on this device. The suggestion itself never reads the list of apps. Check the package in the preview before confirming.

Tap **My apps** and search for a name or package. Selecting one opens a preview with its name and package ID. Or type **Launch app Playlists** or **启动应用 歌单** with the exact launcher name on this phone and press Preview. Check the package before tapping Confirm.

Freedive asks Android for visible launchable apps only when you use this feature. It keeps the results in memory. A duplicate label stays disabled even if a package filter hides the other copy. Ask for one app at a time. For example, **Open Playlists timer five minutes** offers no lookup. Some names with special characters or instruction-like text are deliberately unavailable. Use the Android launcher for these.

Editing, opening notifications or pressing Stop revokes approval. Freedive checks the app again before starting it. Android takes over at that point.

## Quick tools

Choose **Browse commands** to search supported destinations in [32 languages](languages.md). To teach a custom destination request, select [My phrases](languages.md#teach-a-phrase). A result fills in an editable example. The list includes 22 Android destinations. Files needs Android 10 or later. Availability varies by phone. The app checks approvals again at confirmation and discards them after 45 seconds.

| Goal | English | 中文 | What happens |
| --- | --- | --- | --- |
| Countdown | Set a timer for 5 minutes | 倒计时5分钟 | Confirm to start. The screen stays awake while counting. Pause, resume or stop it here. When a tool is open, **Time’s up** replaces Stop without closing the tool. Leaving Freedive ends the countdown. |
| Map search | Search maps for Tide Park | 在地图上搜索潮汐公园 | Confirm to share that query with a map app. The receiving app may use the Internet. |
| Calendar | Open calendar on 2027-05-18 | 打开日历 2027-05-18 | Show the chosen day in the calendar. No event is created. |
| Settings | Open storage settings | 打开存储设置 | Open Android storage settings. No files are modified. |
| Battery saver | Open battery settings | 打开省电模式设置 | Both 打开电池设置 and 打开省电模式设置 preview the Battery Saver page. |

Search for one place at a time. For example, `在地图上搜索北京颐和园东门` keeps the full landmark name. `在地图上搜索颐和园还有雍和宫` and `Search maps for Tide Park as well as Reef Park` ask you to choose one. If you change your mind mid-sentence, endings like `actually forget it` and `算了吧` cancel the map preview. Enter timer requests separately. Matching uses a small set of language rules, so an unfamiliar name may need a street address instead. Check the complete query before sharing it with a map app.

Try **Tide then open camera** in **Find a place** or **0** in **Timer**. The error appears under the field. Edit it to clear the message, then tap **Preview** or **Cancel**. With a timer running, open the keyboard at large text sizes. **Stop** should remain visible below the form. Scroll the form to read a longer message.

In the Timer dialog, enter a whole number and choose a unit. Pasting `1.5`, `-5` or `1:30` leaves the text visible for correction. For a minute and a half, enter `90` and choose **Seconds**.

Timers accept a positive whole number of seconds, minutes or hours, up to 24 hours. You can spell out one through one hundred or ask for half an hour. Try **Start a twenty-five minute timer**, **设一个两分钟的计时器** or **倒计时半小时**. If an active timer ends or is paused while replacing it, preview again.

Calendar dates must exist. Map searches accept one plain place name. To test refusal, try `Search maps for Tide then open camera`.

## Built-in answers

Type `18 × 4` or `5 miles to km` in the main command field. The answer appears as you type. Editing an incomplete expression clears it. Confirm stays disabled and a previous approval cannot be reused. For phone status, date or time, press **Preview**.

Ask **How much battery is left?** or **手机在充电吗？** and press Preview. Freedive can also show available internal storage, time since boot, Android version, local time and today’s date. These answers reflect the phone at the time you ask. Uptime includes sleep. Use **Browse commands** to find examples in either language.

For a world clock, ask **What time is it in Tokyo?**, **温哥华现在几点？**, **Time in America/Toronto** or **UTC time**. The answer gives the local date, 24-hour time and UTC offset. Freedive uses the phone’s clock and time zone database. No location access is needed. The [city list](../src/main/kotlin/dev/freedive/WorldClock.kt) includes 56 cities and UTC. Use a city name instead of an ambiguous abbreviation like CST.

To compare meeting times, ask **9 am in Vancouver to Tokyo** or **北京时间 09:00 是温哥华几点？**. The result includes both local dates. The date defaults to today in the first city. For a different day, try **2026-01-02 09:30 London to New York**.

Both the home screen and the text selection menu use Android’s installed time zone rules. A phone with older time zone data can show a different offset after a local rule change. Check that the phone is up to date before planning a meeting.

Freedive declines times skipped during a clock change. If a local hour occurs twice, specify the offset. On **2024-11-03** in New York, **01:30 UTC-04:00** and **01:30 UTC-05:00** are one hour apart. Try `2024-11-03 01:30 UTC-05:00 New York to London`.

Try **What is 15% of 80?**, **十八乘以四** or **(2 + 3) × 4**. Arithmetic supports decimals, parentheses and the four basic operations. Put spaces around subtraction to distinguish it from a date or phone number. For repeated division, try **1000 / 50 / 2** or use **÷** if the numbers resemble a date. Division by zero, unsupported text and combined requests leave Confirm disabled.

Type **Convert 5 miles to km**, **72华氏度转摄氏度**, **5 ft 8 in to cm** or **1 GiB in MiB**. The answer appears immediately. An equals sign marks an exact answer and ≈ marks a rounded result. Confirm stays disabled.

Length, area, duration, mass, volume, temperature, speed and storage work locally. Try **1000 sq ft to m²**, **1 acre to hectares** or **1.5小时等于多少分钟？**. Full-width numbers also work, as in **１．５小时等于多少分钟？**. Durations use 24 hours per day and seven days per week. Months and years have no fixed length. Use **min** for minutes and **m** for metres.

Specify **US gallon** or **imperial gallon**. Capitalization matters for symbols such as **MB** (megabytes) and **Mb** (megabits). Incompatible units, ambiguous names and multiple instructions get no answer.

## Calculate selected text

Select **18 × 4**, **5 miles** or **72 F** in an Android app. Choose **Freedive Math** or **Freedive Assist Math** from the text selection menu. Some apps put these actions under **More** or replace the menu entirely.

Common distances, weights, speeds and temperatures work without a target unit. Select the full phrase, such as **5 miles to m**, to choose the output unit yourself.

For meeting times, select **9 am in Vancouver to Tokyo** or **北京时间 09:00 是温哥华几点？**. You can include a date, as in **2027-01-02 09:00 London to New York**. The dialog shows both local dates and UTC offsets. For a repeated hour, it lists the possible offsets. Include one in your selection to disambiguate, such as **2024-11-03 01:30 UTC-05:00 New York to London**. A city name alone cannot trigger a lookup.

Freedive skips selections and pasted commands that arrive with superscripts, subscripts, crossed-out text or embedded images. Removing that formatting could change the calculation. Full-width numbers and nonbreaking spaces work. For repeated division, use `÷` or put spaces around each slash. Compact dates like `20/12/1` get no answer.

Android shares the selected text with Freedive when you choose the action. The answer appears locally in a read-only dialog. **Close** leaves the source text unchanged. The dialog accepts short calculations and conversions only. It cannot execute a selected command or read phone status.

## Command suggestions

Try **Take me to the camera** or **带我去相机**. If there is one supported suggestion, tap it to see a new preview. For **Open the sound settings for me** or **打开手机相册**, an exact label in the current list takes priority. If no such label exists, Freedive can suggest the named Android destination before offering an app lookup. Only Confirm can hand off to Android. Editing, leaving the app or tapping Stop clears the suggestion. Try **Take me to camera and settings** to see a refusal.

With Assist on a readable screen, type the same request and tap the submit arrow, or speak it. Check “Did you mean…?” before tapping **Preview**. The separate Freedive screen still needs **Confirm**. **Labels** only searches the current screen and never offers commands.

For example, try `Pull up WiFi for me`. Review the suggestion and confirm the preview to open Android’s Internet settings. Opening that page leaves the Wi-Fi switch unchanged.

Suggestions cover all 22 built-in destinations. Try **Go to date and time settings**, **Can I see my contacts?** or **我想看看日历**. “Show me” still searches for a label. “Go to” asks for a destination. Neither phrase can change a setting.

For a more conversational request, try **Get me into my Bluetooth preferences**, **Go to sound options** or **带我进入蓝牙偏好设置**. Ask for **wireless network settings** to get Wi-Fi, or **network settings** for the broader Android page. Adding “and turn it off” leaves you without a suggestion.

You can name the page in a longer question. Try **Would you mind opening up the display menu on here?** or **Could we go over to my calendar for a second?** Include “menu” or “settings” to make the destination clear. Asking to open the display menu and change brightness at the same time gets no suggestion. Freedive only listens after you tap Speak.

中文也可以用口语提问。试试“能帮我把手机里的计算器开一下吗？”或“那个，能帮我进一下蓝牙的设置页吗？”看到建议后，点按查看预览，再决定是否确认。Freedive 不会替你开关蓝牙。

也可以说出设置里的选项名，例如 `带我去设置里那个叫“网络和互联网”的页面`。如果前后提到两个不同的地方，例如“我想看看日历，帮我打开相册”，就不会出现建议。

## Optional assistant

Scroll to **Assistant setup** in Freedive Assist to see which steps your phone supports. **Assigned** means Android has set Freedive as its default assistant. **Detected** means the phone advertises an on-device speech engine. You may still need to install a language pack. **Microphone permission** shows the current grant. Opening this card changes none of these settings. Return from Settings to refresh the checks.

Invoke Assist to see **Ask Freedive**. Type and tap the submit arrow or press Enter. The microphone stays off until you tap its icon. Tap outside to close the prompt.

When Android is ready for speech, the spinner gives way to the manta and **Talk or type**. Tap the manta or the words to switch to typing. The white stop button discards speech and returns to the prompt.

Hold the microphone or submit arrow to open the guide tools. You can also tap the sliders beside the listening manta to stop voice input and open the tools. The expanded guide includes **Labels**, the move handle and shortcuts available on the current screen. Its **Find** and **Preview** buttons work like the submit arrow.

If the phone has no on-device recognizer or needs microphone permission, tapping **Speak** clears any previous hint. Ask for the target again before saying or typing **Open it**.

You can leave Android’s screen context off. Invoke Assist, type **18 times 4** or **5英里转公里** and tap the submit arrow. The answer appears above the app. Labels, marks, timers and app previews stay unavailable in this panel. Tap outside the prompt to return. The Freedive home screen still supports typed commands.

On Android 13 or later, choose English or Simplified Chinese separately for Freedive, Freedive Assist, Freedive Control and Playlists in Android’s app language settings. The sample playlist keeps the name Weekend in both languages. On older versions use the device language. See [language examples](languages.md) for the supported commands.

1. Launch the assistant build. In the speech selector, choose a shortcut, search the language list or enter a language tag such as `es-MX`. This choice lasts for the current process. The list of locales does not guarantee an installed speech pack. It also reports whether Android provides an on-device engine. Language packs can still be missing. With an engine available, tap **Speak** to request microphone access. After allowing access, tap again and say “Open camera”. If Android stops offering the prompt, long-press the Freedive Assist icon and choose **App info › Permissions › Microphone** to review access. Typing still works with the microphone off. Only a final transcript can produce a preview. Stop cancels listening. Recognition times out after 12 seconds. If your device has no on-device speech engine or language pack, type instead.
2. Tap **Choose digital assistant** to open Android settings. Note the current default before selecting Freedive Assist and accepting Android’s prompt. Use the system assistant gesture on a non-sensitive screen with a distinct label, for example Settings. Enable screen context in Android if required.
3. Type or speak “Where is Display?” using a visible label. An exact, unique match gets a temporary outline while you type or speak. Tap the submit arrow to send a typed question. Speech submits only the final transcript. Editing cancels speech and any pending approval. Tap outside the prompt or use **Stop** in the guide tools to close it. Invoke again after a screen change.
   For a single Settings row such as **Network & internet** or **Sound & vibration**, keep its exact punctuation. Try **Find Network & internet**. A request for two separate controls such as **Find Maps & Camera** gets no highlight.
4. In the expanded guide, tap **Labels** to browse the words on the current screen. Swipe the row to see up to eight matches per page. Use the left and right arrows beside **Find** for more pages. Typing a filter returns to the first page. A duplicate stays disabled even when the other copy appears farther down the screen. Choosing a label only highlights it. For a playlist action, return to the command field and ask for the song list by name.
5. On a screen with readable labels, type “Open Wi-Fi settings” or “打开相机” and tap the submit arrow. A final spoken command can also open this review. Freedive shows the requested destination in its own app. **Stop** discards the preview and **Confirm** requests the Android handoff.

   You can also type **Search maps for Tide Park**, **在地图上搜索潮汐公园**, **Open calendar on 2027-05-18** or **打开日历 2027-05-18**. Only the place or date you requested goes to the review screen. Check it before confirming. A map app can receive the place and use the network. Opening a calendar day creates no event.

   For an installed app, ask **Launch app Playlists** or **启动应用 歌单** with the full launcher label in the language shown on your phone. Tap the submit arrow to look it up, check the package name, then **Confirm**. Typing in the Labels filter never starts a lookup. Missing or duplicate apps get no approval.
6. For a local countdown, type “Timer 5 min” and tap the submit arrow, or say “Set a timer for 5 minutes”. Only the duration goes to Freedive. Edit and preview again if needed. **Confirm** starts the timer. **Stop** or leaving Freedive ends it.

   输入“倒计时5分钟”并点按提交箭头，也可以说出指令。核对时长后点按**确认**开始倒计时。点按**停止**或离开 Freedive 即可结束倒计时。
7. Leave a Camera preview with **Home** and ask for a timer from the original app. Only the new request should appear. Press **Back** to return to the original app. Repeat after handing off to Wi-Fi settings.
8. Type **What is 15% of 80?**, **5英里转公里** or **Time in Tokyo** and tap the submit arrow. A final spoken question works too. The answer appears just above the prompt. It uses only your question and local information. Edit the prompt to clear the answer or tap outside to close it.
9. Restore the previous assistant under Android’s default apps settings. Microphone access can be revoked independently.

If the guide covers the part you need, open the guide tools and tap or swipe the move handle up or down. The panel moves to that edge and keeps your draft. The move handle hides during highlights, drawings and action reviews. Tap the manta while drawing or **Edit** during a review to return to the prompt. A new session starts at the bottom.

If a label is cut off, dismiss the guide, scroll until you can see the entire label and invoke Assist again. A partially visible duplicate still counts as a second match.

On Android 12L and later, Android tells the guide when the captured app leaves the screen. On Android 12 (API 31), Playlists reports changes directly. For other readable apps, the guide opens a temporary translucent window that can pause the app underneath. It checks the original activity is still visible without taking another snapshot. If that check fails or another app takes focus, the guide closes. Invoke Assist again on the new screen.

Android may expose app text and layout to the selected assistant. Freedive disables screenshot context and uses a single assist structure in memory. It skips editable, blocked, transformed and known sensitive fields and declines multi-window snapshots. These filters cannot identify all private text. Use the guide on non-sensitive screens. Some apps omit labels. Coordinates can be inaccurate with custom layouts, keyboards or scrolling. The session clears on dismissal, screen lock or after 45 seconds. No screen text becomes an instruction.

### Mark the screen

Open Android Settings, invoke Assist and type a command, then tap the submit arrow. You can also speak it. For a control, use its exact label in the language shown on the phone.

| Shape | English | 中文 |
| --- | --- | --- |
| Circle | Circle Apps | 圈出应用 |
| Arrow | Point to Battery | 指向电池 |
| Line | Underline Display | 给显示画下划线 |
| Sketch | Draw a wave | 画一道波浪 |
| Sketch | Draw a star | 画星星 |
| Sketch | Draw a heart | 画一颗爱心 |
| Note near a label | Write “Try later” near Display | 在显示旁写“稍后查看” |

To put a note in free space, type `Overlay “Try later”`. Other examples over Playlists are `Escribe “Favorita” junto a Weekend`, `Écris “Favori” près de Weekend`, `Schreib “Favorit” neben Weekend` and `Weekendの横に「お気に入り」と書いて`. Notes display locally and never type into a field. A sketch or note looks for room between known controls and labels, away from Stop. If it cannot fit, try a less crowded screen. Android may not expose every element.

In Assist, the mark stays inside the assistant window. It cannot tap, open or authorize anything. Duplicate labels stay unmarked. Drag the manta to reposition it, tap it to edit your command, or tap the small red square to close the guide before using the app underneath. Sketches require a readable screen and draw immediately when Android animations are disabled.

In Control, open Playlists and submit `Write “Try later” near Weekend` or `Draw a heart` through the floating manta. The artwork does not intercept touches. Stop clears it, as does an observed screen change or a 12-second timeout. Control does not inspect protected screens such as Settings.

## Verify an action across two apps

On Android 12 (API 31) the guide checks that Playlists still offers the same action for a unique Weekend row before showing the shortcut. Playlists signals changes after discovery and rechecks its action before opening a list.

With Freedive Assist selected, install Playlists and open it. Tap **Ask assistant**. Ask “Where is Weekend?” or hold the mic and choose **Find Weekend** to highlight the row. **Open it** previews the action. Only **Confirm** opens the playlist. Look for **Verified** and tap **Done** to inspect the track list. Return to the library, add a duplicate and repeat. The shortcut disappears and the guide refuses to choose a row.

Only the cooperating Playlists activity offers this action. The assistant rechecks the activity and playlist revision, requests the action once, then checks that the rendered detail offers Back for the same revision. Playlists checks the title, mix subtitle and last track against its current state before reporting success. Other apps get label guidance only. Stop cancels pending work and cannot undo an action already received by Playlists.

To run just the guide and fixture tests, use the same disposable emulator and apps as the full suite above.

```sh
./gradlew assembleTypedDebugAndroidTest :playlist:assembleDebugAndroidTest
adb install -r build/outputs/apk/androidTest/typed/debug/*.apk
adb install -r playlist/build/outputs/apk/androidTest/debug/*.apk
adb shell am instrument -w -e playlist true dev.freedive.playlist.test/androidx.test.runner.AndroidJUnitRunner
adb shell am instrument -w -e playlist true -e class dev.freedive.GuideFinderTest,dev.freedive.GuidePagesTest,dev.freedive.GuideMoveTest,dev.freedive.GuideInkTest,dev.freedive.PlaylistGuideTest dev.freedive.test/androidx.test.runner.AndroidJUnitRunner
```

The tests use synthetic labels, force-stop the fixture and switch apps. Restore your previous assistant after testing. Voice accuracy and gesture behavior still need a physical phone.
