# Choose a model

Open **Freedive → Choose a model**. Tap the current model name to change it. Every choice starts with just your request. To let Pip read the screen, turn on **Settings → Agent mode** for that session.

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

The model list uses `GET /models` under the base URL. The agent uses `POST /chat/completions`. An account can list models with different capabilities. Choose one that follows instructions, returns strict JSON and has enough context for the target screen. Enable images only for a model that accepts them. A failed connection never switches the request to another provider.

[Gemini Nano](https://developers.google.com/ml-kit/genai/prompt/android/get-started) uses Android’s model through ML Kit. Availability depends on the phone. It uses a shorter prompt and text controls. If Android reports that it is unavailable, the picker explains the status.

## What your model receives

- With **Agent mode** off, Pip can use the goal for a drawing, a public search or a destination. The receiving app still gets its own search or launch request.
- With **Agent mode** on, each turn can include visible labels and their action types, the current app name, apps mentioned in the goal and recent results. Filled editor values are omitted from the text list. Visible text elsewhere can still contain private information.
- **Share screenshots** adds an optional image of the active app on Android 14+. Android can deny capture. Pip omits the image when its checks fail. Text filtering cannot remove every private detail from an image.
- Credentials stay in memory for the session. Use **Forget model** for a manual connection or **Sign out** for an account. A provider can retain requests according to its own terms. Closing Pip cannot recall a submitted request.

## Cost and limits

A single task can make several requests. Check your provider’s usage page for charges. Optional input and output rates use US dollars per million tokens. At $0.50 for input and $2 for output, 1,000 input tokens and 250 output tokens cost about $0.001. Blank rates mean the price is unknown.

The output ceilings per request are 512 tokens for a one-time plan, 1,024 for an agent step and 4,096 for a drawing task. The phone model uses at most 1,536 output tokens for drawings and can lower the limit to fit its context. Truncated actions are discarded.

## Implementation

[AgentAction](../src/control/kotlin/dev/freedive/AgentAction.kt) describes the step format. Each response contains one JSON object. Android resolves the proposed action, checks the visible target again and observes the outcome before the next request. The separate manual **Ask model** preview uses the bounded [plan parser](../src/control/kotlin/dev/freedive/PlannerJson.kt). It shares an optional list of selected labels once.

[Connection code](../src/control/kotlin/dev/freedive/PlannerClient.kt) · [Account handling](../src/control/kotlin/dev/freedive/ProviderLogin.kt) · [Device checks](device-testing.md)
