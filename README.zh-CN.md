<h1 align="center"><img src="docs/media/manta.gif" width="82" align="middle" alt=""> Freedive</h1>

<p align="center">用语音或文字控制 Android。</p>

<p align="center">
  <a href="#快速上手"><strong>安装</strong></a> ·
  <a href="#android-演示">演示</a> ·
  <a href="docs/ANDROID.md">文档</a> ·
  <a href="README.md">English</a>
</p>

<p align="center">
  <a href="docs/media/manta-voice.gif"><img src="docs/media/manta-voice.gif" width="32%" alt="在 Android 桌面拖动小蝠鲼，打开输入框，点麦克风开始聆听"></a>
  <a href="docs/media/manta-scroll.gif"><img src="docs/media/manta-scroll.gif" width="32%" alt="输入指令让歌单上下滚动，光标从上次停下的位置移到搜索按钮"></a>
  <a href="docs/media/manta-plan.gif"><img src="docs/media/manta-plan.gif" width="32%" alt="助手打开搜索框，等待确认后填入 Sea Glass 并找到时长 4 分 08 秒的歌曲"></a>
</p>

<p align="center">
  <a href="docs/media/manta-voice.gif"><strong>语音或文字</strong></a> ·
  <a href="docs/media/manta-scroll.gif"><strong>滚动</strong></a> ·
  <a href="docs/media/manta-plan.gif"><strong>搜索歌曲</strong></a>
</p>

**v0.2.0 预发布版 · 仅在模拟器上测试。** 上方演示录自 Android 12 和 15 模拟器，语音识别结果由程序模拟。

<p align="center">
  <a href="https://github.com/LarryWg/freedive/releases/download/v0.2.0/Freedive-Control.apk"><strong>下载控制版 · Android 12+</strong></a> ·
  <a href="https://github.com/LarryWg/freedive/releases/tag/v0.2.0">其他安装包和校验值</a>
</p>

## 快速上手

<p align="center">
  <a href="https://github.com/LarryWg/freedive/actions/workflows/android.yml"><img height="18" src="https://github.com/LarryWg/freedive/actions/workflows/android.yml/badge.svg?branch=main" alt="main 分支的 Android 持续集成状态"></a>
  <a href="#快速上手"><img height="18" src="https://img.shields.io/badge/Android-8%2B-17835B?logo=android" alt="Android 8 及以上版本"></a>
  <a href="build.gradle.kts"><img height="18" src="https://img.shields.io/badge/Kotlin-7155ce?logo=kotlin" alt="Kotlin"></a>
  <a href="LICENSE"><img height="18" src="https://img.shields.io/badge/MIT-1972b3" alt="MIT 许可证"></a>
</p>

Freedive 是一款开源 Android 助手。内置指令可离线使用，无需账号或下载模型。

尚未验证真机兼容性、各厂商的系统设置或实际麦克风录音。[下载上一个正式版 v0.1.0](https://github.com/LarryWg/freedive/releases/tag/v0.1.0)。

在 [v0.2.0 签名安装包](https://github.com/LarryWg/freedive/releases/tag/v0.2.0)中选择一个助手版本。想试试跨应用操作，还可以安装「歌单」。

| 安装包 | Android 版本 | 功能 |
| --- | --- | --- |
| [控制版](https://github.com/LarryWg/freedive/releases/download/v0.2.0/Freedive-Control.apk) | 12 及以上 | 包含助手版功能，可选用自定义模型。启用无障碍服务后，可以用悬浮蝠鲼查看屏幕标签、点击、滚动和输入文字。 |
| [助手版](https://github.com/LarryWg/freedive/releases/download/v0.2.0/Freedive-Assist.apk) | 12 及以上 | 支持语音或文字指令。唤起数字助理后，可在当前屏幕上进行指引。 |
| [文字版](https://github.com/LarryWg/freedive/releases/download/v0.2.0/Freedive.apk) | 8 及以上 | 输入文字指令，无需授予任何权限。 |
| [歌单](https://github.com/LarryWg/freedive/releases/download/v0.2.0/Playlists.apk) | 12 及以上 | 在虚构的曲库里搜索歌曲，无需账号。 |

打开下载的 APK，点按**安装**。如果系统提示，请临时允许浏览器或文件管理器安装应用，完成后关闭该权限。[校验方法](docs/ANDROID.md#build-or-install) · [SHA256SUMS](https://github.com/LarryWg/freedive/releases/download/v0.2.0/SHA256SUMS)

### 用控制版试试跨应用操作

1. 打开**屏幕控制和自定义模型**，阅读无障碍服务说明。如需试用，请在系统的无障碍设置中启用「Freedive 控制」，返回后点按**显示蝠鲼**。
2. 打开「歌单」，点按悬浮蝠鲼。输入 `在此应用中搜索“Sea Glass”`，再点按箭头。核对即将填入歌曲栏的内容。确认一次即可继续，也可以点按**停止**取消。
3. 查找完成后，输入 `读取“Sea Glass”所在行`，核对歌名和时长 `4:08`。

[更多屏幕指令](docs/control-commands.md) · [支持的语言](docs/languages.md) · [自定义模型与费用](docs/custom-models.md)

### 在文字版或助手版试试第一条指令

1. 点按 **Tide 在哪？**，练习列表中的 Tide 卡片会高亮显示。
2. 点按 **打开它**，查看预览，再点按 **确认**。你会看到“Tide · 正午涨潮”。
3. 点按 **打开 Reef**，在确认前点按 **更改列表**。刚才的预览立即失效。此时列表中有两张 Tide 卡片，再问一次 `Tide 在哪？`，Freedive 会提示有多个匹配项。再点一次 **更改列表**，恢复为一张 Tide 卡片。

还可以试试[指令目录和计时器](docs/ANDROID.md#quick-tools)、[桌面快捷方式](docs/ANDROID.md#launch-shortcuts)和[离线指令建议](docs/ANDROID.md#offline-suggestions)。

### Freedive 助手 · Android 12+

语音识别和屏幕指引都可选。要使用屏幕指引，请在 **Freedive 助手** 中点按 **选择数字助理**，按照 [设置指南](docs/ANDROID.md#optional-assistant) 将其设为默认数字助理。使用语音需要设备支持本机识别，并安装相应的语言包。

设置好默认数字助理后，打开 Android 设置。看到“显示”时，唤起助理，输入 `显示在哪里？`，点按 **查找**。提问时请使用屏幕上的原文。如果屏幕上写的是 Display，就问 `Where is Display?`。

要验证跨应用操作，请另外安装[歌单应用 Playlists](https://github.com/LarryWg/freedive/releases/download/v0.2.0/Playlists.apk)。打开 **歌单**，点按 **唤起助理**，输入 `Weekend 在哪里？`，点按 **查找**。找到 Weekend 后，依次点按 **打开它** 和 **确认**。Freedive 会核对打开的歌单是否为 Weekend。

<details>
<summary>查看签名版助手在歌单中的操作 · v0.1.0</summary>

<p align="center">
  <a href="docs/media/v0.1.0/ask.png"><img src="docs/media/v0.1.0/ask.png" width="32%" alt="在歌单中询问 Weekend 在哪里"></a>
  <a href="docs/media/v0.1.0/find.png"><img src="docs/media/v0.1.0/find.png" width="32%" alt="助手标出 Weekend，并显示打开它按钮"></a>
  <a href="docs/media/v0.1.0/confirm.png"><img src="docs/media/v0.1.0/confirm.png" width="32%" alt="核对歌单名称，选择确认、编辑或停止"></a>
</p>

<p align="center"><strong>提问 · 查找 · 确认</strong></p>

</details>

## Android 演示

### 悬浮小蝠鲼

点按小蝠鲼就能打字，此时麦克风保持关闭。点按麦克风，等 Android 准备就绪，小蝠鲼就会出现在输入框上方。点按白色停止按钮取消聆听，或点按小蝠鲼切回文字输入。

<p align="center">
  <a href="docs/media/manta-mic.gif"><img src="docs/media/manta-mic.gif" width="504" alt="语音输入特写，依次显示启动语音、说话或打字、正在聆听，最后收回小圆钮"></a>
</p>

[控制版](docs/control-commands.md)的小蝠鲼可以停在设置页面的边缘。在歌单应用里说 `Tap Search`，就能看到光标移到搜索按钮。点按小蝠鲼上的红色停止标记可以中止操作。助手版还能直接在当前应用上方算出 `18 × 4`。

<p align="center">
  <a href="docs/media/manta-settings.png"><img src="docs/media/manta-settings.png" width="32%" alt="小蝠鲼停在 Android 设置页面右侧"></a>
  <a href="docs/media/floating-manta.gif"><img src="docs/media/floating-manta.gif" width="32%" alt="模拟识别到 Tap Search 后，光标移到搜索按钮并打开歌曲输入框"></a>
  <a href="docs/media/assist-answer.png"><img src="docs/media/assist-answer.png" width="32%" alt="助手在歌单上方显示 18 乘 4 等于 72"></a>
</p>

<p align="center"><strong>系统设置 · 点按搜索 · 快速计算</strong></p>

### 更多用法

以下三个演示录自开启飞行模式的 Android 15 模拟器。点按图下的文字可观看原始视频。也可以[从源码构建](docs/ANDROID.md#build-from-source)。

<p align="center">
  <a href="docs/media/practice.gif"><img src="docs/media/practice.gif" width="32%" alt="在练习列表里圈出 Tide、指向 Reef，再把 5 英里换算成公里"></a>
  <a href="docs/media/screen-guide.gif"><img src="docs/media/screen-guide.gif" width="32%" alt="在 Android 设置里圈出应用、指向电池并画出波浪"></a>
  <a href="docs/media/guide-playlists.gif"><img src="docs/media/guide-playlists.gif" width="32%" alt="移动助手面板，找到 Weekend 歌单，确认后核对打开的歌单"></a>
</p>

<p align="center">
  <a href="docs/media/practice.mp4?raw=true"><strong>标注与换算</strong></a> ·
  <a href="docs/media/screen-guide.mp4?raw=true"><strong>屏幕指引</strong></a> ·
  <a href="docs/media/guide-playlists.mp4?raw=true"><strong>打开歌单</strong></a>
</p>

- 在练习列表点按 **圈出 Tide**，跟着按钮依次体验[六种标注](docs/media/practice.mp4?raw=true)，点按**停止**即可清除。无需更换默认助理。
- 在[主界面](docs/media/home-live.png)输入 `18 × 4` 或 `5英里转公里`，结果会随输入更新。
- 唤起助手，问 `东京现在几点？` 或 `十八乘以四`，答案会出现在当前应用上方。在设置中试试[圈出应用、指向电池或画一道波浪](docs/ANDROID.md#mark-the-screen)。点按**停止**关闭助手。
- 长按麦克风或提交箭头打开助理工具。点按或上下滑动手柄，即可[移动引导面板](docs/media/guide-playlists.mp4?raw=true)。已输入的文字会保留。

<details>
<summary>更多指令与设置技巧</summary>

- 输入 `北京时间 09:00 是温哥华几点？` 或 `2027-01-02 北京时间 09:00 是温哥华几点？`，点按**预览**，查看[两地日期和时间](docs/ANDROID.md#offline-answers)。
- 在其他应用中选中 `３公里` 或 `北京时间 09:00 是温哥华几点？`，从文字菜单中选择 [Freedive 计算](docs/ANDROID.md#calculate-selected-text) 或 **Freedive 助手计算**，查看换算结果。原文会保持不变。
- 添加[桌面小组件](docs/ANDROID.md#launch-shortcuts)，或通过[本机应用](docs/ANDROID.md#open-an-installed-app)查找已安装的应用。安装歌单应用后，打开 Android 设置，唤起助手。输入 `启动应用 歌单`，应用名以手机上的显示为准。点按提交箭头，核对包名后再点按**确认**。
- 在 Freedive 助手中向下滑到[助理设置](docs/ANDROID.md#optional-assistant)，查看手势唤起、本机语音识别引擎和麦克风权限的状态。无需设置语音即可输入指令。
- 点按**屏幕文字**，浏览或筛选当前屏幕上的文字。用**查找**旁的左右箭头翻页，点按没有重名的条目即可标出位置。

</details>

## 你能控制什么

在设置中唤起助手，输入 `带我去无线网络设置`。查看建议后，确认打开网络设置页。Wi-Fi 开关仍保持关闭。[观看动图](docs/media/wifi-handoff.gif) · [Android 12 原始视频 · 16 秒](docs/media/wifi-handoff.mp4?raw=true)

<p align="center">
  <a href="docs/media/wifi-offer.png"><img src="docs/media/wifi-offer.png" width="32%" alt="助手建议打开 Wi-Fi 设置"></a>
  <a href="docs/media/wifi-preview.png"><img src="docs/media/wifi-preview.png" width="32%" alt="Freedive 预览将打开的页面，等待用户确认"></a>
  <a href="docs/media/wifi-arrival.png"><img src="docs/media/wifi-arrival.png" width="32%" alt="Android 的网络设置页已打开，Wi-Fi 仍处于关闭状态"></a>
</p>

- **直接执行。** 控制版可以立即打开应用和设置页面、启动新计时器或操作常见的导航控件。想逐步确认，可以关闭主界面的直接执行和悬浮蝠鲼的快速导航。控制版会在本机分别记住这两个开关的设置。文字版和助手版默认先预览。共享数据、替换计时器和模型建议仍需确认。目标或窗口发生变化时，待执行的操作会取消。
- **屏幕访问。** 只有控制版提供可选的无障碍服务，使用时会读取 Android 提供的控件标签和状态。受保护的界面或没有可读标签的页面可能无法操作。Freedive 不截屏。唤起助手时，Android 可以提供一次性的界面信息用于指引。
- **费用与隐私。** 本地指令**不收取模型费**。文字版、助手版和歌单都不申请联网权限。控制版只有在你主动请求模型时，才会把指令和你明确选择的标签发给指定服务器。服务商可能按用量收费。[了解估价和 llama.cpp、SGLang 配置](docs/custom-models.md)。
- **语言。** 界面支持英文和简体中文。可用 32 种语言的[固定句式](docs/languages.md)执行部分指令。也可以在[我的短语](docs/languages.md#teach-a-phrase)中为目标应用或设置页面保存自己的说法。语音输入需要手机支持相应的本地语音包。模型能否听懂其他说法取决于模型本身。

## 参与贡献

第一次贡献代码，可以从[指令测试](src/test/kotlin/dev/freedive)入手。比如，验证 `打开相机` 能生成预览，而 `不要打开相机` 不会触发操作。另请参阅[构建与测试命令](docs/ANDROID.md#build-or-install)、[路线图](docs/ROADMAP.md)和[贡献指南](.github/CONTRIBUTING.md)。

[研究笔记](docs/RESEARCH.md) · [项目约定](AGENTS.md) · [安全说明](.github/SECURITY.md) · [MIT 许可证](LICENSE)
