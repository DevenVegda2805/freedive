<h1 align="center"><img src="docs/media/manta.gif" width="82" align="middle" alt=""> Freedive</h1>

<p align="center">Control Android by voice or text.</p>

<p align="center">
  <a href="#quick-start"><strong>Install</strong></a> ·
  <a href="#android-demos">Demos</a> ·
  <a href="docs/ANDROID.md">Docs</a> ·
  <a href="README.zh-CN.md">简体中文</a>
</p>

<p align="center">
  <a href="docs/media/manta-voice.gif"><img src="docs/media/manta-voice.gif" width="32%" alt="Drag the manta across Android Home, open the typing field and tap the mic to listen"></a>
  <a href="docs/media/manta-scroll.gif"><img src="docs/media/manta-scroll.gif" width="32%" alt="Typed commands scroll Playlists down and up, then the cursor travels from its last position to Search"></a>
  <a href="docs/media/manta-plan.gif"><img src="docs/media/manta-plan.gif" width="32%" alt="Freedive opens Search, pauses for confirmation, enters Sea Glass and finds the 4:08 track"></a>
</p>

<p align="center">
  <a href="docs/media/manta-voice.gif"><strong>Talk or type</strong></a> ·
  <a href="docs/media/manta-scroll.gif"><strong>Scroll</strong></a> ·
  <a href="docs/media/manta-plan.gif"><strong>Find a song</strong></a>
</p>

**Development preview** · The floating manta isn’t in [v0.1.0](#quick-start) yet. We recorded the demos on Android 12 and 15 emulators with simulated speech recognition.

## Quick start

<p align="center">
  <a href="https://github.com/LarryWg/freedive/actions/workflows/android.yml"><img height="18" src="https://github.com/LarryWg/freedive/actions/workflows/android.yml/badge.svg?branch=main" alt="Android CI on main"></a>
  <a href="#quick-start"><img height="18" src="https://img.shields.io/badge/Android-8%2B-17835B?logo=android" alt="Android 8 and up"></a>
  <a href="build.gradle.kts"><img height="18" src="https://img.shields.io/badge/Kotlin-7155ce?logo=kotlin" alt="Kotlin"></a>
  <a href="LICENSE"><img height="18" src="https://img.shields.io/badge/MIT-1972b3" alt="MIT license"></a>
</p>

Freedive is an open-source assistant that works offline on your phone without an account or a model download. Ask where to find a setting, preview an action or start a timer in English or Chinese.

Choose **one** signed v0.1.0 APK for your phone.

- [**Freedive Assist**](https://github.com/LarryWg/freedive/releases/latest/download/Freedive-Assist.apk) for **Android 12+** includes typing, optional voice input and screen guidance.
- [**Freedive Typed**](https://github.com/LarryWg/freedive/releases/latest/download/Freedive.apk) for **Android 8+** takes typed commands and requests no permissions.

Open the downloaded APK and tap **Install**. If Android asks, temporarily allow installs from your browser or file manager, then turn that permission off after installation. [Release notes and checksums](https://github.com/LarryWg/freedive/releases/latest) · [Build from source](docs/ANDROID.md#build-or-install)

### Try your first command

1. Tap **Where is Tide?** to highlight Tide in the practice list.
2. Tap **Open it**, check the preview, then tap **Confirm**. You should see *High water at noon*.
3. Try **Open Reef** and tap **Change list** before confirming. The old approval is cancelled. Ask for Tide again and Freedive refuses to guess between the two Tide cards. Tap **Change list** again to restore a single Tide.

Explore the [command catalog and timer](https://github.com/LarryWg/freedive/blob/v0.1.0/docs/ANDROID.md#quick-tools), [launcher shortcuts](https://github.com/LarryWg/freedive/blob/v0.1.0/docs/ANDROID.md#launch-shortcuts), or [offline suggestions](https://github.com/LarryWg/freedive/blob/v0.1.0/docs/ANDROID.md#offline-suggestions).

### Freedive Assist · Android 12+

Voice input requires on-device recognition and a language pack. You can always type. For screen guidance, tap **Choose digital assistant** in Freedive Assist and follow the [v0.1.0 setup guide](https://github.com/LarryWg/freedive/blob/v0.1.0/docs/ANDROID.md#optional-assistant). Open Android Settings. When **Display** is visible, invoke the assistant, type `Where is Display?` and tap **Find**.

For a verified action across two apps, install the optional [Playlists demo](https://github.com/LarryWg/freedive/releases/latest/download/Playlists.apk). Tap **Ask assistant**, enter `Where is Weekend?` and tap **Find**. Choose **Open it** and **Confirm**. Freedive checks that the right playlist opened.

<details>
<summary>See the signed Assist release in Playlists · v0.1.0</summary>

<p align="center">
  <a href="docs/media/v0.1.0/ask.png"><img src="docs/media/v0.1.0/ask.png" width="32%" alt="Ask Assist where Weekend is in Playlists"></a>
  <a href="docs/media/v0.1.0/find.png"><img src="docs/media/v0.1.0/find.png" width="32%" alt="Weekend is highlighted with an Open it button"></a>
  <a href="docs/media/v0.1.0/confirm.png"><img src="docs/media/v0.1.0/confirm.png" width="32%" alt="Review the selected playlist and choose Confirm, Edit or Stop"></a>
</p>

<p align="center"><strong>Ask · Find · Confirm</strong></p>

</details>

## Android demos

### Floating manta preview

Tap the manta to type with the mic off. Tap the microphone and the manta appears above the field as soon as Android is ready to listen. Tap the white Stop button to cancel, or tap the manta to switch back to typing.

<p align="center">
  <a href="docs/media/manta-mic.gif"><img src="docs/media/manta-mic.gif" width="504" alt="Close-up of Control phone changing to Starting voice, Talk or type and Listening, then folding back into a circle"></a>
</p>

In the Control preview, the manta can sit at the edge of Settings. In Playlists, say `Tap Search` and follow the cursor to the button. Tap the red badge to stop an action. The Assist preview shows how to check `18 × 4` without leaving the app.

<p align="center">
  <a href="docs/media/manta-settings.png"><img src="docs/media/manta-settings.png" width="32%" alt="The floating manta at the right edge of Android Settings"></a>
  <a href="docs/media/floating-manta.gif"><img src="docs/media/floating-manta.gif" width="32%" alt="A simulated Tap Search transcript sends the cursor to Search and opens the song field"></a>
  <a href="docs/media/assist-answer.png"><img src="docs/media/assist-answer.png" width="32%" alt="Freedive Assist answers 18 times 4 with 72 over Playlists"></a>
</p>

<p align="center"><strong>Settings · Search · Quick math</strong></p>

### Try the development build

[Build from source](docs/ANDROID.md#build-from-source) to try the three demos below. We recorded them on an Android 15 emulator in airplane mode. The captions open the original videos.

<p align="center">
  <a href="docs/media/practice.gif"><img src="docs/media/practice.gif" width="32%" alt="Circle Tide, point to Reef and convert five miles to kilometres in the practice list"></a>
  <a href="docs/media/screen-guide.gif"><img src="docs/media/screen-guide.gif" width="32%" alt="Assist circles Apps, points to Battery and draws a wave in Android Settings"></a>
  <a href="docs/media/guide-playlists.gif"><img src="docs/media/guide-playlists.gif" width="32%" alt="Move the guide, find Weekend and confirm that the right playlist opened"></a>
</p>

<p align="center">
  <a href="docs/media/practice.mp4?raw=true"><strong>Practice</strong></a> ·
  <a href="docs/media/screen-guide.mp4?raw=true"><strong>Draw</strong></a> ·
  <a href="docs/media/guide-playlists.mp4?raw=true"><strong>Playlists</strong></a>
</p>

- Tap **Circle Tide** in the practice list. Follow the button through [all six marks](docs/media/practice.mp4?raw=true) and tap **Stop** to clear them. No assistant setup needed.
- Type `18 × 4` or `5 miles to km` on the [home screen](docs/media/home-live.png). The answer appears as you type.
- With Assist, ask `Time in Tokyo` or `What is 15% of 80?` above your current app. Try [Circle Apps, Point to Battery or Draw a wave](docs/ANDROID.md#mark-the-screen) in Settings. **Stop** closes the panel.
- Tap or swipe the arrow beside the prompt to [move the guide](docs/media/guide-playlists.mp4?raw=true) without losing what you typed.

<details>
<summary>More commands and setup tips</summary>

- Enter `9 am in Vancouver to Tokyo` or `2027-01-02 9 am in Vancouver to Tokyo` and tap **Preview** to see [both local dates and times](docs/ANDROID.md#offline-answers).
- Select `5 miles` or `9 am in Vancouver to Tokyo` in another app and choose [Freedive Math](docs/ANDROID.md#calculate-selected-text) or **Freedive Assist Math**. The answer appears without changing the original text.
- Add the [home screen widget](docs/ANDROID.md#launch-shortcuts) or look up installed apps in [My apps](docs/ANDROID.md#open-an-installed-app). With Playlists installed, open Android Settings and invoke Assist. Enter `Launch app Playlists` using the exact app name on your phone. Tap **Preview** and check the package before confirming.
- Scroll to [Assistant setup](docs/ANDROID.md#optional-assistant) in Freedive Assist to check the gesture, offline speech engine and microphone permission. You can type without setting up voice.
- Tap **Labels** to browse or filter text from the current screen. Use the arrows beside **Find** to see more matches. Tap a unique label to highlight it.

</details>

## What stays in your control

In Settings, ask Assist to `Pull up WiFi for me`. Review the suggestion, then confirm the destination. Android opens the Internet settings page and leaves Wi-Fi off. [Watch the GIF](docs/media/wifi-handoff.gif) · [Android 12 video · 16s](docs/media/wifi-handoff.mp4?raw=true)

<p align="center">
  <a href="docs/media/wifi-offer.png"><img src="docs/media/wifi-offer.png" width="32%" alt="Assist suggests opening Wi-Fi settings"></a>
  <a href="docs/media/wifi-preview.png"><img src="docs/media/wifi-preview.png" width="32%" alt="Freedive previews the destination and waits for confirmation"></a>
  <a href="docs/media/wifi-arrival.png"><img src="docs/media/wifi-arrival.png" width="32%" alt="Android opens the Internet settings page with the Wi-Fi switch still off"></a>
</p>

- **Assist screen access.** Android can share labels and layout when you invoke the assistant. Freedive Assist keeps one snapshot in memory and requests no screenshots. Assist cannot tap other apps.
- **Local commands.** The [parser](src/main/kotlin/dev/freedive/Commands.kt) and [destination suggestions](benchmarks/README.md) run on your device. The signed v0.1.0 APKs request neither Internet access nor an accessibility service. Apps you open may use the Internet.
- **Approval.** `打开相机` previews a request to open the camera. Only **Confirm** hands it to Android. Editing, leaving the app, or tapping **Stop** cancels a pending preview.

## Contribute

A good first contribution is a [command test](src/test/kotlin/dev/freedive) that covers a successful request and one that should stop. See the [build and test commands](docs/ANDROID.md#build-or-install), [roadmap](docs/ROADMAP.md), and [contribution guide](.github/CONTRIBUTING.md).

[Research](docs/RESEARCH.md) · [Conventions](AGENTS.md) · [Security](.github/SECURITY.md) · [MIT license](LICENSE)
