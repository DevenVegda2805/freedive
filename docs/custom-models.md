# Use a custom model in Freedive Control

**Local commands cost $0 in model fees.** You can run [screen commands](control-commands.md) on Android 12 or newer without an account, a model download or a subscription. The separate Typed, Assist and Playlists APKs have no Internet permission. Control includes an optional client. You supply a server and any required credentials. The APK contains no model weights.

## Try a destination first

1. Open **Freedive Control → Screen controls and custom model → Set up a model**. You can try a destination with Accessibility turned off.
2. Enter a trusted Chat Completions base URL ending in `/v1`, the exact served model ID and an optional bearer key. For example, a server at `https://example.org/ai/v1` receives a POST to `https://example.org/ai/v1/chat/completions`. Do not include credentials, query parameters or fragments in the URL.
3. Leave the two USD rates blank if you do not know them. Enter both if you want an estimate. Tap **Use for this session**. The settings stay in the app process. **Forget model** clears them. Changing the server field clears the key and both rates. Changing the model clears the rates.
4. Type `Open Wi-Fi settings` and tap **Ask model**. Check the server name, destination and any returned token counts. Tap **Stop** to discard the suggestion or review the button naming the destination to open it. Opening a settings page does not change the setting.
5. For a local check, try `Do not open the camera`. Freedive should keep it on the device and show no action.

The regular **Run** and voice paths stay local. A failed local command never turns into a network call automatically.

## Choose a server

| Server | What to enter |
| --- | --- |
| [SGLang](https://docs.sglang.io/docs/basic_usage/openai_api_completions) | Use the served name. For the tested [Qwen3](https://huggingface.co/Qwen/Qwen3-0.6B) template, turn on **Disable thinking**. This sends `chat_template_kwargs.enable_thinking=false` and adds short examples for destination and literal requests. Leave it off if your server does not support this option. |
| [llama.cpp](https://github.com/ggml-org/llama.cpp/blob/master/tools/server/README.md) | Start `llama-server` separately and enter its model alias. We tested a Qwen2.5 Instruct GGUF in a separate process on an Android emulator. |
| [Ollama](https://docs.ollama.com/api/openai-compatibility), [vLLM](https://docs.vllm.ai/en/latest/serving/openai_compatible_server/) or another compatible endpoint | Check the model ID and response format. Template support and model behavior vary. These are compatibility options. See the [Android measurements](../benchmarks/CONTROL.md) for the exact combinations tested. |

Use HTTPS for a remote host. Plain HTTP works only for a server on `127.0.0.1` without a key. On Android that address points to Android itself. Other apps on a shared device could be listening on a local port. Check the server before sharing data. Redirects are refused.

For development, the [Apple silicon SGLang guide](../benchmarks/SGLANG.md) shows how to prepare a server. To test a server listening on the computer's loopback port 18792 with a single authorized emulator, use [Android Debug Bridge](https://developer.android.com/tools/adb).

```sh
adb reverse tcp:18792 tcp:18792
```

Set the app URL to `http://127.0.0.1:18792/v1` and use the server's model ID. The request reaches the computer even when the emulator is in airplane mode. Use synthetic inputs. When finished, forget the model and run `adb reverse --remove tcp:18792`.

## What does it cost?

Freedive charges nothing. A self-hosted model can use memory, battery, electricity or paid compute. Hosted services set their own rates. Use the provider's current USD prices per million input and output tokens. Enter zero only when there is no token fee.

| Illustrative rates per million | 1,000 input tokens + 250 output tokens |
| --- | ---: |
| Both blank | Unknown |
| $0 input and $0 output | $0 |
| $0.50 input and $2 output | $0.001 |

Multiply each token count by its rate, add the two amounts and divide by one million. The preflight example is illustrative. When a server reports usage, the app uses its actual counts to estimate the request cost. Without usage, check the provider's bill. The estimate excludes hosting, cached-token discounts, taxes, extra reasoning fees and minimum charges. Each request asks for at most 512 output tokens. There is no spending cap. Stop cancels the local result. A request already submitted can still be billed or logged.

## Plan an action in another app

Open the manta over the [Playlists demo](control-commands.md). Type `Tap Search`, hold the submit arrow for more options and select **Include these visible labels once**. Review the exact list and tap **Ask model**. Each proposed step needs a fresh confirmation, even with quick navigation on. A changed screen, expired review or unrecognized reply stops the plan. You can always run the same explicit request locally.

- The server receives fixed instructions and examples, your submitted goal, the model ID and only the eligible labels you selected for this request. Without labels it can propose a single Android destination. The server may retain requests. A label or goal can still reveal personal information. Keep private screens and credentials out of prompts.
- The client sends no screenshots, raw audio, editor contents from other apps or conversation history. A quoted value you type into your goal is part of that goal. Editing the goal clears label sharing. The client can reject sensitive, ambiguous or withdrawn requests before contacting the server.
- The [response parser](../src/control/kotlin/dev/freedive/PlannerJson.kt) expects one complete assistant message with a JSON array, such as `[{"tap":"Search"}]` or `[]`. It accepts a supported destination or a restricted plan of taps, pointing, scrolling and quoted text entry. It rejects extra prose, tool calls, arbitrary coordinates and truncated replies. A proposal still has to pass local target and action checks. Models can miss requests or suggest the wrong action. Review the result on screen.

## Describe a control when you don't know its name

Use **Include these visible labels once** and **Ask model** as above. On the Playlists home screen, try `Which button lets me look up a song?`. If the model returns `[{"point":"Search"}]`, review the suggestion to highlight **Search** without tapping it. A question can only produce a pointer, never a tap. The question and the label can be in different languages.

| Goal | Example visible label | Only permitted operation |
| --- | --- | --- |
| `Which button lets me narrow the results?` | Filter | Point |
| `¿Qué botón me permite ordenar la lista?` | Sort | Point |
| `哪个按钮能筛选结果？` | Filter | Point |
| `Tap the control that lets me narrow results` | Filter | Reviewed tap |

Freedive recognizes these kinds of control questions in English, Spanish, French, German, Portuguese, Chinese, Japanese and Korean. Explicit descriptions of what to tap are supported in English, Spanish, French, German and Chinese. For these taps, it sends only the [navigation labels](../src/control/kotlin/dev/freedive/ControlPlan.kt) in your selection, such as **Search**, **Filter** or **Expand**. No eligible label means no request. To target a literal button name instead, quote it: `Tap “Browse”`.

The examples describe what the client will allow, not a model accuracy measurement. Your model chooses a label or returns `[]`. A different operation, an unlisted label or extra steps invalidate the entire suggestion. The app still checks the screen again before acting.
