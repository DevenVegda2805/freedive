<p align="center">
  <img src="docs/media/manta.gif" width="116" alt="Freedive’s animated manta, modeled and rendered in Blender">
</p>

<h1 align="center">Freedive</h1>

<p align="center"><strong>Type or speak. Watch the cursor move.</strong></p>

<p align="center">An open-source Android assistant for offline voice and text commands in English and Chinese.</p>

<p align="center">
  <a href="https://github.com/LarryWg/freedive/actions/workflows/android.yml"><img height="18" src="https://github.com/LarryWg/freedive/actions/workflows/android.yml/badge.svg?branch=main" alt="Android CI on main"></a>
  <a href="#quick-start"><img height="18" src="https://img.shields.io/badge/Android-8%2B-17835B?logo=android" alt="Android 8 and up"></a>
  <a href="build.gradle.kts"><img height="18" src="https://img.shields.io/badge/Kotlin-7155ce?logo=kotlin" alt="Kotlin"></a>
  <a href="LICENSE"><img height="18" src="https://img.shields.io/badge/MIT-1972b3" alt="MIT license"></a>
</p>

<p align="center">
  <a href="https://github.com/LarryWg/freedive/releases/latest/download/Freedive-Assist.apk"><strong>Download Assist · Android 12+</strong></a> ·
  <a href="https://github.com/LarryWg/freedive/releases/latest/download/Freedive.apk"><strong>Download Typed · Android 8+</strong></a>
</p>

<p align="center">
  Signed release · v0.1.0 · <a href="#try-the-development-build">Try new features from source</a>
</p>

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

These screens show the Android 12+ development builds. [Build Freedive Control](docs/control-commands.md) for the floating manta and screen actions. [Freedive Assist](docs/ANDROID.md#optional-assistant) can answer questions over your current app.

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

Ask where to find a setting, preview an action, or start a timer. Freedive runs on your phone without an account or a model download.

Choose **one** APK on your phone.

- [Freedive Assist](https://github.com/LarryWg/freedive/releases/latest/download/Freedive-Assist.apk) for **Android 12+** includes typing, optional voice input and screen guidance.
- [Freedive](https://github.com/LarryWg/freedive/releases/latest/download/Freedive.apk) for **Android 8+** is the typed version. It requests no permissions.

Open the downloaded APK and tap **Install**. If Android asks, temporarily allow installs from your browser or file manager, then turn that permission off after installation. [Release notes and checksums](https://github.com/LarryWg/freedive/releases/latest) · [Build from source](docs/ANDROID.md#build-or-install)

### Try your first command

1. Tap **Where is Tide?** to highlight Tide in the practice list.
2. Tap **Open it**, check the preview, then tap **Confirm**. You should see *High water at noon*.
3. Try **Open Reef** and tap **Change list** before confirming. The old approval is cancelled. Ask for Tide again and Freedive refuses to guess between the two Tide cards. Tap **Change list** again to restore a single Tide.

Explore the [command catalog and timer](https://github.com/LarryWg/freedive/blob/v0.1.0/docs/ANDROID.md#quick-tools), [launcher shortcuts](https://github.com/LarryWg/freedive/blob/v0.1.0/docs/ANDROID.md#launch-shortcuts), or [offline suggestions](https://github.com/LarryWg/freedive/blob/v0.1.0/docs/ANDROID.md#offline-suggestions).

### Freedive Assist · Android 12+

Voice and screen guidance are optional. For screen guidance, tap **Choose digital assistant** in Freedive Assist and follow the [v0.1.0 setup guide](https://github.com/LarryWg/freedive/blob/v0.1.0/docs/ANDROID.md#optional-assistant). Open Android Settings. When **Display** is visible, invoke the assistant, type `Where is Display?` and tap **Find**.

For a verified action across two apps, install the optional [Playlists demo](https://github.com/LarryWg/freedive/releases/latest/download/Playlists.apk). Tap **Ask assistant**, enter `Where is Weekend?` and tap **Find**. Choose **Open it** and **Confirm**. Freedive checks that the right playlist opened.

### Try the development build

These features are in [source](docs/ANDROID.md#build-from-source) and are newer than the signed v0.1.0 downloads.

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

- **Screen access.** When you invoke Assist, Android can share labels and layout. Assist keeps one snapshot in memory and requests no screenshots. Only the separate Control build can tap or scroll other apps.
- **Local commands.** The [parser](src/main/kotlin/dev/freedive/Commands.kt) and [destination suggestions](benchmarks/README.md) run on your device. Typed, Assist and Playlists use neither Internet access nor an accessibility service. Control uses Android Accessibility for screen actions and requests Internet access for optional model calls.
- **Approval.** `打开相机` previews a request to open the camera. Only **Confirm** hands it to Android. Editing, leaving the app, or tapping **Stop** cancels a pending preview.

## Contribute

A good first contribution is a [command test](src/test/kotlin/dev/freedive) that covers a successful request and one that should stop. See the [build and test commands](docs/ANDROID.md#build-or-install), [roadmap](docs/ROADMAP.md), and [contribution guide](.github/CONTRIBUTING.md).

[Research](docs/RESEARCH.md) · [Conventions](AGENTS.md) · [Security](.github/SECURITY.md) · [MIT license](LICENSE)
