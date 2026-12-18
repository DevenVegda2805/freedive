<h1 align="center"><img src="docs/media/manta.gif" width="82" align="middle" alt=""> Freedive</h1>

<p align="center">Control Android by voice or text.</p>

<p align="center">
  <a href="#quick-start"><strong>Install</strong></a> ·
  <a href="#android-demos">Demos</a> ·
  <a href="docs/ANDROID.md">Docs</a> ·
  <a href="README.zh-CN.md">简体中文</a>
</p>

<p align="center">
  <a href="docs/media/search-from-home.mp4?raw=true"><strong>From Home to Google results · Pixel 10 Pro · 13 seconds</strong></a>
</p>

<p align="center">
  <a href="docs/media/search-from-home.mp4?raw=true"><img src="docs/media/search-from-home.gif" width="300" alt="From Home, type “search for axolotl” into Freedive. Google opens with photos and a description."></a>
</p>

Type `search for axolotl` in the [source build](docs/control-commands.md#search-from-home) and tap the arrow once. Freedive opens Google and submits the search.

**[Watch Google, Clock and YouTube from Home (38 seconds)](docs/media/pixel-from-home.mp4?raw=true)** · One continuous take on a physical Pixel. Each request starts on the launcher.

<p align="center">
  <a href="https://github.com/LarryWg/freedive/releases/download/v0.2.1/Freedive-demo.mp4"><strong>Watch the v0.2.1 demo (20s)</strong></a> ·
  <a href="https://github.com/LarryWg/freedive/releases/download/v0.2.1/Freedive-Control.apk"><strong>Download Control · Android 12+</strong></a> ·
  <a href="https://github.com/LarryWg/freedive/releases/tag/v0.2.1">Other APKs and checksums</a>
</p>

## Quick start

<p align="center">
  <a href="https://github.com/LarryWg/freedive/actions/workflows/android.yml"><img height="18" src="https://github.com/LarryWg/freedive/actions/workflows/android.yml/badge.svg?branch=main" alt="Android CI on main"></a>
  <a href="#quick-start"><img height="18" src="https://img.shields.io/badge/Android-8%2B-17835B?logo=android" alt="Android 8 and up"></a>
  <a href="build.gradle.kts"><img height="18" src="https://img.shields.io/badge/Kotlin-7155ce?logo=kotlin" alt="Kotlin"></a>
  <a href="LICENSE"><img height="18" src="https://img.shields.io/badge/MIT-1972b3" alt="MIT license"></a>
</p>

Freedive is an open-source Android assistant. In Control, choose a model you already use or ask Android to use Gemini Nano when it’s available.

We tested the v0.2.1 prerelease on emulators only. Real microphone input remains unverified. [Download the stable release (v0.1.0)](https://github.com/LarryWg/freedive/releases/tag/v0.1.0) for the earlier feature set.

Choose an assistant from the [signed v0.2.1 downloads](https://github.com/LarryWg/freedive/releases/tag/v0.2.1). Add Playlists for a practice screen.

| APK | Android | What to try |
| --- | --- | --- |
| [Control](https://github.com/LarryWg/freedive/releases/download/v0.2.1/Freedive-Control.apk) | 12+ | Use the floating manta to inspect a screen, tap, scroll and type. Enable Accessibility only if you want screen control. Includes Assist and an optional model client. |
| [Assist](https://github.com/LarryWg/freedive/releases/download/v0.2.1/Freedive-Assist.apk) | 12+ | Ask by voice or text. Invoke the digital assistant for one-screen guidance. |
| [Typed](https://github.com/LarryWg/freedive/releases/download/v0.2.1/Freedive.apk) | 8+ | Type commands without granting any permissions. |
| [Playlists](https://github.com/LarryWg/freedive/releases/download/v0.2.1/Playlists.apk) | 12+ | Search an invented song library. This separate demo requires no account. |

Open the APK and tap **Install**. If prompted, temporarily allow your browser or file manager to install apps, then turn that access off. [Check a download](docs/ANDROID.md#build-or-install) · [SHA256SUMS](https://github.com/LarryWg/freedive/releases/download/v0.2.1/SHA256SUMS)

### Choose a model in Control

The picker is in the [source build](docs/ANDROID.md#build-from-source). The v0.2.1 APK has a manual server form.

Open **Screen controls and models → Choose a model**. You can try it with Accessibility off.

| What you have | What to choose |
| --- | --- |
| A supported phone with Gemini Nano ready | **Gemini Nano · Android** |
| An API key | **OpenAI**, **Anthropic · Claude**, **Google Gemini**, **OpenRouter** or **DeepSeek** |
| A server running on the phone | **Ollama**, **LM Studio** or **Custom** for another port |
| A compatible server such as vLLM | **Custom · OpenAI-compatible** and its HTTPS base URL |

For a server, tap **List available models** and pick a chat model, or type its ID. Tap **Use for this session**, enter `Open Wi-Fi settings` and tap **Ask model**. Review the suggestion before opening Settings. [Setup and privacy](docs/custom-models.md)

### Try a task in Control

1. Open **Screen controls and models** (**Screen controls and custom model** in v0.2.1). Read what Android Accessibility allows. To try it, enable Freedive Control in Accessibility settings, return and choose **Show the manta**.
2. In a [source build](docs/ANDROID.md#build-from-source), go Home and tap the manta. Type `search for axolotl`. Check the Google preview and press the arrow once. Freedive opens Google and submits the query.
3. Try `find manta rays on YouTube`, `search for Kyoto on Maps` or `open clock` from the same place. [How search works](docs/control-commands.md#search-from-home)

On v0.2.1, open Playlists and ask `Search this app for “Sea Glass”`. Check the proposed entry in the Song field. Approve it once, or tap **Stop** to cancel.

**[Source build only](docs/ANDROID.md#build-from-source) (not in v0.2.1).** On the Playlists home screen, enter `Look up “Sea Glass” in this app` and approve the Song entry. Freedive waits for the match and shows `02 · Sea Glass · 4:08`. If the song is already visible, `How long is Sea Glass?` reads its duration without tapping anything. Back on the Playlists home screen, try `Which button lets me look up a song?` with a [model of your choice](docs/custom-models.md#describe-a-control-when-you-dont-know-its-name): review the labels before sharing them, then review any suggestion to highlight a control without tapping it.

In a source build, try `Write “Try later” near Weekend` or `Draw a heart`. The [screen guide](docs/ANDROID.md#mark-the-screen) places ink away from known controls and clears it when you stop or the screen changes.

[More screen commands](docs/control-commands.md) · [Supported languages](docs/languages.md) · [Custom models and cost](docs/custom-models.md)

### Try a command in Typed or Assist

1. Tap **Where is Tide?** to highlight Tide in the practice list.
2. Tap **Open it**, check the preview, then tap **Confirm**. You should see *High water at noon*.
3. Try **Open Reef** and tap **Change list** before confirming. The old approval is cancelled. Ask for Tide again and Freedive refuses to guess between the two Tide cards. Tap **Change list** again to restore a single Tide.

Explore the [command catalog and timer](docs/ANDROID.md#quick-tools), [launcher shortcuts](docs/ANDROID.md#launch-shortcuts), or [command suggestions](docs/ANDROID.md#command-suggestions).

### Freedive Assist · Android 12+

Voice and screen guidance are optional. For screen guidance, tap **Choose digital assistant** in Freedive Assist and follow the [setup guide](docs/ANDROID.md#optional-assistant). Open Android Settings. When **Display** is visible, invoke the assistant, type `Where is Display?` and tap **Find**.

For a verified action across two apps, install the optional [Playlists demo](https://github.com/LarryWg/freedive/releases/download/v0.2.1/Playlists.apk). Tap **Ask assistant**, enter `Where is Weekend?` and tap **Find**. Choose **Open it** and **Confirm**. Freedive checks that the right playlist opened.

## Android demos

<p align="center">
  <a href="docs/media/manta-listen.gif"><img src="docs/media/manta-listen.gif" width="32%" alt="The manta listens, folds back to the text field, then listens again when the mic is tapped"></a>
  <a href="docs/media/manta-tap.gif"><img src="docs/media/manta-tap.gif" width="32%" alt="The cursor travels to Search in Playlists and opens the Song field"></a>
  <a href="docs/media/manta-confirm.gif"><img src="docs/media/manta-confirm.gif" width="32%" alt="After confirmation, Freedive enters Sea Glass and finds the track with a duration of 4:08"></a>
</p>

<p align="center"><strong>Speak · Follow the cursor · Confirm the entry</strong></p>

**[59-second highlights](docs/media/pixel-highlights.mp4?raw=true) · [Full walkthrough (5:03)](docs/media/pixel-tour.mp4?raw=true)**

Watch the source build on a [physical Pixel 10 Pro](docs/ANDROID.md#pixel-10-pro) running Android 16. Qwen2.5 ran on a Mac. The voice scenes use simulated transcripts.

Drag the manta where you want it. Tap it to type with the mic off. Tap the microphone to speak. The white Stop button cancels voice input.

<p align="center">
  <a href="docs/media/manta-voice.gif"><img src="docs/media/manta-voice.gif" width="32%" alt="Drag the manta across Android Home, open the prompt and tap the mic"></a>
  <a href="docs/media/manta-scroll.gif"><img src="docs/media/manta-scroll.gif" width="32%" alt="Type Scroll down and Scroll up in Playlists and watch the cursor move"></a>
  <a href="docs/media/manta-plan.gif"><img src="docs/media/manta-plan.gif" width="32%" alt="Open Search, review the Song field and find Sea Glass in Playlists"></a>
</p>

<p align="center">
  <a href="docs/media/manta-voice.mp4?raw=true"><strong>Move the manta</strong></a> · <a href="docs/media/manta-scroll.mp4?raw=true"><strong>Scroll a list</strong></a> · <a href="docs/media/manta-plan.mp4?raw=true"><strong>Find a song</strong></a>
</p>

Select a caption for the full recording. You can also [watch a simulated voice request open Search](docs/media/floating-manta.gif) or [try more Control commands](docs/control-commands.md).

- Tap **Circle Tide** in the practice list to try six ways of marking a target. **Stop** clears the marks.
- Type `18 × 4` or `5 miles to km` on the home screen. The answer appears as you type.
- In Settings, ask Assist to [circle Apps, point to Battery or draw a wave](docs/ANDROID.md#mark-the-screen). Hold the mic or submit arrow to open the tools and move the guide.

<details>
<summary>More commands and setup tips</summary>

- Enter `9 am in Vancouver to Tokyo` or `2027-01-02 9 am in Vancouver to Tokyo` and tap **Preview** to see [both local dates and times](docs/ANDROID.md#built-in-answers).
- Select `5 miles` or `9 am in Vancouver to Tokyo` in another app and choose [Freedive Math](docs/ANDROID.md#calculate-selected-text) or **Freedive Assist Math**. The answer appears without changing the original text.
- Add the [home screen widget](docs/ANDROID.md#launch-shortcuts) or look up installed apps in [My apps](docs/ANDROID.md#open-an-installed-app). With Playlists installed, open Android Settings and invoke Assist. Enter `Launch app Playlists` using the exact app name on your phone. Tap the submit arrow and check the package before confirming.
- Scroll to [Assistant setup](docs/ANDROID.md#optional-assistant) in Freedive Assist to check the gesture, speech engine and microphone permission. You can type without setting up voice.
- Tap **Labels** to browse or filter text from the current screen. Use the arrows beside **Find** to see more matches. Tap a unique label to highlight it.

</details>

## What stays in your control

Try `Tap Search` in Playlists. Tap the manta with the red badge before the cursor arrives and Search stays closed. Stop can’t undo a completed tap. For a quick calculation, Assist can show the answer over the current app.

<p align="center">
  <a href="docs/media/manta-settings.png"><img src="docs/media/manta-settings.png" width="32%" alt="The manta floats at the right edge of Android Settings"></a>
  <a href="docs/media/manta-action.png"><img src="docs/media/manta-action.png" width="32%" alt="While the cursor moves to Search the manta shows a red Stop badge"></a>
  <a href="docs/media/assist-answer.png"><img src="docs/media/assist-answer.png" width="32%" alt="Assist displays 18 × 4 = 72 above Playlists"></a>
</p>

- **Direct requests.** Control can immediately open apps and settings pages, start new timers and navigate familiar controls. Turn off direct requests in the app and **Quick navigation** in the manta to review those actions. Control remembers both switches on this device. Typed and Assist start with previews. Shared data, replacements and model suggestions need review. A changed target or a lost window stops a pending action.
- **Screen access.** Only Control offers the optional Android Accessibility service. It reads available Android labels and control states while in use. Some screens are protected or have no usable labels. Freedive takes no screenshots. Assist can guide you from a snapshot Android shares when you invoke it.
- **Model requests.** Tap **Ask model** to share a goal and any labels you select. Hosted providers may store requests and charge for use. [Review data sharing and cost estimates](docs/custom-models.md).
- **Languages.** The interface is in English or Simplified Chinese. Fixed [command forms](docs/languages.md) cover 32 languages. Save your own exact wording for a destination in [My phrases](docs/languages.md#teach-a-phrase). Voice input needs a compatible installed on-device speech pack. Broader phrasing depends on the model and may fail.

## Contribute

A good first contribution is a [command test](src/test/kotlin/dev/freedive) that covers a successful request and one that should stop. See the [build and test commands](docs/ANDROID.md#build-or-install), [roadmap](docs/ROADMAP.md), and [contribution guide](.github/CONTRIBUTING.md).

[Research](docs/RESEARCH.md) · [Conventions](AGENTS.md) · [Security](.github/SECURITY.md) · [MIT license](LICENSE)
