<h1 align="center"><img src="docs/media/manta.gif" width="82" align="middle" alt=""> Freedive</h1>

<p align="center">用语音或文字控制 Android。</p>

<p align="center">
  <a href="#快速上手"><strong>安装</strong></a> ·
  <a href="#android-演示">演示</a> ·
  <a href="docs/ANDROID.md">文档</a> ·
  <a href="README.md">English</a>
</p>

<p align="center">
  <a href="docs/media/search-from-home.mp4?raw=true"><strong>从主屏幕到 Google 搜索结果 · Pixel 10 Pro 真机 · 13 秒</strong></a>
</p>

<p align="center">
  <a href="docs/media/search-from-home.mp4?raw=true"><img src="docs/media/search-from-home.gif" width="300" alt="从主屏幕输入“search for axolotl”，Freedive 打开 Google，显示美西螈的图片和介绍。"></a>
</p>

在[源码构建版](docs/control-commands.md#search-from-home)中输入 `搜索美西螈`，点一下箭头。Freedive 会打开 Google 并提交搜索。

**[观看在主屏幕上使用 Google、时钟和 YouTube 的演示（38 秒）](docs/media/pixel-from-home.mp4?raw=true)** · Pixel 真机连续录制，每次都从主屏幕开始。

<p align="center">
  <a href="https://github.com/LarryWg/freedive/releases/download/v0.2.1/Freedive-demo.mp4"><strong>观看 v0.2.1 演示（20 秒）</strong></a> ·
  <a href="https://github.com/LarryWg/freedive/releases/download/v0.2.1/Freedive-Control.apk"><strong>下载控制版 · Android 12+</strong></a> ·
  <a href="https://github.com/LarryWg/freedive/releases/tag/v0.2.1">其他安装包和校验值</a>
</p>

## 快速上手

<p align="center">
  <a href="https://github.com/LarryWg/freedive/actions/workflows/android.yml"><img height="18" src="https://github.com/LarryWg/freedive/actions/workflows/android.yml/badge.svg?branch=main" alt="main 分支的 Android 持续集成状态"></a>
  <a href="#快速上手"><img height="18" src="https://img.shields.io/badge/Android-8%2B-17835B?logo=android" alt="Android 8 及以上版本"></a>
  <a href="build.gradle.kts"><img height="18" src="https://img.shields.io/badge/Kotlin-7155ce?logo=kotlin" alt="Kotlin"></a>
  <a href="LICENSE"><img height="18" src="https://img.shields.io/badge/MIT-1972b3" alt="MIT 许可证"></a>
</p>

Freedive 是一款开源 Android 助手。在控制版中，你可以选择已有的模型，也可以在支持的手机上使用 Gemini Nano。

v0.2.1 预发布版只在模拟器上测试过。实际麦克风输入尚未验证。[下载上一个正式版 v0.1.0](https://github.com/LarryWg/freedive/releases/tag/v0.1.0)。

在 [v0.2.1 签名安装包](https://github.com/LarryWg/freedive/releases/tag/v0.2.1)中选择一个助手版本。想试试跨应用操作，还可以安装「歌单」。

| 安装包 | Android 版本 | 功能 |
| --- | --- | --- |
| [控制版](https://github.com/LarryWg/freedive/releases/download/v0.2.1/Freedive-Control.apk) | 12 及以上 | 包含助手版功能，可选用自定义模型。启用无障碍服务后，可以用悬浮蝠鲼查看屏幕标签、点击、滚动和输入文字。 |
| [助手版](https://github.com/LarryWg/freedive/releases/download/v0.2.1/Freedive-Assist.apk) | 12 及以上 | 支持语音或文字指令。唤起数字助理后，可在当前屏幕上进行指引。 |
| [文字版](https://github.com/LarryWg/freedive/releases/download/v0.2.1/Freedive.apk) | 8 及以上 | 输入文字指令，无需授予任何权限。 |
| [歌单](https://github.com/LarryWg/freedive/releases/download/v0.2.1/Playlists.apk) | 12 及以上 | 在虚构的曲库里搜索歌曲，无需账号。 |

打开下载的 APK，点按**安装**。如果系统提示，请临时允许浏览器或文件管理器安装应用，完成后关闭该权限。[校验方法](docs/ANDROID.md#build-or-install) · [SHA256SUMS](https://github.com/LarryWg/freedive/releases/download/v0.2.1/SHA256SUMS)

### 在控制版中选择模型

模型选择器需要[从源码构建](docs/ANDROID.md#build-from-source)。v0.2.1 安装包需要手动填写服务器地址。

打开**屏幕控制和模型 → 选择模型**。无需开启无障碍服务即可试用。

| 你已有的资源 | 选择 |
| --- | --- |
| 已就绪的手机系统模型 | **Gemini Nano · 安卓系统** |
| API 密钥 | **OpenAI**、**Anthropic · Claude**、**Google Gemini**、**OpenRouter** 或 **DeepSeek** |
| 在手机上运行的服务器 | **Ollama**、**LM Studio**，其他端口请选择**自定义** |
| vLLM 等兼容服务 | **自定义 · 兼容 OpenAI**，填写 HTTPS 服务地址 |

使用服务器时，点按**获取可用模型列表**并选择对话模型，或手动输入模型 ID。点按**在本次运行中使用**，输入「打开无线网络设置」并点按**询问模型**。核对建议后再打开设置。[设置和隐私说明](docs/custom-models.md)

### 用控制版试试跨应用操作

1. 打开**屏幕控制和模型**（v0.2.1 中为**屏幕控制和自定义模型**），阅读无障碍服务说明。如需试用，请在系统的无障碍设置中启用「Freedive 控制」，返回后点按**显示蝠鲼**。
2. 在[从源码构建的版本](docs/ANDROID.md#build-from-source)中，回到手机主屏幕，点按悬浮蝠鲼，输入 `搜索美西螈`。核对预览，点一次箭头，Freedive 就会打开 Google 并提交搜索。
3. 也可以试试 `在 YouTube 上搜索蝠鲼`、`在地图上搜索京都` 或 `打开时钟`。[搜索说明](docs/control-commands.md#search-from-home)

在 v0.2.1 中，打开「歌单」，输入 `在此应用中搜索“Sea Glass”`。核对即将填入歌曲栏的内容。确认一次即可继续，也可以点按**停止**取消。

**仅限[从源码构建](docs/ANDROID.md#build-from-source)的版本（v0.2.1 安装包不包含此功能）。** 在「歌单」首页输入 `在此应用搜索“Sea Glass”然后读取所在行`，核对并确认歌曲栏的输入。Freedive 会等待匹配结果，并显示 `02 · Sea Glass · 4:08`。回到首页，也可用[自定义模型](docs/custom-models.md#describe-a-control-when-you-dont-know-its-name)试问 `哪个按钮能查找歌曲？`：分享前核对标签，收到建议后再确认，Freedive 只会高亮控件，不会点按。

从源码构建后，也可以输入 `在 Weekend 旁写“收藏”` 或 `Draw a heart`。[屏幕标注](docs/ANDROID.md#mark-the-screen)会避开已识别的控件，点按停止或屏幕变化时会清除。

[更多屏幕指令](docs/control-commands.md) · [支持的语言](docs/languages.md) · [自定义模型与费用](docs/custom-models.md)

### 在文字版或助手版试试第一条指令

1. 点按 **Tide 在哪？**，练习列表中的 Tide 卡片会高亮显示。
2. 点按 **打开它**，查看预览，再点按 **确认**。你会看到“Tide · 正午涨潮”。
3. 点按 **打开 Reef**，在确认前点按 **更改列表**。刚才的预览立即失效。此时列表中有两张 Tide 卡片，再问一次 `Tide 在哪？`，Freedive 会提示有多个匹配项。再点一次 **更改列表**，恢复为一张 Tide 卡片。

还可以试试[指令目录和计时器](docs/ANDROID.md#quick-tools)、[桌面快捷方式](docs/ANDROID.md#launch-shortcuts)和[指令建议](docs/ANDROID.md#command-suggestions)。

### Freedive 助手 · Android 12+

语音识别和屏幕指引都可选。要使用屏幕指引，请在 **Freedive 助手** 中点按 **选择数字助理**，按照 [设置指南](docs/ANDROID.md#optional-assistant) 将其设为默认数字助理。使用语音需要设备支持本机识别，并安装相应的语言包。

设置好默认数字助理后，打开 Android 设置。看到“显示”时，唤起助理，输入 `显示在哪里？`，点按 **查找**。提问时请使用屏幕上的原文。如果屏幕上写的是 Display，就问 `Where is Display?`。

要验证跨应用操作，请另外安装[歌单应用 Playlists](https://github.com/LarryWg/freedive/releases/download/v0.2.1/Playlists.apk)。打开 **歌单**，点按 **唤起助理**，输入 `Weekend 在哪里？`，点按 **查找**。找到 Weekend 后，依次点按 **打开它** 和 **确认**。Freedive 会核对打开的歌单是否为 Weekend。

## Android 演示

<p align="center">
  <a href="docs/media/manta-listen.gif"><img src="docs/media/manta-listen.gif" width="32%" alt="点按麦克风，小蝠鲼在聆听时出现。停止后可继续打字。"></a>
  <a href="docs/media/manta-tap.gif"><img src="docs/media/manta-tap.gif" width="32%" alt="光标移到歌单的搜索按钮，点开歌曲输入框。"></a>
  <a href="docs/media/manta-confirm.gif"><img src="docs/media/manta-confirm.gif" width="32%" alt="确认填入 Sea Glass 后，助手点按查找，显示时长 4 分 08 秒的歌曲。"></a>
</p>

<p align="center"><strong>开口说话 · 看光标点击 · 确认输入</strong></p>

**[59 秒精华](docs/media/pixel-highlights.mp4?raw=true) · [完整演示（5 分 03 秒）](docs/media/pixel-tour.mp4?raw=true)**

演示使用源码构建的版本，录制于运行 Android 16 的 [Pixel 10 Pro 真机](docs/ANDROID.md#pixel-10-pro)。Qwen2.5 在 Mac 上运行，语音识别结果由程序模拟。

拖动小蝠鲼，把它停在顺手的位置。点一下就能打字，麦克风默认关闭。点按麦克风后，小蝠鲼会在聆听时出现。点按白色停止按钮可取消聆听。

<p align="center">
  <a href="docs/media/manta-voice.gif"><img src="docs/media/manta-voice.gif" width="32%" alt="在 Android 桌面拖动小蝠鲼，打开输入框后点按麦克风。"></a>
  <a href="docs/media/manta-scroll.gif"><img src="docs/media/manta-scroll.gif" width="32%" alt="在歌单里输入向下和向上滚动的指令，光标随滚动移动。"></a>
  <a href="docs/media/manta-plan.gif"><img src="docs/media/manta-plan.gif" width="32%" alt="助手打开搜索页，等你确认后输入 Sea Glass，再点按查找。"></a>
</p>

<p align="center">
  <a href="docs/media/manta-voice.mp4?raw=true"><strong>移动小蝠鲼</strong></a> · <a href="docs/media/manta-scroll.mp4?raw=true"><strong>滚动歌单</strong></a> · <a href="docs/media/manta-plan.mp4?raw=true"><strong>搜索歌曲</strong></a>
</p>

点按上方标题可查看完整录屏。试试在歌单中[用模拟语音打开搜索框](docs/media/floating-manta.gif)，或在[悬浮控制指南](docs/control-commands.md)中查看支持的指令。

- 在练习列表点按 **圈出 Tide**，依次体验六种标注。点按**停止**即可清除。
- 在主界面输入 `18 × 4` 或 `5英里转公里`，结果会随输入更新。
- 在设置中唤起助手，试试[圈出应用、指向电池或画一道波浪](docs/ANDROID.md#mark-the-screen)。长按麦克风或提交箭头打开工具，即可移动面板。

<details>
<summary>更多指令与设置技巧</summary>

- 输入 `北京时间 09:00 是温哥华几点？` 或 `2027-01-02 北京时间 09:00 是温哥华几点？`，点按**预览**，查看[两地日期和时间](docs/ANDROID.md#built-in-answers)。
- 在其他应用中选中 `３公里` 或 `北京时间 09:00 是温哥华几点？`，从文字菜单中选择 [Freedive 计算](docs/ANDROID.md#calculate-selected-text) 或 **Freedive 助手计算**，查看换算结果。原文会保持不变。
- 添加[桌面小组件](docs/ANDROID.md#launch-shortcuts)，或通过[本机应用](docs/ANDROID.md#open-an-installed-app)查找已安装的应用。安装歌单应用后，打开 Android 设置，唤起助手。输入 `启动应用 歌单`，应用名以手机上的显示为准。点按提交箭头，核对包名后再点按**确认**。
- 在 Freedive 助手中向下滑到[助理设置](docs/ANDROID.md#optional-assistant)，查看手势唤起、本机语音识别引擎和麦克风权限的状态。无需设置语音即可输入指令。
- 点按**屏幕文字**，浏览或筛选当前屏幕上的文字。用**查找**旁的左右箭头翻页，点按没有重名的条目即可标出位置。

</details>

## 你能控制什么

控制版的小蝠鲼可以停在设置页面的边缘。在歌单中输入 `Tap Search`，趁光标尚未到达目标时点按带红色徽标的小蝠鲼，搜索框就不会打开。已完成的点击无法撤销。只想算道题时，唤起助手即可在当前应用上方看答案。

<p align="center">
  <a href="docs/media/manta-settings.png"><img src="docs/media/manta-settings.png" width="32%" alt="小蝠鲼停在 Android 设置页面的右边。"></a>
  <a href="docs/media/manta-action.png"><img src="docs/media/manta-action.png" width="32%" alt="光标正移向搜索按钮，点按带红色徽标的小蝠鲼可以停止操作。"></a>
  <a href="docs/media/assist-answer.png"><img src="docs/media/assist-answer.png" width="32%" alt="助手在歌单上方显示 18 乘以 4 的答案。"></a>
</p>

- **直接执行。** 控制版可以立即打开应用和设置页面、启动新计时器或操作常见的导航控件。想逐步确认，可以关闭主界面的直接执行和悬浮蝠鲼的快速导航。控制版会在本机分别记住这两个开关的设置。文字版和助手版默认先预览。共享数据、替换计时器和模型建议仍需确认。目标或窗口发生变化时，待执行的操作会取消。
- **屏幕访问。** 只有控制版提供可选的无障碍服务，使用时会读取 Android 提供的控件标签和状态。受保护的界面或没有可读标签的页面可能无法操作。Freedive 不截屏。唤起助手时，Android 可以提供一次性的界面信息用于指引。
- **模型请求。** 点按**询问模型**时，你的目标和你选中的标签会交给所选模型处理。服务商可能保存请求并收取费用。[了解数据共享和费用估算](docs/custom-models.md)。
- **语言。** 界面支持英文和简体中文。可用 32 种语言的[固定句式](docs/languages.md)执行部分指令。也可以在[我的短语](docs/languages.md#teach-a-phrase)中为目标应用或设置页面保存自己的说法。语音输入需要手机支持相应的本地语音包。模型能否听懂其他说法取决于模型本身。

## 参与贡献

第一次贡献代码，可以从[指令测试](src/test/kotlin/dev/freedive)入手。比如，验证 `打开相机` 能生成预览，而 `不要打开相机` 不会触发操作。另请参阅[构建与测试命令](docs/ANDROID.md#build-or-install)、[路线图](docs/ROADMAP.md)和[贡献指南](.github/CONTRIBUTING.md)。

[研究笔记](docs/RESEARCH.md) · [项目约定](AGENTS.md) · [安全说明](.github/SECURITY.md) · [MIT 许可证](LICENSE)
