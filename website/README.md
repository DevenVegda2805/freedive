# Freedive for Android

[![Pip with the Android app](assets/product.webp)](assets/freedive.mp4?raw=true)

The site serves the launch film, [portrait short](assets/24-strokes.mp4?raw=true), captions, type and [Pip renders](../art/pip/) locally. The sketchbook replays two drawings from a physical Pixel 9. The short shows a separate drawing app on a Pixel 8a. [See the device checks](../docs/device-testing.md).

## Preview

The [live website](https://larrywg.github.io/freedive/) deploys from this folder through [GitHub Pages](../.github/workflows/pages.yml). Downloads link to the signed Control APK on GitHub Releases. To preview locally, run this command from the repository root.

```sh
python3 -m http.server 8080 --bind 127.0.0.1 --directory website
```

Open [localhost](http://127.0.0.1:8080/). The sketchbook loads data over HTTP. Test replay, scrubbing, voice playback, keyboard focus, reduced motion and both phone layouts before shipping.

To host the site, serve `index.html`, `site.css`, `site.js`, `ink.js`, `assets/` and the matching `Freedive.apk` from one directory. Use a [verified build](../docs/ANDROID.md#tests-and-packaging) for distribution. Keep the download label in sync with what you ship.

[Instrument Sans license](assets/OFL.txt) · [Caramel-2 voice generator](https://github.com/naklecha/caramel-2) · [Design guidance](https://github.com/Leonxlnx/taste-skill)
