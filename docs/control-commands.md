# Using Pip over apps

[Set up Freedive Control](ANDROID.md#try-a-command) on Android 12 or later. Drag Pip to move it. Tap to open the prompt, then type or use the microphone. Only the final transcript starts a request.

## Try it from Home

| Ask | Watch for |
| --- | --- |
| “Search for axolotl.” | A brief preview of the query, then a [Google search](../website/assets/search.mp4?raw=true). |
| “Show me the timer in Clock, then search Google for leaf sheep.” | Pip visits Timer before switching apps. Name the site when a search follows another step. |
| “Open Clock, then show me the stopwatch.” | Pip opens Clock, reads the available controls and [finds the stopwatch](../website/assets/voice.mp4?raw=true). |
| “Where is the timer in Clock?” | The [orange pointer](../website/assets/point.mp4?raw=true) lands on Timer and waits. |
| “What is 7 times 9 in Calculator?” | The [keypad sequence](../website/assets/math.mp4?raw=true) ends with a check for 63. |
| “Open Files and search for orchids.” | The query goes into the named app’s empty search field. |
| “Draw a hummingbird at a flower.” | The drawing builds up line by line. Save it or dismiss it. |

These requests show the kind of goal you can give a model. Results depend on the model and on the labels, gestures and search behavior the receiving app exposes.

## What Pip can see

**Goal only** is the default after choosing a model. It can propose opening a named app, submitting a public search or drawing on Pip’s page. Check the destination yourself after a handoff.

**Agent mode** shares the goal, the foreground app’s name, visible labels and controls, relevant app names and recent progress with [your selected model](custom-models.md). At each step the model can propose one action. Pip checks it against what Android currently exposes. Controls, images and model replies can contain misleading instructions. Only the request you supplied sets the goal.

**Share screenshots** adds an image of the active app window on supported Android 14+ devices. It starts off. Pip can still use labels without an image. Keep private information off screen when testing.

## Pause, review and stop

- **Quick navigation** is on initially. Public searches, opening a named app, ordinary navigation and entering the requested search topic into an eligible empty search field can run after a short preview. Turn Quick navigation off in Settings to review steps individually.
- **Allow once** applies to the step shown. Changes such as editing another empty field or drawing inside an app need review. A changed target invalidates approval. Pip leaves purchases, sending, deletion, login and permission decisions to you.
- **Pause** interrupts planning or a quick preview. Resume checks the screen again. The [red square](../website/assets/stop.mp4?raw=true) ends the run and discards pending callbacks. Android can finish an action already dispatched. Stop cannot undo completed changes or recall data already sent.
- **Done** can quote a visible result, identify a selected tab, confirm a local numerical comparison, point to a target or finish Pip’s own drawing. **Check the result** means another app needs you to verify the outcome. A model can still choose the wrong control or misinterpret a label.

## Search from Home

For a public search, the model supplies a destination and the topic from your request. Android opens Google or YouTube with that query. The destination can keep its own history. On a recognized YouTube app error, Pip can try the same search once in the default browser. It stops at account setup or verification.

For a local search, name the app and the topic. Pip checks the app and the full query before typing. It leaves existing text alone. A result list or a “No matches” message can appear after the search box changes.

## Drawing

Each illustration is an ordered series of pen paths. The cursor follows the curves with a tapered line, pauses between strokes and lifts before moving to the next line. Pip’s own page supports eight colors. **Save** writes a PNG to **Pictures/Freedive** on the device.

For a separate drawing app, open a blank document and ask `Sketch a mountain on this canvas`. The app needs to expose a clear drawing area such as **Drawing canvas**. Review the destination and stroke count once. Pip checks the canvas and the windows above it before each stroke. A keyboard, overlapping control or changed window stops the drawing. The current app controls brush width and color. A successful Android gesture cannot prove that the app painted or saved the line.

## Manual controls

Without a model, or with **Use my model** switched off in the panel, the local command parser handles explicit actions. These commands use visible control names. Adapt the labels to the app on your phone.

| Request | What it does |
| --- | --- |
| `Inspect screen` | List visible labels and their roles. |
| `Point to Search` | Mark a single matching control. |
| `Point to #3` or `Tap number 3` | Use a number from the last inspection. Numbered taps need review. |
| `Tap Search` or `Long press Notes` | Use a named Android action. |
| `Tap at 245, 380` | Resolve one labeled control containing the coordinates. |
| `Type “orchids” into “Title”` | Fill a single empty named field after review. |
| `Search this app for “orchids”` | Use the app’s search control, an empty field and its submit action. |
| `Read the row for “Project Atlas”` | Show other visible text on the same row. |
| `Is “Timer” selected?` | Check the state of a single-selection group. |
| `Scroll down until “Downloads”` | Stop after finding the label or after six scrolls. |
| `Drag “Draft” to “Archive”` | Review a native Android drag on Android 12L+ when both controls support it. |

### Chain actions

In manual mode join up to six taps, long presses, text entries and scrolls with `then`, `->` or `→`. For example, try `Tap “New” → Type “orchids” into “Title”` in a test app with those exact labels. Stop if the field has content. An app or window change ends the sequence.

### Other languages

| Language | Example |
| --- | --- |
| Chinese | `点击“搜索”` |
| Spanish | `Toca Buscar` |
| French | `Appuie sur Rechercher` |
| German | `Tippe auf Suchen` |
| Japanese | `「検索」をタップ` |

See [more screen phrases](control-languages.md) and the [destination catalog](languages.md). The model’s language support is separate from the local parser.

## Limits

One goal can contain up to 512 characters. A label can have up to 96 and an entry up to 200. The agent allows 20 decisions over four minutes, three consecutive waits and two retries after a failed step. A review expires after 25 seconds. Some apps block Accessibility or omit controls. A system settings page opens only by name, then Pip hands back control.
