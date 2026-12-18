# Screen commands in Freedive Control

Install **Control** from the [v0.2.1 prerelease](https://github.com/LarryWg/freedive/releases/tag/v0.2.1) on Android 12 or newer. Add **Playlists** to try the examples with a sample music library. We tested the prerelease on emulators and the [source build on a Pixel 10 Pro](ANDROID.md#pixel-10-pro). To [build both apps from source](ANDROID.md#build-from-source), run `./gradlew assembleControlDebug :playlist:assembleDebug`.

In the Control build, open **Screen controls and models** (**Screen controls and custom model** in v0.2.1) and review the Android Accessibility disclosure. If you enable Freedive Control, return and tap **Show the manta**. Drag the circle to any free spot on [Home](media/manta-home.png) or over an app. Only the circle receives touches while idle.

## Type, speak and stop

<p align="center">
  <a href="media/manta-type.png"><img src="media/manta-type.png" width="32%" alt="Control phone on Android Home with the microphone off"></a>
  <a href="media/manta-listening.png"><img src="media/manta-listening.png" width="32%" alt="The manta above Listening with a white Stop button"></a>
  <a href="media/manta-action.png"><img src="media/manta-action.png" width="32%" alt="The pointer reaches Search in Playlists while the manta shows a red Stop badge near the bottom"></a>
</p>

<p align="center"><strong>Mic off · Listening · Tap Search</strong></p>

**To type**, tap the manta to open **Control phone**. The microphone stays off. Tap the field to type, then use the arrow or the keyboard’s Go key to run the command. The prompt moves up if the keyboard would cover it. Tap outside the prompt to fold it away.

**To speak**, tap the microphone in the prompt. **Starting voice…** lasts until Android is ready. The manta appears above **Talk or type** and the meter responds to your voice. After a moment of silence, the prompt shrinks to **Listening**. Only a final transcript can run a command. Voice input requires an on-device speech engine and microphone access through **Speak** in Freedive Control.

**To stop listening**, tap the white Stop button. Tap the words or the manta to switch to typing. Once a command starts, the prompt folds away. **To stop the command**, tap anywhere on the manta with the red badge. Stopping cannot undo a completed action.

<p align="center">
  <a href="media/manta-mic.gif"><img src="media/manta-mic.gif" width="504" alt="The floating manta opens Control phone and switches to Listening on an Android emulator with simulated speech"></a>
</p>

With a model selected in a source build, tap the sliders beside the input to open **More options**. You can also hold the mic or submit arrow for **More options**, including labels, quick navigation, a configured model and **Hide**. The sliders beside the listening manta open the same options and stop listening. The circle disappears when you hide it or lock the phone.

## Follow the pointer

Try `Point to Search` in Playlists. The pointer starts at the manta and travels from its last position on subsequent commands. Moving the pointer alone cannot activate a control. A tap or scroll uses Android's accessibility action after rechecking the target.

With [Quick navigation](#what-runs-immediately) on, enter `Tap Search` and tap the manta as soon as the red badge appears. If you stop the pointer before it arrives, Search stays closed. Run the same command again and let it finish to open the Song field.

On protected screens such as [Android Settings](media/manta-settings.png), Control can answer local questions like `18 × 4` or `Battery level` without reading labels or operating the screen. The same applies if a launcher withholds screen content. Use [Assist](ANDROID.md#optional-assistant) for one-time guidance on readable Settings pages.

In the [Android 12 typing demo](media/manta-scroll.mp4?raw=true), the user drags the manta and submits [`Scroll down`](media/manta-swipe.gif), `Scroll up` and [`Tap Search`](media/manta-search.gif) in Playlists. The cursor picks up where it last stopped.

[Watch the Home screen](media/manta-voice.mp4?raw=true) or [follow the pointer to Search](media/floating-manta.mp4?raw=true). These Android 15 emulator recordings use simulated speech callbacks. The [voice tests](../src/androidTestControl/kotlin/dev/freedive/ControlVoiceTest.kt) also check cancellation, late results and changing apps. A phone with a local speech pack is needed to check actual audio capture.

## Search from Home

In a [source build](ANDROID.md#build-from-source), tap the manta on your home screen and type `search for axolotl`. Check the destination and query in the preview. With **Quick navigation** on, press the arrow once. Freedive opens Google and submits the search. You can also use `find manta rays on YouTube`, `search for Kyoto on Maps` or `open clock`. [Watch three requests on a Pixel](media/pixel-from-home.mp4?raw=true).

The search goes to the named app. Google and YouTube use their websites if the app cannot handle the search. The other app may ask you to finish setup or sign in. Freedive does not send this request to a model or pick a result. Voice searches and searches with Quick navigation off pause for confirmation.

To stay in the app you’re using, say `search this app for Sea Glass`. A plain `search for Sea Glass` or `look up Sea Glass` goes to Google.

## What runs immediately

**Quick navigation** starts on in the manta. Direct local requests can open supported Android destinations, move to Home or Recents, scroll, use simple navigation buttons such as Search, and fill an eligible empty Search field. To review those actions, hold the microphone or submit arrow and turn off **Quick navigation**. Control remembers this choice on the device, including after Stop, Hide or a restart. The main app saves its direct requests switch separately.

Other taps, Back, long presses, drags, numbered or coordinate taps, unfamiliar fields and all [model proposals](custom-models.md) require review. Each approval covers one action on the rechecked target. A changed window, expired review, ambiguous match or failed verification stops the plan.

Complete payments, deletions, permission prompts and other sensitive actions yourself. The protection checks cannot recognize every app, label or language. Use test data first. Hide the manta from its options or disable Freedive Control in Android Accessibility settings to disconnect the service.

## Try a screen command

Use the exact label shown by the app. Inspection reads visible Android accessibility text and controls in one foreground window. It cannot see pixels, hidden content, password fields, every custom view or every app.

| Request | What it asks for |
| --- | --- |
| `Point to Search` | Highlight the matching label. |
| `Inspect screen` | Show numbered labels and their roles. |
| `Point to #3` or `Tap number 3` | Use a number from that inspection. Check the label. Inspect again after a change. |
| `Tap Search` | Click a named control. |
| `Long press Weekend` | Use the control's long-click action. |
| `Tap at 245, 380` | Find a unique labeled control at the given screen coordinates in pixels. |
| `Type "Weekend" into "Song"` | Put the literal text in an empty named editor. |
| `Type “Sea Glass”` or `Type here Sea Glass` | Review the only editor on the screen. It must have a name and be empty. |
| `Drag “Blue Reef” to “Weekend”` | Review a native drag between two distinct named targets on Android 12L (API 32) or later. The app must expose [drag actions](https://developer.android.com/reference/android/view/accessibility/AccessibilityNodeInfo.AccessibilityAction#ACTION_DRAG_START). |
| `Search this app for “Sea Glass”` | Locate Search, find one empty editor and use Find or Search. Try it in Playlists. |
| `Read the row for “Sea Glass”` | Show related visible text on the same row, such as `02 · Sea Glass · 4:08`. |
| `Is “Timer” selected?` | Read the exact visible item's Android selection state if the app exposes a single-selection group. No tap or model request. |
| `Look up “Sea Glass” in this app` | In a source build, search and read the new result in one request. |
| `How long is Sea Glass?` | In a source build, open Weekend first. Control reads `4:08` from the visible track row. It never starts a search or chooses between two times. |
| `Scroll down until “Blue Reef”` | Stop at one matching label or after at most six scrolls. |
| `Wait for “4:08”` | Look for a unique visible result for up to five seconds. |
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

Try adding `then wait for “4:08”` to the three-step example. Waiting must be the final step. The whole request has a 45-second lifetime. A tap can change a screen without completing the intended task. Look for the expected result, especially if Android hands control to another app.

**One-request lookup (source build).** Try `Search this app for “Sea Glass” then read its row` from the Playlists home screen. With Quick navigation on, review the Song field once. Control then taps Find, waits up to five seconds for a new, stable row, and shows `02 · Sea Glass · 4:08`. A form with one eligible empty Search field and a unique Find button can run without review. Control stops if the editor changes, the submit button is replaced before the tap, the window changes or the result is ambiguous. It never picks a result or retries the tap. The lookup runs locally; the app you search may still use its network.

**Visible track durations (source build).** Open **Weekend** in Playlists and try `How long does Sea Glass run?`, `What’s Sea Glass’s track length?` or `Sea Glass这首歌多长？`. These phrases bind to one exact, visible track title in Playlists and show only its displayed time. Control never searches, plays, or shares screen labels for this question. Partial titles, duplicates, qualifiers such as `by an artist`, and requests to do something else are not accepted. Quote words that are part of the actual title. Outside Playlists, exact duration questions require a duration label immediately after the title in the same row, such as **Duration: 4:08**. A clock-shaped value by itself could be an offset, preview, or scheduled time.

**Visible selection (source build).** This reports only whether Android marks that named item as selected. The label must be unique, and all items in the native single-selection group must be fully visible with exactly one item marked selected. Both reads must show the same group and selection in the app window that was open when you invoked the manta. It does not infer whether a timer is running, change a selection, or read protected screens such as Settings.

The parser checks the whole request before it starts. Only a matching row read can follow a search. Use inspection, pointing, numbered actions, single-field typing, dragging, scrolling until a label, global navigation and opening a destination as separate requests. Text entered earlier in a sequence must still match before the next action.

## Other languages

The [screen language guide](control-languages.md) has examples in 32 languages. These use fixed phrases. The text and label inside quotes can use a different script from the command. For a custom way to open a destination, try [My phrases](languages.md#teach-a-phrase).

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
