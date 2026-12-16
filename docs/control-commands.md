# Screen commands in Freedive Control

Build the Android 12+ APK with `./gradlew assembleControlDebug`. To try the sample search, also build `./gradlew :playlist:assembleDebug`.

In the Control build, open **Screen controls and custom model** and review the Android Accessibility disclosure. If you enable Freedive Control, return and tap **Show the manta**. Drag the circle to any free spot on Home or over an app. Only the circle receives touches while idle.

Tap the manta to open [**Control phone**](media/manta-type.png). Tap the field to type, then use the arrow or the keyboard’s Go key to run the command. Tapping outside the prompt folds it away.

Tap the microphone to speak. **Starting voice…** lasts until Android reports that on-device speech is ready. The manta appears above **Talk or type** and the meter responds to your voice. After a moment of silence, the prompt shrinks to [**Listening**](media/manta-listening.png). Tap the white stop button to cancel, or tap the words or the manta to switch to typing. Only a final transcript can run a command. Voice needs an on-device speech engine and microphone access through **Speak** in Freedive Control.

![The floating manta opens Control phone and switches to Listening on an Android emulator with simulated speech](media/manta-mic.gif)

Hold the mic or submit arrow for **More options**, including labels, quick navigation, a configured model and **Hide**. You can also open these options with the sliders beside the listening manta. Doing so stops listening.

When a command runs, the prompt folds away. Tap the manta with the red stop badge to cancel. The circle disappears when you hide it or lock the phone.

Try `Point to Search` in Playlists. The pointer starts at the manta and travels from its last position on subsequent commands. A tap or scroll uses Android's accessibility action on the rechecked control. Moving the pointer alone cannot activate it. On protected screens such as [Android Settings](media/manta-settings.png), Control can answer local questions like `18 × 4` or `Battery level` without reading labels or operating the screen. The same applies if a launcher withholds screen content. Use [Assist](ANDROID.md#optional-assistant) for one-time guidance on readable Settings pages.

In the [Android 12 typing demo](media/manta-scroll.mp4?raw=true), the user drags the manta and submits `Scroll down`, `Scroll up` and `Tap Search` in Playlists. The cursor picks up where it last stopped.

[Watch the Home screen](media/manta-voice.mp4?raw=true) or [follow the pointer to Search](media/floating-manta.mp4?raw=true). These Android 15 emulator recordings use simulated speech callbacks. The [voice tests](../src/androidTestControl/kotlin/dev/freedive/ControlVoiceTest.kt) also check cancellation, late results and changing apps. A phone with a local speech pack is needed to check actual audio capture.

Use the exact label shown by the app. The built-in parser works offline and has no model fee.

| Request | What it asks for |
| --- | --- |
| `Point to Search` | Highlight the matching label. |
| `Tap Search` | Click a named control. |
| `Long press Weekend` | Use the control's long-click action. |
| `Tap at 245, 380` | Find a unique labeled control at the given screen coordinates in pixels. |
| `Type "Weekend" into "Song"` | Put the literal text in an empty named editor. |
| `Scroll down` | Scroll an available region. Also try `Scroll up`, `Scroll left` and `Scroll right`. |
| `Go back`, `Home`, `Recents` | Ask Android to navigate. |
| `Open Wi-Fi settings` | Open a built-in destination. This leaves the setting unchanged. |
| `Stop` | Cancel the current request. |

## Chain actions

Join up to six taps, long presses, text entries or scrolls with `then`, `->` or `→`. Try this command in Playlists.

```text
Tap "Search" then type "Sea Glass" into "Song" then tap "Find"
```

[Watch the nine-second search on Android 15](media/manta-plan.mp4?raw=true). The test enters the command and confirms the text entry. Freedive opens Search, fills in Song and taps Find. The matching track runs 4:08.

The parser reads the whole request before returning any steps. If a step is unsupported, the whole request is rejected. Run inspection, pointing, navigation, opening a destination and stopping separately. A valid sequence still depends on the available controls, reviews and result checks at each step.

## Other languages

These examples use fixed phrases. The text and label inside quotes can use a different script from the command.

| Language | Example |
| --- | --- |
| Chinese | `点击“搜索”然后在“歌曲”输入“周末”然后点击“查找”` |
| Spanish | `Toca Buscar luego escribe Fin de semana en Canción` |
| French | `Appuie sur Rechercher puis écris Weekend dans Titre` |
| German | `Tippe auf Suchen dann schreibe Samstag in Titel` |
| Japanese | `「検索」をタップして次に「曲」に「週末」を入力` |

## Literal text and limits

- For short phrases, try saying `Type Weekend into Song`. Speech depends on the phone's installed recognizer and language pack.
- Quote punctuation, spaces you need to preserve, and words that sound like another action. In `Type "Now and then" into "Title"`, the word `then` is part of the text.
- Enter one line. Hidden formatting or broken quotes can cause a refusal. Use plain words or put the entire value in matching quotes.
- A request can contain 512 UTF-16 units, including up to 96 per label and 200 per text entry. Some characters, including many emoji, use two units. Oversized requests are rejected in full.

See the [command examples and refusal tests](../src/testControl/kotlin/dev/freedive/ControlCommandsTest.kt).
