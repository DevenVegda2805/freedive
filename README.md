<h1 align="center">
  <img src="docs/media/logo.png" width="112" height="112" alt="Pip and the pearl cursor"><br>
  Freedive
</h1>

<p align="center">
  <strong>Tell Pip what you want to do on your phone.</strong><br>
  Speak or type a goal. Follow Pip’s little pearl cursor. Tap the red square to stop.
</p>

<p align="center">
  <a href="https://larrywg.github.io/freedive/">Website</a> ·
  <a href="https://github.com/LarryWg/freedive/releases/latest/download/Freedive-Control.apk">Download APK</a> ·
  <a href="docs/custom-models.md">Choose a model</a> ·
  <a href="README.zh-CN.md" title="简体中文">中文</a>
</p>

<p align="center">
  <img src="docs/media/freedive.webp" width="100%" alt="Pip and a pearl cursor next to a Pixel 9 drawing a whale.">
</p>

## Quick start

To try the new planner, [build Freedive Control from this checkout](docs/ANDROID.md) for Android 12 or later. The [latest published APK](https://github.com/LarryWg/freedive/releases/latest) may have different controls.

Open [the new Freedive workspace](docs/pip-workspace.md) to chat, watch Pip work on your screen or choose a separate display on Android 16+. The setup guide is optional. There’s no Freedive account.

1. In the setup guide or chat header, choose a model. Sign in, enter an API key, use Gemini Nano on a supported phone or [connect your own server](docs/local-models.md).
2. For phone tasks, open **Settings → Accessibility** and enable **Freedive Control** in Android Accessibility.
3. In Freedive settings, turn on **Agent mode** to share visible text and controls with your model. On Android 14 or later you can also share screenshots. Both options start off.
4. For voice, tap **Settings → Microphone** in Freedive and allow access. You can always type instead.
5. Choose **Watch Pip** and send a request, or tap **Show Pip**, then tap the floating Pip. Type or say *“Open Clock and show me the stopwatch.”* Watch for the selected tab. You can also open Pip with the [Ask Pip tile or assistant gesture](docs/ANDROID.md#optional-assistant).

With **Agent mode** enabled, **Quick navigation** runs hands-free by default. Your model picks a step, Pip previews it, rechecks the target and acts. Pip looks at the result before continuing. If the outcome is unclear, check the app before asking again. Sensitive actions such as signing in, sending, buying and deleting stay with you.

Turn off **Quick navigation** in Settings to review each step. If your model struggles with the new tools, try [Classic planner](docs/control-commands.md#choose-how-pip-works) with Quick navigation on.

[Watch GPT](https://larrywg.github.io/freedive/#run) · [Watch Qwen](https://larrywg.github.io/freedive/#qwen) · Both Android emulator recordings play at 1×.

To give Pip several requests, enable **[Keep listening after a task](docs/ANDROID.md#voice)** and tap the mic once. Turn on **Talk while Pip works** to interrupt a task or ask about a recent answer. Tap Stop to end the session.

In **Settings → [Live sessions](docs/custom-models.md#live-sessions)**, GPT-Live combines voice and screen sharing with Android actions. Gemini Live supports conversation about your screen. Each uses your own API key and a new Android sharing prompt. ChatGPT sign-in supports text and images in Pip. The [Realtime option](docs/custom-models.md#live-mode) shares partial transcripts and screen updates.

Ask *“What’s a lap time?”* for a [floating answer](docs/control-commands.md#answers-over-apps). Drag the bubble to move it or tap it to switch sides.

![Pip draws a kitten and a whale on two Pixel 9 recordings, stroke by stroke.](docs/media/ink.gif)

With streaming enabled, Pip can sketch as the first strokes arrive. Tap **Save** to keep the picture, or [watch Pip draw in Slate](https://larrywg.github.io/freedive/#cabin).

[Device results](docs/device-testing.md) · [Speed tests](docs/performance.md)

[Android guide](docs/ANDROID.md) · [Troubleshooting](docs/troubleshooting.md) · [Screen controls](docs/control-commands.md) · [Website](website/) · [Pip in Blender](art/pip/) · [Contribute](.github/CONTRIBUTING.md) · [Security](.github/SECURITY.md) · [MIT](LICENSE)
