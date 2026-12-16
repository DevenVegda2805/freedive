# Test SGLang prefix caching on Apple silicon

Measure how reusing a prompt affects [Freedive's synthetic classification benchmark](SELF_HOSTED.md). This experiment uses one local Python client, no credentials and one outstanding request. For the optional Android client, see [model setup](../docs/custom-models.md) and the [Control evaluation](CONTROL.md). The server can retain prompt tokens until it exits. Use synthetic data only.

## Prepare the server

Use an Apple silicon Mac with `uv`, Git and enough space for a separate Python environment and the [Qwen3-0.6B MLX 4-bit export](https://huggingface.co/mlx-community/Qwen3-0.6B-4bit/tree/73e3e38d981303bc594367cd910ea6eb48349da8). The model card and [server license](https://github.com/sgl-project/sglang/blob/adafc63d8943b4e080b4c7a821b53c8588b0f8cc/LICENSE) both specify Apache-2.0. The [SGLang Metal guide](https://docs.sglang.io/docs/hardware-platforms/apple_metal) describes the platform requirements. These commands use [one SGLang revision](https://github.com/sgl-project/sglang/tree/adafc63d8943b4e080b4c7a821b53c8588b0f8cc) and the text runtime. Rust extensions and optional custom Metal kernels are unnecessary for this test.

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

Bind to loopback and keep this terminal open. Allow the server to finish its startup probe. The command below enables the default cache. To start with caching off, append `--disable-radix-cache` to the last line.

```sh
SGLANG_USE_MLX=1 HF_HUB_OFFLINE=1 "$lab/venv/bin/sglang" serve \
    --model-path "$lab/model" --served-model-name qwen3 \
    --host 127.0.0.1 --port 18792 --context-length 1024 \
    --max-total-tokens 2048 --max-running-requests 1 --mem-fraction-static 0.2 \
    --disable-prefill-cuda-graph --disable-decode-cuda-graph
```

In a second terminal at the Freedive repository root, wait for the health check to succeed and check that the server advertises `qwen3`. Run each command separately. Review the development report before running the held-out split.

```sh
curl -fsS http://127.0.0.1:18792/health
curl -fsS http://127.0.0.1:18792/v1/models
python3 -m benchmarks.self_hosted --backend sglang --model qwen3 \
    --base-url http://127.0.0.1:18792/v1 --no-thinking --split dev
python3 -m benchmarks.self_hosted --backend sglang --model qwen3 \
    --base-url http://127.0.0.1:18792/v1 --no-thinking --split heldout \
    --warmups 1 --repeats 30
```

Save the aggregate reports. Exit code 1 can indicate a quality failure. Check `failures_including_warmups` and both language error counts before comparing speed. Stop the server with Ctrl+C after each condition. To reproduce both pairs below, use four fresh processes in the order off, on, on, off. Keep plain labels and the same model, template, memory budget and concurrency. The JSON schema mode on this build failed all 72 development requests.

## Interpret the comparison

One held-out warm-up pass sends 130 requests. Each measured pass sends the same 130 requests in file order, including 80 refusals. Thirty passes give 1,950 measured calls per language. The client measures the full loopback HTTP round trip including generation. Server startup and the warm-up pass are excluded.

Read `#new-token` and `#cached-token` on the server's prefill lines. Start after the model listing, check that all 4,102 chat requests completed and discard the first 202 prefill lines for development and warm-up. Later passes can reuse the entire question as well as the shared system instruction. Repeating the fixture tests a favorable cache workload. It cannot predict the latency of novel user input, a busy server or a phone.

Stop the server when finished. The disposable checkout, virtual environment and weights are all under the directory printed at setup. Keep them outside the Freedive repository.

## Apple M5 results

Four independent SGLang processes served Qwen3-0.6B MLX 4-bit on the same shared 16 GB Mac running macOS 26.5.1. The test used Python 3.12.14, PyTorch 2.13.0 and the versions above. The [Freedive client](https://github.com/LarryWg/freedive/blob/102a8e63aa3b19200909138b5b67de232c8dc43c/benchmarks/self_hosted.py) requested temperature zero and no thinking. The host was on AC power when sampled and reported no thermal warning. Other host work varied.

| Run order | Prefix cache | English p50 / p95 (ms) | Chinese p50 / p95 (ms) |
| ---: | --- | ---: | ---: |
| 1 | off | 31.09 / 43.97 | 31.56 / 46.07 |
| 2 | on | 23.86 / 29.45 | 23.81 / 29.31 |
| 3 | on | 24.05 / 32.18 | 23.90 / 31.77 |
| 4 | off | 24.25 / 29.59 | 24.12 / 29.94 |

For every measured request with caching enabled, the server processed one new token and reused a median of 120. With caching disabled, it processed a median of 121 new tokens. The first pair showed 23.3% lower English p50 and 24.6% lower Chinese p50 with caching. In the reverse order, p50 fell by only 0.8% and 0.9% while p95 increased by 8.7% and 6.1%. Two pairs on a shared host show token reuse but cannot establish a consistent speedup.

All 16,408 chat requests across development, warm-up and measurement returned valid labels. The client exited with code 1 in all eight evaluations because of incorrect predictions. Each held-out run got 30 of 1,500 positive requests right and made 90 false proposals on 2,400 refusals. That averages **one correct destination out of 50 and three false proposals out of 80** per pass. Repetition adds no new accuracy cases.

The output counts changed with the cache setting. Over 30 held-out passes, both runs with caching off had 180 wrong destinations and 1,290 misses each. Both runs with caching on had 150 wrong and 1,320 misses each. On development, false proposals rose from one to two on 42 refusals with caching on. These observations do not establish a cause. This configuration fails the refusal and coverage requirements for app use.
