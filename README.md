<p align="center">
  <img src="docs/media/manta.gif" width="160" alt="Freedive’s animated manta, modeled and rendered in Blender">
</p>

<h3 align="center">Freedive</h3>

<p align="center"><strong>See the next step before you tap.</strong></p>

<p align="center">An open-source Android assistant for offline voice and text commands in English and Chinese.</p>

<p align="center">
  <a href="https://github.com/LarryWg/freedive/actions/workflows/android.yml"><img height="18" src="https://github.com/LarryWg/freedive/actions/workflows/android.yml/badge.svg?branch=main" alt="Android CI on main"></a>
  <a href="#quick-start"><img height="18" src="https://img.shields.io/badge/Android-8%2B-17835B?logo=android" alt="Android 8 and up"></a>
  <a href="build.gradle.kts"><img height="18" src="https://img.shields.io/badge/Kotlin-7155ce?logo=kotlin" alt="Kotlin"></a>
  <a href="LICENSE"><img height="18" src="https://img.shields.io/badge/MIT-1972b3" alt="MIT license"></a>
</p>

<br>

<p align="center">
  <a href="#quick-start"><strong>Install</strong></a> ·
  <a href="#design-preview">Demo</a> ·
  <a href="ANDROID.md">Docs</a> ·
  <a href="CONTRIBUTING.md">Contribute</a>
</p>

<p align="center"><strong>English</strong> · <a href="README.zh-CN.md">简体中文</a></p>

<br>

<p align="center">
  <a href="docs/media/guide.mp4?raw=true"><img src="docs/media/freedive.png" width="100%" alt="Watch the design preview. Freedive between Android Settings and the Playlists confirmation screen"></a>
</p>

## Design preview

The screenshots and recordings show a development build. The manta, squid cursor, hand-drawn marks, sketches, and inline answers are still in development. [Quick start](#quick-start) covers what you can try on the main branch today.

<p align="center">
  <a href="docs/media/home.png"><img src="docs/media/home.png" width="23%" alt="Freedive home with Tide and Reef practice cards"></a>
  <a href="docs/media/point.png"><img src="docs/media/point.png" width="23%" alt="A curved arrow points to Battery in Android Settings"></a>
  <a href="docs/media/answer.png"><img src="docs/media/answer.png" width="23%" alt="The answer 43.2 appears above Settings"></a>
  <a href="docs/media/playlist.png"><img src="docs/media/playlist.png" width="23%" alt="Freedive asks for confirmation before opening Weekend in Playlists"></a>
</p>

<table>
  <tr>
    <td width="38%" align="center">
      <a href="docs/media/guide.gif"><img src="docs/media/guide.gif" width="166" alt="Freedive circles Apps, draws a wave, then shows a calculation over Android Settings"></a>
    </td>
    <td>
      <p><strong>One screen, three requests</strong></p>
      <p><code>Circle Apps</code> marks the label in Android Settings. You decide when to tap.</p>
      <p><code>Draw a wave</code> draws over the screen. Try <code>画星星</code> for a star.</p>
      <p><code>What is 18% of 240?</code> shows <strong>43.2</strong> in place.</p>
      <p>Results clear automatically. Tap the pencil to edit or <strong>Stop</strong> to close the guide.</p>
      <p><a href="docs/media/guide.mp4?raw=true"><strong>Watch the guide</strong></a> · 22 seconds</p>
      <p><a href="docs/media/playlist.mp4?raw=true"><strong>Watch playlist approval</strong></a> · 23 seconds</p>
      <p><a href="docs/media/cursor.gif"><strong>See the squid cursor</strong></a> · Slow motion</p>
    </td>
  </tr>
</table>

## Quick start

Ask where to find a setting, preview an action, or start a timer. Freedive runs on your phone without an account or a model download.

Use JDK 17, Android SDK Platform 35, and Build Tools 35.0.0. Set `ANDROID_HOME` to your SDK directory and connect a device or start an emulator. The wrapper downloads Gradle 8.11.1 on first use.

### Freedive · Android 8+

Install the typed demo from the project root. It requests no permissions.

```sh
./gradlew installTypedDebug
```

1. Tap **Where is Tide?** to highlight Tide in the practice list.
2. Tap **Open it**, check the preview, then tap **Confirm**. You should see *High water at noon*.
3. Try **Open Reef** and tap **Change list** before confirming. The old approval is cancelled. Ask for Tide again and Freedive refuses to guess between the two Tide cards.

Explore the [command catalog and timer](ANDROID.md#quick-tools), [launcher shortcuts](ANDROID.md#launch-shortcuts), or [offline suggestions](ANDROID.md#offline-suggestions).

### Freedive Assist · Android 12+

Install the assistant for on-device speech and guidance over other apps.

```sh
./gradlew installAssistantDebug
```

Follow the [assistant setup guide](ANDROID.md#optional-assistant) to enable voice or select Freedive Assist as your digital assistant. Both are optional. With the assistant selected, open Android Settings and ask `Where is Display?` while the label is visible.

For a verified action across two apps, install [Playlists](ANDROID.md#verify-an-action-across-two-apps) with `./gradlew :playlist:installDebug`. Tap **Ask assistant**, enter `Where is Weekend?`, then choose **Open it** and **Confirm**. Freedive checks that the right playlist opened.

## What stays in your control

- **Screen access.** Android can share labels and layout when you invoke the assistant. Freedive keeps one snapshot in memory and requests no screenshots. It cannot tap other apps.
- **Local commands.** The [parser](src/main/kotlin/dev/freedive/Commands.kt) and [destination suggestions](benchmarks/README.md) run on your device. None of the three apps requests Internet access or an accessibility service.
- **Approval.** `打开相机` previews a request to open the camera. Only **Confirm** hands it to Android. Editing, leaving the app, or tapping **Stop** cancels a pending preview.

## Contribute

A good first contribution is a [command test](src/test/kotlin/dev/freedive) that covers a successful request and one that should stop. See the [build and test commands](ANDROID.md#build-or-install), [roadmap](ROADMAP.md), and [contribution guide](CONTRIBUTING.md).

[Research](RESEARCH.md) · [Conventions](AGENTS.md) · [Security](SECURITY.md) · [MIT license](LICENSE)
