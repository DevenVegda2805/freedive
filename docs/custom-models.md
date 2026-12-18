# Choose a model

Open **Freedive → Choose a model**. Tap the current model name to change it. Every selection starts with just your request. To let Pip read the screen, turn on **Settings → Agent mode** for that session.

| What you have | Where to tap |
| --- | --- |
| An eligible ChatGPT account | **Continue with ChatGPT**. Allow plan usage on the provider’s page. |
| OpenRouter credits | **Continue with OpenRouter**. Review key expiry and spending limits. |
| A supported phone with Gemini Nano ready | **Gemini Nano**. The app checks availability through Android. |
| A provider API key | **Use an API key**. Choose OpenAI, Anthropic, Gemini, OpenRouter or DeepSeek. |
| Your own model server | **Connect a server**. Choose Ollama, LM Studio or a custom OpenAI-compatible address. |

## Sign in through your browser

1. Choose an account. The system browser opens the provider’s site. Freedive briefly listens on this phone for the sign-in response. You can cancel in Freedive.
2. Return to the picker, load the provider’s models and select one. Cancelling or failing to load the list leaves an existing selection in place. Availability and usage limits depend on your account.
3. Ask for a small task. Try `Search for shoebills`. Pip shows the model’s name with each step. Check the result in the receiving app.
4. Reopen the model page to manage usage, sign out or switch. A new session requires fresh consent for screen sharing.

[ChatGPT sign-in](https://developers.openai.com/siwc/token-sharing-open-source/sign-in) uses the Responses API. Freedive asks for plan access and sets `store` to `false`. It saves an installation ID, a public client ID and a hash of the account ID for future sign-ins. Tokens stay in memory. Signing out asks the provider to revoke access. Use **Use another ChatGPT account** to register a different account.

[OpenRouter sign-in](https://openrouter.ai/docs/guides/overview/auth/oauth) creates a key for Freedive. The browser flow requests a one-hour key by default. Signing out removes it from Freedive. Manage or revoke the key with OpenRouter.

## Connect a server

A custom server needs a base URL ending in `/v1` and a model ID. Use HTTPS for remote connections. Enter a bearer key only in the key field. The only HTTP exception is a keyless server on `127.0.0.1`. That address refers to the phone itself. For a development server running on your computer, see [USB testing](device-testing.md#test-with-your-own-model).

The picker uses `GET /models` under the base URL. Choose a model that returns strict JSON and has enough context for the target screen. Enable images only for a model that accepts them.

[Gemini Nano](https://developers.google.com/ml-kit/genai/prompt/android/get-started) uses Android’s model through ML Kit. Availability depends on the phone. It uses a shorter prompt and text controls. If Android reports that it is unavailable, the picker explains the status.

## Sessions and streaming

Pip connects directly to the selected provider. A [session](../src/control/kotlin/dev/freedive/ModelTransport.kt) reuses HTTP connections or the phone model client across requests. Idle connections may close. Switching models, forgetting a connection or signing out cancels requests on the old session. The selection and screen consent expire when Android ends the app process.

Agent turns request a stream from `POST /chat/completions`. A compatible server can return server-sent events (`text/event-stream`) or one complete JSON response to the same request. ChatGPT sign-in uses a Responses stream at `POST /responses`. A connection failure never switches providers.

Pip checks the complete action before touching another app. Only a [drawing preview](control-commands.md#drawing) can appear while text is arriving. **Stop** cancels the active request and discards late replies. It cannot recall data already sent.

## Reasoning

| Connection | What Pip requests for agent turns |
| --- | --- |
| ChatGPT sign-in | Pip prefers `none`, then `minimal`, then `low` among the levels listed by the model. |
| OpenAI API key | `none`, `minimal` or `low` based on the [model ID](../src/control/kotlin/dev/freedive/PlannerJson.kt). |
| [Gemini API](https://ai.google.dev/gemini-api/docs/openai) | `none` for 2.5 Flash, `minimal` or `low` on other supported models. |
| [DeepSeek](https://api-docs.deepseek.com/guides/thinking_mode) | Thinking disabled for Flash and V4 Pro. |
| Gemini Nano | Thinking disabled through ML Kit. |
| Ollama, LM Studio or custom server | **Disable thinking** sends `chat_template_kwargs.enable_thinking=false`. Leave it off if the server rejects this option. |

Other connections and unrecognized model IDs use provider defaults. Models can ignore unsupported settings. Less reasoning may affect accuracy on complex tasks.

## What your model receives

- For [email drafts](control-commands.md#draft-an-email), Pip sends just your request with drafting instructions. The model cannot choose a recipient or send the email. Copying or opening the draft in a mail app takes a separate tap.
- With **Agent mode** off, Pip can answer a general question, draw, search publicly or open a destination using your goal alone. The receiving app still gets its own search or launch request.
- With **Agent mode** on, each turn can include visible labels and their action types, the current app name, apps mentioned in the goal and recent results. Filled editor values are omitted from the text list. Visible text elsewhere can still contain private information.
- For an explicit launch or a tab in a named app, such as *“Show me the Saved tab in Sketch Pad”*, Pip can request the launch without sending rows, images or history from the previous app. The model still chooses whether to open the named app. Pip checks the new screen before taking another step.
- **Share screenshots** adds an optional image of the active app on Android 14+. Android can deny capture. Pip omits the image when its checks fail. Text filtering cannot remove every private detail from an image.
- Credentials stay in memory for the session. Use **Forget model** for a manual connection or **Sign out** for an account. A provider can retain requests according to its own terms.

## Cost and limits

A single task can make several requests. Check your provider’s usage page for charges. Optional input and output rates use US dollars per million tokens. At $0.50 for input and $2 for output, 1,000 input tokens and 250 output tokens cost about $0.001. Blank rates mean the price is unknown.

For Chat Completions, Pip requests up to 512 output tokens for a one-time plan, 1,024 for an agent step and 4,096 for a drawing task. ChatGPT sign-in uses provider limits. The phone model uses at most 1,536 output tokens for drawings and can lower the limit to fit its context. Pip discards truncated actions.

## Implementation

Each agent turn returns one [action object](../src/control/kotlin/dev/freedive/AgentAction.kt). For example, `{"answer":"This setting silences notifications.","anchor":3}` asks Pip to show an answer near row 3. The optional anchor must identify a visible row on the current screen. Android chooses the card position locally.

For actions in another app, Android rechecks the target and observes the outcome before the next request. A model can return `{"select":4}` to tap a final tab. If the request ends at that tab, Android can finish locally after verifying that the same control became selected. A request to do something on that tab still needs evidence of the action.

Pip listens to screen changes during the task. New content can trigger an earlier check. If focus changes or an edit invalidates a target, Pip stops. **Pause** and **Stop** both turn off observation.

The separate manual **Ask model** preview uses the [plan parser](../src/control/kotlin/dev/freedive/PlannerJson.kt) and shares an optional list of selected labels once.

[Connection code](../src/control/kotlin/dev/freedive/PlannerClient.kt) · [Account handling](../src/control/kotlin/dev/freedive/ProviderLogin.kt) · [Device checks](device-testing.md)
