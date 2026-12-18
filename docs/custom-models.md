# Choose a model in Freedive Control

Use the [Control source build](ANDROID.md#build-from-source) on Android 12 or newer. Open **Screen controls and models → Choose a model**. The signed v0.2.1 APK has the older manual server form.

| What you have | Choose | What you need |
| --- | --- | --- |
| A phone with [Gemini Nano](https://developers.google.com/ml-kit/genai/prompt/android/get-started) ready | **Gemini Nano · Android** | Android must report the model as available. Freedive does not start a download. |
| An API key | [OpenAI](https://developers.openai.com/api/reference/resources/models/methods/list), [Anthropic · Claude](https://platform.claude.com/docs/en/api/openai-sdk), [Google Gemini](https://ai.google.dev/gemini-api/docs/openai), [OpenRouter](https://openrouter.ai/docs/api/reference/overview) or [DeepSeek](https://api-docs.deepseek.com/) | A key with access to a chat model. For Claude, use a workspace-scoped key. |
| A server running on your phone | [Ollama](https://docs.ollama.com/api/openai-compatibility) or [LM Studio](https://lmstudio.ai/docs/developer/openai-compat) | The presets use `127.0.0.1` on ports `11434` and `1234` respectively. |
| Another Chat Completions server, including vLLM | **Custom · OpenAI-compatible** | A base URL ending in `/v1` and a bearer key if required. |

Freedive cannot use a desktop CLI login or a chat app’s subscription. The API key goes directly to the selected service. Use a restricted key and set any spending limit with your provider.

## Try a destination first

1. Pick a provider. For a server, enter your key if required and tap **List available models**. This requests `GET /models` under the displayed base URL. It sends no goal or screen labels. Filter the list and select a chat model. If your server omits a model or does not list models, type its ID. A listing alone does not guarantee chat access.
2. Tap **Use for this session**. You can leave prices blank. The model, key and rates live in memory until you choose **Forget model**, replace the session or the app process ends. Switching providers starts a blank form. Editing a custom URL clears its key and rates. Changing the model clears the rates.
3. Enter `Open Wi-Fi settings` and tap **Ask model**. Check the destination, then open it or tap **Stop**. You can try this with Accessibility off.
4. Try `Do not open the camera`. Freedive should decline before contacting the model.

**Run** and voice commands never silently forward a failed request. Only **Ask model** supplies a goal to your chosen model. An unavailable model or a failed request leaves the choice with you.

## Connections and privacy

Gemini Nano processes prompts through Android AICore. Google’s [ML Kit SDK](https://developers.google.com/ml-kit/android-data-disclosure) reports usage and diagnostic data to Google. See the [ML Kit terms](https://developers.google.com/ml-kit/terms). The phone option uses no API key and has no per-token charge.

For a remote server, use HTTPS. For example, `https://example.org/ai/v1` receives chat requests at `https://example.org/ai/v1/chat/completions`. Leave credentials, query parameters and fragments out of the URL. Freedive rejects redirects. Plain HTTP works only at `127.0.0.1` without a key. This is the phone itself. Other apps can listen there, so check which server is running. Use a custom HTTPS URL to reach a separate computer.

## What does it cost?

For server models, Freedive charges nothing. A self-hosted model can use memory, battery, electricity or paid compute. Hosted services set their own rates. Use the provider's current USD prices per million input and output tokens. Enter zero only when there is no token fee.

| Illustrative rates per million | 1,000 input tokens + 250 output tokens |
| --- | ---: |
| Both blank | Unknown |
| $0 input and $0 output | $0 |
| $0.50 input and $2 output | $0.001 |

Multiply each token count by its rate, add the two amounts and divide by one million. The preflight example is illustrative. When a server reports usage, the app uses its actual counts to estimate the request cost. Without usage, check the provider's bill. The estimate excludes hosting, cached-token discounts, taxes, extra reasoning fees and minimum charges. Each request asks for at most 512 output tokens. There is no spending cap. Stop cancels the local result. A request already submitted can still be billed or logged.

## Plan an action in another app

Open the manta over the [Playlists demo](control-commands.md). Type `Tap Search`, tap the sliders for more options and select **Include these visible labels once**. Review the exact list and tap **Ask model**. Each proposed step needs a fresh confirmation, even with quick navigation on. A changed screen, expired review or unrecognized reply stops the plan. You can also use the regular arrow for supported [screen commands](control-commands.md).

- A selected server receives fixed instructions and examples, your submitted goal, the model ID and only the eligible labels you selected for this request. Without labels it can propose a single Android destination. The server may retain requests. A label or goal can still reveal personal information. Keep private screens and credentials out of prompts.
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
