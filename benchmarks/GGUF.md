# Compare a local GGUF with llama.cpp

Run inference on an Apple silicon Mac or an arm64 Android test device. The [benchmark client](SELF_HOSTED.md) runs on the host and sends one synthetic request at a time. The runtime stays outside the Freedive APK. No source build or new app permission is needed. Predictions cannot launch actions.

Use two terminals, Python 3.10+, curl, tar and shasum. For Android, install [ADB](https://developer.android.com/tools/adb) and authorize debugging on a disposable test device. Set `ANDROID_SERIAL` if several devices are connected. Use a trusted device with enough free storage for the model and unpacked runtime (about 1 GB combined for this example). Leave memory for the OS, model, context and scratch buffers. A native throughput test stalled on a 2.5 GB emulator under heavy host load.

## Choose a model in terminal 1

Create a temporary directory outside the repository.

```sh
work=$(mktemp -d)
```

For the pinned [Qwen3-0.6B Q8_0](https://huggingface.co/Qwen/Qwen3-0.6B-GGUF/tree/23749fefcc72300e3a2ad315e1317431b06b590a) example, download the Apache-2.0 weights and verify the digest. Stop if any download or checksum fails.

```sh
model="$work/Qwen3-0.6B-Q8_0.gguf"
base=https://huggingface.co/Qwen/Qwen3-0.6B-GGUF/resolve/23749fefcc72300e3a2ad315e1317431b06b590a
curl -fL "$base/Qwen3-0.6B-Q8_0.gguf" -o "$model"
sha=9465e63a22add5354d9bb4b99e90117043c7124007664907259bd16d043bb031
printf '%s  %s\n' "$sha" "$model" | shasum -a 256 -c -
```

To use your own single-file chat GGUF, skip the download and set `model` to its absolute path. Verify the publisher’s digest and license. Check that the runtime supports the model architecture, quantization and embedded chat template. Use a distinct public alias in both commands and omit `--reasoning off` and `--no-thinking` if the template lacks a thinking switch. Keep weights out of Git.

### Another chat model

We also tested [SmolLM2-360M-Instruct Q8_0](https://huggingface.co/HuggingFaceTB/SmolLM2-360M-Instruct-GGUF/tree/593b5a2e04c8f3e4ee880263f93e0bd2901ad47f) on macOS. To repeat it, use the following Apache-2.0 export instead of the Qwen3 download.

```sh
model="$work/smollm2-360m-instruct-q8_0.gguf"
base=https://huggingface.co/HuggingFaceTB/SmolLM2-360M-Instruct-GGUF/resolve/593b5a2e04c8f3e4ee880263f93e0bd2901ad47f
curl -fL "$base/smollm2-360m-instruct-q8_0.gguf" -o "$model"
sha=48ab3034d0dd401fbc721eb1df3217902fee7dab9078992d66431f09b7750201
printf '%s  %s\n' "$sha" "$model" | shasum -a 256 -c -
```

Use `--alias smollm2` and omit `--reasoning off` on the server. Use `--model smollm2` and omit `--no-thinking` in the client. Keep `--json-schema`.

## Start one server in terminal 1

The [llama.cpp b13361](https://github.com/ggml-org/llama.cpp/releases/tag/b13361) archives include the MIT license and shared libraries. Keep the extracted files together. Both commands bind to loopback and disable the web UI. Other local processes can reach the server while it runs.

### macOS arm64

```sh
release=https://github.com/ggml-org/llama.cpp/releases/download/b13361
curl -fL "$release/llama-b13361-bin-macos-arm64.tar.gz" -o "$work/mac.tar.gz"
sha=37b5ee4943c0beba867aa256c050c895eaf85ba7c238afbe09a3bf4e75568dc9
printf '%s  %s\n' "$sha" "$work/mac.tar.gz" | shasum -a 256 -c - &&
  tar -xzf "$work/mac.tar.gz" -C "$work" &&
  "$work/llama-b13361/llama-server" -m "$model" --alias qwen3 \
    --host 127.0.0.1 --port 18791 --no-ui --cors-origins localhost \
    -t 2 -c 1024 -np 1 --reasoning off
```

### Android arm64

Check that the device reports `arm64-v8a`. Use a new temporary directory and a free port. If forwarding fails, leave existing forwards alone and choose a different port throughout.

```sh
adb shell getprop ro.product.cpu.abi
release=https://github.com/ggml-org/llama.cpp/releases/download/b13361
curl -fL "$release/llama-b13361-bin-android-arm64.tar.gz" -o "$work/android.tar.gz"
sha=90adcb6566a50d434e2fdd14ec7e3c26c3f69221cf4b376707e9ad5dc02f0b05
printf '%s  %s\n' "$sha" "$work/android.tar.gz" | shasum -a 256 -c - &&
  tar -xzf "$work/android.tar.gz" -C "$work" &&
  remote=$(adb shell -T mktemp -d /data/local/tmp/freedive-gguf.XXXXXX) &&
  test -n "$remote" &&
  adb push "$work/llama-b13361" "$remote/" &&
  adb push "$model" "$remote/model.gguf" &&
  adb shell sha256sum "$remote/model.gguf"
```

Compare the device digest to the model digest before starting.

```sh
adb forward --no-rebind tcp:18791 tcp:18791 &&
  adb shell -tt "cd '$remote/llama-b13361' && exec env LD_LIBRARY_PATH=. \
    ./llama-server -m ../model.gguf --alias qwen3 \
    --host 127.0.0.1 --port 18791 --no-ui --cors-origins localhost \
    -t 2 -c 1024 -np 1 --reasoning off"
```

## Evaluate in terminal 2

From the repository root, wait for the server to load. Check for a healthy response, then run the 72 development cases. For a slow device, add `--timeout 120` to the benchmark command.

```sh
curl -fsS http://127.0.0.1:18791/health
python3 -m benchmarks.self_hosted --backend llama.cpp \
  --base-url http://127.0.0.1:18791/v1 --model qwen3 \
  --no-thinking --json-schema --split dev
```

Freeze the settings before switching to `--split heldout`. Report the model digest, hardware, server options and [quality and latency counts](MODELS.md#read-the-report). Android times include the ADB round trip. Exit 1 can mean the model failed the quality checks even when inference succeeded.

## Qwen3 pilot

One development pass preceded one held-out pass per server. Both servers answered all 202 requests without protocol errors. Neither configuration met the [app evaluation criteria](../docs/RESEARCH.md#evaluation-protocol). On the Android emulator the model got 20/30 development destinations right and proposed a destination on 33/42 refusals.

| Held-out condition | Correct | Wrong | Missed | False proposals | English p50 / p95 | Chinese p50 / p95 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Apple M5, 16 GB, macOS 26.5.1 | 30/50 | 20 | 0 | 62/80 | 134.95 / 174.49 ms | 125.37 / 158.74 ms |
| API 35 arm64 emulator, 4 cores, 4 GB | 29/50 | 20 | 1 | 57/80 | 280.10 / 1,892.54 ms | 253.68 / 784.12 ms |

The emulator ran on the same shared Mac with a 120-second socket timeout. The model recognized 16/25 English and 13/25 Chinese targets there. It made 30/40 English and 27/40 Chinese false proposals. Each percentile covers 65 requests, including refusals. The server could reuse prompt prefixes. Host load varied and the tails are provisional. These measurements exclude model loading and cannot predict physical phone latency or battery use.

## SmolLM2 pilot

The second model also completed all 202 requests on the M5. On held-out requests it recognized 15/25 English and 7/25 Chinese destinations, chose 26 wrong destinations and missed two. It made false proposals on 37/40 English and 38/40 Chinese refusals. No protocol errors occurred. Using the same client with a different model is useful for testing compatibility. Both models failed the refusal checks.

## Clean up in terminal 1

Press Ctrl+C and wait for the server to exit. For Android, remove only the forward you created and its temporary files.

```sh
adb forward --remove tcp:18791
adb shell rm -r "$remote"
```

For either platform, remove the temporary host directory. Keep any original GGUF you supplied outside that directory.

```sh
rm -r "$work"
```
