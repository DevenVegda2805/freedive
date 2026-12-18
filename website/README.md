# Freedive for Android

[![Pip with the Android app](assets/product.webp)](https://larrywg.github.io/freedive/#film)

The [launch film](https://larrywg.github.io/freedive/#film) runs for one minute. It combines physical Pixel 9 footage with a new spoken request on an Android emulator. The [drawing short](https://larrywg.github.io/freedive/#cabin) shows 26 strokes in Slate on the emulator. The site serves the videos, captions, fonts and [Pip renders](../art/pip/) locally.

## Watch in real time

Both runs show Freedive on an Android emulator at 1×, including typing, pauses and waits. Select a chapter to play from that step. The test connections ran on a separate Mac. The new male voice repeats the original words. The video frames and timing are unchanged. [See the device checks](../docs/device-testing.md).

- [GPT-6.2-Sol Ultrafast](https://larrywg.github.io/freedive/#run) used Codex signed in with ChatGPT. Android received a synthetic voice sample. After nine successful goals, Pip opens the requested YouTube results but cannot verify them and hands control back. The [standard GPT recording](https://github.com/LarryWg/freedive/releases/download/v0.5.0/Freedive-GPT-Standard.mp4) shows all ten goals verified with Live mode off.
- [Qwen3.5-4B](https://larrywg.github.io/freedive/#qwen) ran on the Mac with llama.cpp. Android received the same synthetic command in both runs. Both recordings have English captions.

The [voice](https://larrywg.github.io/freedive/#voice), [email draft](https://larrywg.github.io/freedive/#draft) and [YouTube search](https://larrywg.github.io/freedive/#youtube) clips use the emulator. The [answer](https://larrywg.github.io/freedive/#answer), [search](https://larrywg.github.io/freedive/#search), [pointing](https://larrywg.github.io/freedive/#point) and [stop](https://larrywg.github.io/freedive/#stop) clips come from physical Pixel 9 devices.

## Preview

The [live website](https://larrywg.github.io/freedive/) deploys from this folder through [GitHub Pages](../.github/workflows/pages.yml). Downloads link to the signed Control APK on GitHub Releases. To preview locally, run this command from the repository root.

```sh
python3 -m http.server 8080 --bind 127.0.0.1 --directory website
```

Open [localhost](http://127.0.0.1:8080/). The sketchbook and chapter tracks load over HTTP. Test replay, chapter jumps, voice playback, keyboard focus, reduced motion and both phone layouts before shipping.

To host the site elsewhere, serve this directory as static files with WebVTT served as `text/vtt`. Keep the download link pointed at the [signed release](../docs/ANDROID.md#tests-and-packaging). Shared video links wait for Play or a chapter selection. Short clips open muted and respect reduced motion and data saving.

## Publishing recordings

The film player selects the wide or portrait edit when it opens, keeps it on rotation and falls back to the wide film if the portrait edit fails. Keep both cuts aligned with `assets/freedive.vtt`.

Keep each real-time recording in `assets/` with its captions and chapters. For example, the GPT player loads `run.mp4`, `run.vtt` and `run-chapters.vtt`. The Qwen player uses the same filenames with `qwen` in place of `run`. Each chapter cue supplies a button title and start time.

The `#how` section in [index.html](index.html) labels each recording with `data-run` and `data-qwen`. Both currently use `emulator`. Use `pixel` only for physical Pixel 9 footage. The GPT setting labels the voice clip and also enables `draft.mp4` and `youtube.mp4` and assumes all seven clips are from the phone when set to `pixel`.

[Instrument Sans license](assets/OFL.txt) · [Caramel-2 voice generator](https://github.com/naklecha/caramel-2) · [Design guidance](https://github.com/Leonxlnx/taste-skill)
