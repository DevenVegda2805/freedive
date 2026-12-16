<p align="center">
  <img src="docs/media/manta.gif" width="116" alt="Freedive’s animated manta, modeled and rendered in Blender">
</p>

<h1 align="center">Freedive</h1>

<p align="center"><strong>Type or speak. Watch the cursor move.</strong></p>

<p align="center">An open-source Android assistant. Say or type a task, follow the manta and stop at any step.</p>

<p align="center">
  <a href="https://github.com/LarryWg/freedive/actions/workflows/android.yml"><img height="18" src="https://github.com/LarryWg/freedive/actions/workflows/android.yml/badge.svg?branch=main" alt="Android CI on main"></a>
  <a href="#quick-start"><img height="18" src="https://img.shields.io/badge/Android-8%2B-17835B?logo=android" alt="Android 8 and up"></a>
  <a href="build.gradle.kts"><img height="18" src="https://img.shields.io/badge/Kotlin-7155ce?logo=kotlin" alt="Kotlin"></a>
  <a href="LICENSE"><img height="18" src="https://img.shields.io/badge/MIT-1972b3" alt="MIT license"></a>
</p>

<p align="center">
  <a href="https://github.com/LarryWg/freedive/releases/download/v0.2.0/Freedive-Control.apk"><strong>Download Control · Android 12+</strong></a> ·
  <a href="https://github.com/LarryWg/freedive/releases/tag/v0.2.0">Other APKs and checksums</a>
</p>

<p align="center"><strong>v0.2.0 prerelease · Emulator testing only</strong></p>

<p align="center">
  <a href="#quick-start"><strong>Install</strong></a> ·
  <a href="#android-demos">Demos</a> ·
  <a href="docs/ANDROID.md">Docs</a> ·
  <a href=".github/CONTRIBUTING.md">Contribute</a>
</p>

<p align="center"><strong>English</strong> · <a href="README.zh-CN.md">简体中文</a></p>

## Android demos

Drag the manta anywhere on your screen. Tap it to type, or tap the microphone to speak. When you’re done, the prompt folds back into a single circle.

<p align="center">
  <img src="docs/media/manta-home.png" width="30%" alt="The draggable manta on Android Home">
  <img src="docs/media/manta-listening.png" width="30%" alt="The manta listening above a small white Stop button">
  <img src="docs/media/assist-answer.png" width="30%" alt="Freedive Assist answers 18 × 4 with 72 over Playlists">
</p>

<p align="center"><strong>On your home screen · Listening · Answering without leaving the app</strong></p>

These demos use Android 12+ emulators. [Set up Freedive Control](docs/control-commands.md) for the floating manta and screen actions. [Freedive Assist](docs/ANDROID.md#optional-assistant) can answer questions over your current app.

### From typing to listening

The mic stays off while you type. Tap it and the manta appears when Android is ready to listen. Tap the white Stop button to cancel or the manta to switch back to typing.

<p align="center">
  <img src="docs/media/manta-mic.gif" width="456" alt="Control phone changes to Starting voice, Talk or type and Listening, then folds away">
</p>

### Scroll and tap in Playlists

Type `Scroll down` to move through the list. Try `Tap Search` and watch the pointer travel from its last position to the button. Tap the red badge on the manta to stop an action.

<p align="center">
  <img src="docs/media/manta-swipe.gif" width="35%" alt="Typing Scroll down moves the playlist up and reveals more controls">
  <img src="docs/media/manta-search.gif" width="35%" alt="Typing Tap Search moves the pointer to Search and opens the song field">
</p>

The typed commands run in the Playlists sample app on an Android 12 emulator. The Android 15 voice preview uses simulated speech events.

## Quick start

**v0.2.0 is a prerelease tested only on Android emulators.** Physical phones, manufacturer-specific settings and real microphone input still need testing. [Download the latest stable release (v0.1.0)](https://github.com/LarryWg/freedive/releases/tag/v0.1.0) if you prefer the earlier feature set.

Choose an assistant from the [signed v0.2.0 downloads](https://github.com/LarryWg/freedive/releases/tag/v0.2.0). Add Playlists for a practice screen.

| APK | Android | What to try |
| --- | --- | --- |
| [Control](https://github.com/LarryWg/freedive/releases/download/v0.2.0/Freedive-Control.apk) | 12+ | Use the floating manta to inspect a screen, tap, scroll and type. Enable Accessibility only if you want screen control. Includes Assist and an optional model client. |
| [Assist](https://github.com/LarryWg/freedive/releases/download/v0.2.0/Freedive-Assist.apk) | 12+ | Ask by voice or text. Invoke the digital assistant for one-screen guidance. |
| [Typed](https://github.com/LarryWg/freedive/releases/download/v0.2.0/Freedive.apk) | 8+ | Type commands without granting any permissions. |
| [Playlists](https://github.com/LarryWg/freedive/releases/download/v0.2.0/Playlists.apk) | 12+ | Search an invented song library. This separate demo requires no account. |

Open the APK and tap **Install**. If prompted, temporarily allow your browser or file manager to install apps, then turn that access off. [Check a download](docs/ANDROID.md#build-or-install) · [SHA256SUMS](https://github.com/LarryWg/freedive/releases/download/v0.2.0/SHA256SUMS)

### Try a task in Control

1. Open **Screen controls and custom model**. Read what Android Accessibility allows. To try it, enable Freedive Control in Accessibility settings, return and choose **Show the manta**.
2. Open Playlists and tap the manta. Type `Search this app for “Sea Glass”` and tap the arrow. Check the proposed entry in the Song field. Approve it once, or tap **Stop** to cancel.
3. After Find runs, ask `Read the row for “Sea Glass”`. Look for the title and duration `4:08`.

[More screen commands](docs/control-commands.md) · [Supported languages](docs/languages.md) · [Custom models and cost](docs/custom-models.md)

### Try a command in Typed or Assist

1. Tap **Where is Tide?** to highlight Tide in the practice list.
2. Tap **Open it**, check the preview, then tap **Confirm**. You should see *High water at noon*.
3. Try **Open Reef** and tap **Change list** before confirming. The old approval is cancelled. Ask for Tide again and Freedive refuses to guess between the two Tide cards. Tap **Change list** again to restore a single Tide.

Explore the [command catalog and timer](docs/ANDROID.md#quick-tools), [launcher shortcuts](docs/ANDROID.md#launch-shortcuts), or [offline suggestions](docs/ANDROID.md#offline-suggestions).

### Freedive Assist · Android 12+

Voice and screen guidance are optional. For screen guidance, tap **Choose digital assistant** in Freedive Assist and follow the [setup guide](docs/ANDROID.md#optional-assistant). Open Android Settings. When **Display** is visible, invoke the assistant, type `Where is Display?` and tap **Find**.

For a verified action across two apps, install the optional [Playlists demo](https://github.com/LarryWg/freedive/releases/download/v0.2.0/Playlists.apk). Tap **Ask assistant**, enter `Where is Weekend?` and tap **Find**. Choose **Open it** and **Confirm**. Freedive checks that the right playlist opened.

### More to try

- Tap **Circle Tide** in the practice list. Follow the button through all six marks and tap **Stop** to clear them. No assistant setup needed.
- Type `18 × 4` or `5 miles to km` on the home screen. The answer appears as you type.
- Enter `9 am in Vancouver to Tokyo` or `2027-01-02 9 am in Vancouver to Tokyo` and tap **Preview** to see [both local dates and times](docs/ANDROID.md#offline-answers).
- Select `5 miles` or `9 am in Vancouver to Tokyo` in another app and choose [Freedive Math](docs/ANDROID.md#calculate-selected-text) or **Freedive Assist Math**. The answer appears without changing the original text.
- Add the [home screen widget](docs/ANDROID.md#launch-shortcuts) or look up installed apps in [My apps](docs/ANDROID.md#open-an-installed-app). With Playlists installed, open Android Settings and invoke Assist. Enter `Launch app Playlists` using the exact app name on your phone. Tap the submit arrow and check the package before confirming.
- Scroll to [Assistant setup](docs/ANDROID.md#optional-assistant) in Freedive Assist to check the gesture, offline speech engine and microphone permission. You can type without setting up voice.
- Try `Pull up WiFi for me` from Settings. Review the suggestion and confirm to open the Wi-Fi page. The switch stays off.
- Hold the mic or submit arrow to open the Assist tools. Tap or swipe the handle to move the guide without losing what you typed.
- Tap **Labels** to browse or filter text from the current screen. Use the arrows beside **Find** to see more matches. Tap a unique label to highlight it.
- With Assist, ask `Time in Tokyo` or `What is 15% of 80?` above your current app. Try [Circle Apps, Point to Battery or Draw a wave](docs/ANDROID.md#mark-the-screen) in Settings. **Stop** closes the panel.

## What stays in your control

- **Direct requests.** Control can immediately open apps and settings pages, start new timers and navigate familiar controls. Turn off direct requests in the app and **Quick navigation** in the manta to review those actions. Typed and Assist start with previews. Shared data, replacements and model suggestions need review. A changed target or a lost window stops a pending action.
- **Screen access.** Only Control offers the optional Android Accessibility service. It reads available Android labels and control states while in use. Some screens are protected or have no usable labels. Freedive takes no screenshots. Assist can guide you from a snapshot Android shares when you invoke it.
- **Cost and privacy.** Local commands have **$0 model fees**. Typed, Assist and Playlists have no Internet permission. In Control, **Ask model** sends the goal and any labels you explicitly include to your chosen server. It can charge per token. [Check prices and see the tested llama.cpp and SGLang configurations](docs/custom-models.md).
- **Languages.** The interface is in English or Simplified Chinese. Fixed [command forms](docs/languages.md) cover 32 languages. Save your own exact wording for a destination in [My phrases](docs/languages.md#teach-a-phrase). Voice input needs a compatible installed on-device speech pack. Broader phrasing depends on the model and may fail.

## Contribute

A good first contribution is a [command test](src/test/kotlin/dev/freedive) that covers a successful request and one that should stop. See the [build and test commands](docs/ANDROID.md#build-or-install), [roadmap](docs/ROADMAP.md), and [contribution guide](.github/CONTRIBUTING.md).

[Research](docs/RESEARCH.md) · [Conventions](AGENTS.md) · [Security](.github/SECURITY.md) · [MIT license](LICENSE)
