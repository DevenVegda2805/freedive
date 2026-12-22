# Freedive for Android

[Watch the beta demos](https://larrywg.github.io/freedive/#demos) · [Download Freedive Control 0.7.0 Beta 1](https://github.com/LarryWg/freedive/releases/download/v0.7.0-beta.1/Freedive-Control.apk) · [Known issues](https://github.com/LarryWg/freedive/releases/tag/v0.7.0-beta.1)

[![Pip in both themes](assets/beta/themes.webp)](https://larrywg.github.io/freedive/#setup)

## Beta recordings

All seven clips come from the signed Control beta on Android 16 emulators with sample data. The model runs used Qwen3.5-4B on a Mac. Phone tasks shared text and controls with the local server. Screen images stayed off.

| Recording | What happened |
| --- | --- |
| [Kitten](https://larrywg.github.io/freedive/#demo-drawing) | A local test server replayed the [24 strokes](assets/kitten.json). Pip drew them in its own canvas. The finished picture holds for an extra 1.7 seconds. |
| [Clock](https://larrywg.github.io/freedive/#demo-command) | One typed request launched Clock and selected Stopwatch. The clip includes every wait. |
| [Files](https://larrywg.github.io/freedive/#demo-virtual) | Pip opened Files on Android’s simulated display. The user tapped Open here and dragged the preview. A pause before takeover is trimmed. |
| [Background stopwatch](https://larrywg.github.io/freedive/#demo-stopwatch) | With Clock already on the second display, Pip started the stopwatch and checked that the button changed to Pause. |
| [Floating reply](https://larrywg.github.io/freedive/#demo-reply) | Pip explained a widget on the home screen. The user moved and dismissed the answer. A pause before dragging is trimmed. |
| [Chat](https://larrywg.github.io/freedive/#demo-chat) | Qwen answered a question about fireflies with screen access off. |
| [First run](https://larrywg.github.io/freedive/#demo-setup) | The user stepped through all five setup screens without connecting a provider. |

These are selected examples. In separate attempts, Pip couldn’t verify a Calendar request or opening a specific folder in Files. The model declined a question about cats in Agent mode. Use Chat for general questions. See [what the beta supports](https://github.com/LarryWg/freedive/blob/v0.7.0-beta.1/docs/pip-workspace.md).

## Earlier recordings

The [36-second launch film](https://larrywg.github.io/freedive/#film) follows Pip from a voice request to a 22-stroke whale. It combines Pixel 9 and emulator recordings with Blender animation, music and sound effects. The separate [drawing short](https://larrywg.github.io/freedive/#cabin) shows 26 strokes in Slate on the emulator. The site serves the videos, captions, fonts and [Pip renders](../art/pip/) locally.

## Watch in real time

Both earlier runs show Freedive on an Android emulator at 1×, including typing, pauses and waits. Select a chapter to play from that step. The test connections ran on a separate Mac. The new male voice repeats the original words. The video frames and timing are unchanged. [See the device checks](../docs/device-testing.md).

- [GPT-6.2-Sol Ultrafast](https://larrywg.github.io/freedive/#run) used Codex signed in with ChatGPT. Android received a synthetic voice sample. After nine successful goals, Pip opens the requested YouTube results but cannot verify them and hands control back. The [standard GPT recording](https://github.com/LarryWg/freedive/releases/download/v0.5.0/Freedive-GPT-Standard.mp4) shows all ten goals verified with Live mode off.
- [Qwen3.5-4B](https://larrywg.github.io/freedive/#qwen) ran on the Mac with llama.cpp. Android received the same synthetic command in both runs. Both recordings have English captions.

The [voice](https://larrywg.github.io/freedive/#voice), [email draft](https://larrywg.github.io/freedive/#draft) and [YouTube search](https://larrywg.github.io/freedive/#youtube) clips use the emulator. The [answer](https://larrywg.github.io/freedive/#answer), [search](https://larrywg.github.io/freedive/#search), [pointing](https://larrywg.github.io/freedive/#point) and [stop](https://larrywg.github.io/freedive/#stop) clips come from physical Pixel 9 devices.

## Preview

The [live website](https://larrywg.github.io/freedive/) deploys from this folder through [GitHub Pages](../.github/workflows/pages.yml). Downloads link to the signed Control APK on GitHub Releases. To preview locally, run this command from the repository root.

```sh
python3 -m http.server 8080 --bind 127.0.0.1 --directory website
```

Open [localhost](http://127.0.0.1:8080/). The sketchbook and chapter tracks load over HTTP. Test replay, chapter jumps, voice playback, keyboard focus, reduced motion and both phone layouts before shipping.

To host the site elsewhere, serve this directory as static files with WebVTT served as `text/vtt`. Keep the download link pointed at the [signed release](../docs/ANDROID.md#tests-and-packaging). The chapter players wait for Play or a chapter selection. Shared beta clips open muted and respect reduced motion and data saving. When changing beta versions, update the direct links, setup guide and QR code together. Scan the code to verify its destination.

## Publishing recordings

Keep each beta clip, WebP poster and English WebVTT file under the same name in `assets/beta/`. The inline README previews use GIFs in that folder. The original widescreen film works on all screen sizes. Keep `assets/freedive.mp4`, its English captions in `assets/freedive.vtt` and the still in `assets/film-poster.webp` together. Export an H.264 MP4 with AAC audio and the metadata at the start of the file for progressive playback.

Keep each real-time recording in `assets/` with its captions and chapters. For example, the GPT player loads `run.mp4`, `run.vtt` and `run-chapters.vtt`. The Qwen player uses the same filenames with `qwen` in place of `run`. Each chapter cue supplies a button title and start time.

The `#how` section in [index.html](index.html) labels each recording with `data-run` and `data-qwen`. Both currently use `emulator`. Use `pixel` only for physical Pixel 9 footage. The GPT setting labels the voice clip and also enables `draft.mp4` and `youtube.mp4` and assumes all seven clips are from the phone when set to `pixel`.

[Instrument Sans license](assets/OFL.txt) · [Caramel-2 voice generator](https://github.com/naklecha/caramel-2) · [Design guidance](https://github.com/Leonxlnx/taste-skill)
