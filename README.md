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

**v0.2.0 prerelease · Emulator testing only.** The demos above use Android 12 and 15 emulators and simulated speech results.

<p align="center">
  <a href="https://github.com/LarryWg/freedive/releases/download/v0.2.0/Freedive-Control.apk"><strong>Download Control · Android 12+</strong></a> ·
  <a href="https://github.com/LarryWg/freedive/releases/tag/v0.2.0">Other APKs and checksums</a>
</p>

## Quick start

<p align="center">
  <a href="https://github.com/LarryWg/freedive/actions/workflows/android.yml"><img height="18" src="https://github.com/LarryWg/freedive/actions/workflows/android.yml/badge.svg?branch=main" alt="Android CI on main"></a>
  <a href="#quick-start"><img height="18" src="https://img.shields.io/badge/Android-8%2B-17835B?logo=android" alt="Android 8 and up"></a>
  <a href="build.gradle.kts"><img height="18" src="https://img.shields.io/badge/Kotlin-7155ce?logo=kotlin" alt="Kotlin"></a>
  <a href="LICENSE"><img height="18" src="https://img.shields.io/badge/MIT-1972b3" alt="MIT license"></a>
</p>

Freedive is an open-source Android assistant. Its built-in commands work offline without an account or a model download.

We haven’t tested physical phones, manufacturer-specific settings or real microphone input. [Download the stable release (v0.1.0)](https://github.com/LarryWg/freedive/releases/tag/v0.1.0) for the earlier feature set.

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

### The floating manta

Tap the manta to type with the mic off. Tap the microphone and the manta appears above the field as soon as Android is ready to listen. Tap the white Stop button to cancel, or tap the manta to switch back to typing.

<p align="center">
  <a href="docs/media/manta-mic.gif"><img src="docs/media/manta-mic.gif" width="504" alt="Close-up of Control phone changing to Starting voice, Talk or type and Listening, then folding back into a circle"></a>
</p>

In [Control](docs/control-commands.md), the manta can sit at the edge of Settings. In Playlists, say `Tap Search` and follow the cursor to the button. Tap the red badge to stop an action. Assist can answer `18 × 4` without leaving the app.

<p align="center">
  <a href="docs/media/manta-settings.png"><img src="docs/media/manta-settings.png" width="32%" alt="The floating manta at the right edge of Android Settings"></a>
  <a href="docs/media/floating-manta.gif"><img src="docs/media/floating-manta.gif" width="32%" alt="A simulated Tap Search transcript sends the cursor to Search and opens the song field"></a>
  <a href="docs/media/assist-answer.png"><img src="docs/media/assist-answer.png" width="32%" alt="Freedive Assist answers 18 times 4 with 72 over Playlists"></a>
</p>

<p align="center"><strong>Settings · Search · Quick math</strong></p>

### More to try

These three recordings use an Android 15 emulator in airplane mode. Tap a caption for the original video. You can also [build from source](docs/ANDROID.md#build-from-source).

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
- Hold the mic or submit arrow to open the Assist tools. Tap or swipe the handle to [move the guide](docs/media/guide-playlists.mp4?raw=true) without losing what you typed.

<details>
<summary>More commands and setup tips</summary>

- Enter `9 am in Vancouver to Tokyo` or `2027-01-02 9 am in Vancouver to Tokyo` and tap **Preview** to see [both local dates and times](docs/ANDROID.md#offline-answers).
- Select `5 miles` or `9 am in Vancouver to Tokyo` in another app and choose [Freedive Math](docs/ANDROID.md#calculate-selected-text) or **Freedive Assist Math**. The answer appears without changing the original text.
- Add the [home screen widget](docs/ANDROID.md#launch-shortcuts) or look up installed apps in [My apps](docs/ANDROID.md#open-an-installed-app). With Playlists installed, open Android Settings and invoke Assist. Enter `Launch app Playlists` using the exact app name on your phone. Tap the submit arrow and check the package before confirming.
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

- **Direct requests.** Control can immediately open apps and settings pages, start new timers and navigate familiar controls. Turn off direct requests in the app and **Quick navigation** in the manta to review those actions. Control remembers both switches on this device. Typed and Assist start with previews. Shared data, replacements and model suggestions need review. A changed target or a lost window stops a pending action.
- **Screen access.** Only Control offers the optional Android Accessibility service. It reads available Android labels and control states while in use. Some screens are protected or have no usable labels. Freedive takes no screenshots. Assist can guide you from a snapshot Android shares when you invoke it.
- **Cost and privacy.** Local commands have **$0 model fees**. Typed, Assist and Playlists have no Internet permission. In Control, **Ask model** sends the goal and any labels you explicitly include to your chosen server. It can charge per token. [Check prices and see the tested llama.cpp and SGLang configurations](docs/custom-models.md).
- **Languages.** The interface is in English or Simplified Chinese. Fixed [command forms](docs/languages.md) cover 32 languages. Save your own exact wording for a destination in [My phrases](docs/languages.md#teach-a-phrase). Voice input needs a compatible installed on-device speech pack. Broader phrasing depends on the model and may fail.

## Contribute

A good first contribution is a [command test](src/test/kotlin/dev/freedive) that covers a successful request and one that should stop. See the [build and test commands](docs/ANDROID.md#build-or-install), [roadmap](docs/ROADMAP.md), and [contribution guide](.github/CONTRIBUTING.md).

[Research](docs/RESEARCH.md) · [Conventions](AGENTS.md) · [Security](.github/SECURITY.md) · [MIT license](LICENSE)
