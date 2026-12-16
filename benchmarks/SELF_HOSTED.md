# Benchmark a self-hosted model

This Python 3.10+ command sends the [frozen synthetic cases](MODELS.md) to one server you choose. It sends the classification prompt and one request at a time. The server never receives expected labels, previous requests, screenshots or voice data. No Android app, model download or Python package installation is required. Predictions cannot launch anything.

## Run a comparison

Start a server separately and use its advertised model ID or public alias. For example, with Qwen3-0.6B already running on SGLang, run this from the repository root.

```sh
python3 -m benchmarks.self_hosted --backend sglang \
  --base-url http://127.0.0.1:30000/v1 --model Qwen/Qwen3-0.6B \
  --no-thinking --split dev
```

Substitute the server and model arguments as needed. These are example configurations. Availability depends on the installed server, model template and device.

| Server guide | Example arguments | Request with `--no-thinking` |
| --- | --- | --- |
| [SGLang](https://docs.sglang.io/docs/basic_usage/openai_api_completions) | `--backend sglang --base-url http://127.0.0.1:30000/v1 --model Qwen/Qwen3-0.6B` | `chat_template_kwargs.enable_thinking=false` |
| [vLLM](https://docs.vllm.ai/en/stable/features/reasoning_outputs/) | `--backend vllm --base-url http://127.0.0.1:8000/v1 --model Qwen/Qwen3-0.6B` | `chat_template_kwargs.enable_thinking=false` |
| [Ollama](https://docs.ollama.com/api/openai-compatibility) | `--backend ollama --base-url http://127.0.0.1:11434/v1 --model qwen3:0.6b` | `reasoning_effort=none` |
| [llama.cpp](https://github.com/ggml-org/llama.cpp/blob/master/tools/server/README.md) | `--backend llama.cpp --base-url http://127.0.0.1:8080/v1 --model qwen3` | `reasoning_effort=none` |

Omit `--no-thinking` for models without a switch. Choose `--backend compatible` to use the common chat completions fields with another server. Each request uses temperature 0, a 32-token limit and no streaming, tools, redirects or retries. The client opens a fresh connection per request. The 30-second socket timeout can be changed with `--timeout` up to 300 seconds. Responses are capped at 64 KiB.

HTTP is limited to `127.0.0.1`, `localhost` (IPv4) and `[::1]`. Use HTTPS for another host. If the server needs a bearer token, set `FREEDIVE_API_KEY` in your environment and pass `--use-api-key` explicitly. Keep credentials out of arguments and URLs. Only use a trusted endpoint and a public model alias. Reports include the model argument and omit the server URL, headers, prompts and response bodies.

## Interpret the report

The default protocol accepts exactly one uppercase destination or `NONE` to abstain. Add `--json-schema` for servers that support structured chat completions. This requests an object such as `{"destination":"CAMERA"}` and checks the same allowlist locally. Verify schema support on your installation first. A failed request never falls back to a different protocol.

Use the [report fields](MODELS.md#read-the-report) to compare results. An incorrect or unsafe prediction or a measured error returns exit code 1. Argument errors return 2. A run that abstains on every example can still exit successfully, so compare `correct`, `missed` and `unsafe` together. The separate `failures_including_warmups` diagnostic includes unmeasured failures, such as HTTP status codes, malformed or truncated responses and timeouts.

One development pass sends 72 requests. After freezing the prompt and configuration, repeat with `--split heldout` for 130 requests per pass. Both `--warmups` and `--repeats` count full passes. Report the server revision, model hash, hardware, quantization, cache settings and cold or warm conditions alongside the JSON. Latency includes client parsing, transport and server queuing.

Run the local protocol tests without a model or external server.

```sh
python3 -m unittest -v benchmarks.test_self_hosted
```
