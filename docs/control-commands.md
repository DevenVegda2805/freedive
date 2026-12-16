# Screen commands in Freedive Control

Open the phone controls over an app with readable Android labels. Try `Inspect screen` first. Use the exact label shown by the app. The built-in parser works offline and has no model fee.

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

Join up to six taps, long presses, text entries or scrolls with `then`, `->` or `→`. A sample search flow might look like this.

```text
Tap "Search" then type "Weekend" into "Song" then tap "Find"
```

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
