# Freedive for Android

[![Pip with the Android app](assets/product.webp)](https://larrywg.github.io/freedive/#film)

The site serves the launch film, [portrait short](https://larrywg.github.io/freedive/#cabin), captions, type and [Pip renders](../art/pip/) locally. The sketchbook replays two drawings from a physical Pixel 9. The short shows a separate drawing app on a Pixel 8a. [See the device checks](../docs/device-testing.md).

## Preview

The [live website](https://larrywg.github.io/freedive/) deploys from this folder through [GitHub Pages](../.github/workflows/pages.yml). Downloads link to the signed Control APK on GitHub Releases. To preview locally, run this command from the repository root.

```sh
python3 -m http.server 8080 --bind 127.0.0.1 --directory website
```

Open [localhost](http://127.0.0.1:8080/). The sketchbook loads data over HTTP. Test replay, scrubbing, voice playback, keyboard focus, reduced motion and both phone layouts before shipping.

To host the site elsewhere, serve this directory as static files. Keep the download link pointed at the [signed release](../docs/ANDROID.md#tests-and-packaging). Link directly to [the film](https://larrywg.github.io/freedive/#film) or [the sketchpad recording](https://larrywg.github.io/freedive/#cabin) to open the player with sound off until the viewer presses Play.

The phone recordings have direct links for [voice](https://larrywg.github.io/freedive/#voice), [answers](https://larrywg.github.io/freedive/#answer), [search](https://larrywg.github.io/freedive/#search), [pointing](https://larrywg.github.io/freedive/#point) and [stopping](https://larrywg.github.io/freedive/#stop). They open muted and respect reduced motion and data saving.

[Instrument Sans license](assets/OFL.txt) · [Caramel-2 voice generator](https://github.com/naklecha/caramel-2) · [Design guidance](https://github.com/Leonxlnx/taste-skill)
