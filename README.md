<h1 align="center">
  <a href="https://larrywg.github.io/freedive/"><img src="docs/media/logo.png" width="112" height="112" alt="Pip and the pearl cursor"></a><br>
  Freedive
</h1>

<p align="center">
  <strong>An open-source Android companion that works in your apps.</strong><br>
  Ask Pip by voice or text. Watch each step, change your mind or tap Stop.
</p>

<h3 align="center"><a href="https://github.com/LarryWg/freedive/releases/download/v0.7.0-beta.1/Freedive-Control.apk">Download Freedive Control beta for Android 12+</a></h3>
<p align="center">
  0.7.0 Beta 1 · 103 MB ·
  <a href="https://github.com/LarryWg/freedive/releases/tag/v0.7.0-beta.1">Known issues</a> ·
  <a href="https://larrywg.github.io/freedive/#demos">Watch demos</a> ·
  <a href="https://github.com/LarryWg/freedive/releases/latest">Stable release</a> ·
  <a href="README.zh-CN.md">简体中文</a>
</p>

<p align="center">
  <img src="docs/media/freedive.webp" width="100%" alt="Pip and a pearl cursor next to a Pixel 9 drawing a whale.">
</p>

## Watch Pip work

<p align="center">
  <a href="https://larrywg.github.io/freedive/#demo-drawing"><img width="31%" src="website/assets/beta/drawing.gif" alt="Pip draws a sleepy kitten with a pink heart"></a>
  <a href="https://larrywg.github.io/freedive/#demo-command"><img width="31%" src="website/assets/beta/command.gif" alt="Pip opens Clock and selects Stopwatch"></a>
  <a href="https://larrywg.github.io/freedive/#demo-virtual"><img width="31%" src="website/assets/beta/virtual.gif" alt="Pip opens Files on a second display before the user brings it to the main screen"></a>
</p>

- [**Draw a kitten**](https://larrywg.github.io/freedive/#demo-drawing). Pip draws 24 strokes from a recorded model response. You can edit the sketch or save it.
- [**Open Clock and go to Stopwatch**](https://larrywg.github.io/freedive/#demo-command). Watch one request from typing to the selected tab, with every wait included.
- [**Open Files on a second display**](https://larrywg.github.io/freedive/#demo-virtual). Chat stays on the main screen until you tap **Open here**. You can also [start a stopwatch in the background](https://larrywg.github.io/freedive/#demo-stopwatch). Background needs an unlocked Android 16+ phone and a compatible display. [Set up or close the preview](https://github.com/LarryWg/freedive/blob/v0.7.0-beta.1/docs/pip-workspace.md#try-a-second-display).

These clips show the signed beta on an Android 16 emulator. The Clock, Files and question demos use Qwen3.5-4B running on a Mac. The Files demo uses Android’s simulated secondary display and trims a pause before takeover.

## Try the beta

<p align="center">
  <a href="https://larrywg.github.io/freedive/#demo-setup"><img width="31%" src="website/assets/beta/setup.gif" alt="Pip’s five optional setup steps"></a>
  <a href="https://larrywg.github.io/freedive/#demo-reply"><img width="31%" src="website/assets/beta/reply.gif" alt="Pip explains a widget on the home screen and the reply is moved aside"></a>
  <a href="https://larrywg.github.io/freedive/#demo-chat"><img width="31%" src="website/assets/beta/chat.gif" alt="Pip answers a question about fireflies without screen sharing"></a>
</p>

1. [Meet Pip](https://larrywg.github.io/freedive/#demo-setup) and [choose a model](https://github.com/LarryWg/freedive/blob/v0.7.0-beta.1/docs/custom-models.md). You don’t need a Freedive account. Your provider may require sign-in or charge for requests.
2. [Chat in Freedive](https://larrywg.github.io/freedive/#demo-chat) without Accessibility. Open **Settings → Appearance** to choose [light](website/assets/beta/light.webp), [dark](website/assets/beta/dark.webp) or your phone’s theme.
3. For **Watch Pip**, enable **Freedive Control** in Android Accessibility. Turn on **Agent mode** to share visible text and controls with your model. Screenshots are a separate choice on Android 14+.
4. Tap **Show Pip** and ask a question over another app. [Move or dismiss the reply](https://larrywg.github.io/freedive/#demo-reply) while the input bar stays available. Tap the red square to cancel pending steps.

[![Pip between the new light and dark Android themes](website/assets/beta/themes.webp)](https://larrywg.github.io/freedive/#setup)

> Popups, keyboards and changing layouts can interrupt Pip. The beta can also report success too early. Check the result in the app before repeating a request. Android can still finish actions it already accepted.

[Beta guide](https://github.com/LarryWg/freedive/blob/v0.7.0-beta.1/docs/pip-workspace.md) · [Live voice and screen sharing](https://github.com/LarryWg/freedive/blob/v0.7.0-beta.1/docs/custom-models.md#live-sessions) · [Beta source](https://github.com/LarryWg/freedive/tree/v0.7.0-beta.1) · [Stable download](https://github.com/LarryWg/freedive/releases/latest)

[Website](https://larrywg.github.io/freedive/) · [Earlier recordings](https://larrywg.github.io/freedive/#how) · [Build for Android](docs/ANDROID.md) · [Troubleshooting](docs/troubleshooting.md) · [Device results](docs/device-testing.md) · [Pip in Blender](art/pip/) · [Contribute](.github/CONTRIBUTING.md) · [Security](.github/SECURITY.md) · [MIT](LICENSE)
