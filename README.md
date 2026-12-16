<h1 align="center">
  <img src="docs/media/freedive.png" width="100%" alt="Freedive">
</h1>

<p align="center">
  <a href="docs/media/guide.mp4?raw=true"><strong>▶ Watch preview</strong></a> ·
  <a href="#quick-start">Quick start</a> ·
  <a href="ANDROID.md">Android guide</a>
</p>

**Freedive** is an open-source Android assistant that runs on your phone. Ask where to find a setting, preview an action, or start a timer in English or Chinese. The prototype works offline without an account or a model download.

## Design preview

The screenshots and recordings show a development build. The manta, hand-drawn marks, sketches, and inline answers are still in development. [Quick start](#quick-start) covers what you can try on the main branch today.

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
    </td>
  </tr>
</table>

## Quick start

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

<p align="center">
  <a href="docs/media/manta.gif"><img src="docs/media/manta.gif" width="158" alt="The manta from the design preview swims through its listening animation"></a><br>
  <sub>Freedive’s manta, modeled and rendered in Blender.</sub>
</p>

[Research](RESEARCH.md) · [Conventions](AGENTS.md) · [Security](SECURITY.md) · [MIT license](LICENSE)
