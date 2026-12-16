# Test SGLang prefix caching on Apple silicon

Measure how reusing a prompt affects [Freedive's synthetic classification benchmark](SELF_HOSTED.md). The Android app never contacts the server. This experiment uses one local client, no credentials and one outstanding request. The server can retain prompt tokens until it exits. Use synthetic data only.

## Prepare the server

Use an Apple silicon Mac with `uv`, Git and enough space for a separate Python environment and the [Qwen3-0.6B MLX 4-bit export](https://huggingface.co/mlx-community/Qwen3-0.6B-4bit/tree/73e3e38d981303bc594367cd910ea6eb48349da8). The [SGLang Metal guide](https://docs.sglang.io/docs/hardware-platforms/apple_metal) describes the platform requirements. These commands use [one SGLang revision](https://github.com/sgl-project/sglang/tree/adafc63d8943b4e080b4c7a821b53c8588b0f8cc) and the text runtime. Rust extensions and optional custom Metal kernels are unnecessary for this test.

In a separate terminal, use a new temporary directory. The platform manifest replaces the default manifest in this disposable checkout only.

```sh
lab=$(mktemp -d)
printf 'SGLang test directory %s\n' "$lab"
git init -q "$lab/sglang"
git -C "$lab/sglang" remote add origin https://github.com/sgl-project/sglang.git
git -C "$lab/sglang" sparse-checkout init --cone
git -C "$lab/sglang" sparse-checkout set python rust
git -C "$lab/sglang" fetch -q --depth 1 --filter=blob:none origin adafc63d8943b4e080b4c7a821b53c8588b0f8cc
git -C "$lab/sglang" checkout -q --detach FETCH_HEAD
cp "$lab/sglang/python/pyproject_other.toml" "$lab/sglang/python/pyproject.toml"
uv venv -p 3.12 "$lab/venv"
SGLANG_BUILD_RUST_EXTS=none uv pip install --python "$lab/venv/bin/python" \
    -e "$lab/sglang/python[srt_mps]" mlx==0.32.5 mlx-lm==0.32.2 transformers==5.19.0
"$lab/venv/bin/hf" download mlx-community/Qwen3-0.6B-4bit \
    --revision 73e3e38d981303bc594367cd910ea6eb48349da8 --local-dir "$lab/model"
(
    cd "$lab/model"
    echo '392e8d466d56100ada00eb82031fb854297fc9e389b7d303eba3af114e87bce2  model.safetensors' | shasum -a 256 -c -
    echo 'aeb13307a71acd8fe81861d94ad54ab689df773318809eed3cbe794b4492dae4  tokenizer.json' | shasum -a 256 -c -
    echo '253153d0738ceb4c668d2eff957714dd2bea0b56de772a9fdccd96cbf517e6a0  tokenizer_config.json' | shasum -a 256 -c -
)
```

Check that all three digests match before starting. Stop if a command fails.

## Run one condition at a time

Bind to loopback and keep this terminal open. Allow the server to finish its startup probe.

```sh
SGLANG_USE_MLX=1 HF_HUB_OFFLINE=1 "$lab/venv/bin/sglang" serve \
    --model-path "$lab/model" --served-model-name qwen3 \
    --host 127.0.0.1 --port 18792 --context-length 1024 \
    --max-total-tokens 2048 --max-running-requests 1 --mem-fraction-static 0.2 \
    --disable-prefill-cuda-graph --disable-decode-cuda-graph
```

In a second terminal at the Freedive repository root, check that the server advertises `qwen3`. Run the development split before the held-out split.

```sh
curl -fsS http://127.0.0.1:18792/v1/models
python3 -m benchmarks.self_hosted --backend sglang --model qwen3 \
    --base-url http://127.0.0.1:18792/v1 --no-thinking --split dev
python3 -m benchmarks.self_hosted --backend sglang --model qwen3 \
    --base-url http://127.0.0.1:18792/v1 --no-thinking --split heldout \
    --warmups 1 --repeats 30
```

Save the aggregate reports. Exit code 1 can indicate a quality failure. Check `failures_including_warmups` and both language error counts before comparing speed. Stop the server with Ctrl+C. Repeat with `--disable-radix-cache` appended to the server command, using a fresh process. Keep plain labels and the same model, template, memory budget and concurrency. The JSON schema mode on this build failed all 72 development requests.

## Interpret the comparison

One held-out warm-up pass sends 130 requests. Each measured pass sends the same 130 requests in file order, including 80 refusals. Thirty passes give 1,950 measured calls per language. The client measures the full loopback HTTP round trip including generation. Server startup and the warm-up pass are excluded.

Read `#new-token` and `#cached-token` on the server's prefill lines. Later passes can reuse the entire question as well as the shared system instruction. Repeating the fixture tests a favorable cache workload. It cannot predict the latency of novel user input, a busy server or a phone.

Stop the server when finished. The disposable checkout, virtual environment and weights are all under the directory printed at setup. Keep them outside the Freedive repository.
