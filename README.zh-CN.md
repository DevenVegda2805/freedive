<p align="center">
  <img src="docs/media/manta.gif" width="116" alt="Freedive 的小蝠鲼动画，使用 Blender 建模和渲染">
</p>

<h1 align="center">Freedive</h1>

<p align="center"><strong>打字或说出指令，看光标移向目标。</strong></p>

<p align="center">开源 Android 助手。说出或输入任务，跟着蝠鲼查看进度，随时可以停下。</p>

<p align="center">
  <a href="https://github.com/LarryWg/freedive/actions/workflows/android.yml"><img height="18" src="https://github.com/LarryWg/freedive/actions/workflows/android.yml/badge.svg?branch=main" alt="main 分支的 Android 持续集成状态"></a>
  <a href="#快速上手"><img height="18" src="https://img.shields.io/badge/Android-8%2B-17835B?logo=android" alt="Android 8 及以上版本"></a>
  <a href="build.gradle.kts"><img height="18" src="https://img.shields.io/badge/Kotlin-7155ce?logo=kotlin" alt="Kotlin"></a>
  <a href="LICENSE"><img height="18" src="https://img.shields.io/badge/MIT-1972b3" alt="MIT 许可证"></a>
</p>

<p align="center">
  <a href="https://github.com/LarryWg/freedive/releases/download/v0.2.0/Freedive-Control.apk"><strong>下载控制版 · Android 12+</strong></a> ·
  <a href="https://github.com/LarryWg/freedive/releases/tag/v0.2.0">其他安装包和校验值</a>
</p>

<p align="center"><strong>v0.2.0 预发布版 · 仅在模拟器上测试</strong></p>

<p align="center">
  <a href="#快速上手"><strong>安装</strong></a> ·
  <a href="#android-演示">演示</a> ·
  <a href="docs/ANDROID.md">文档</a> ·
  <a href=".github/CONTRIBUTING.md">参与贡献</a>
</p>

<p align="center"><a href="README.md">English</a> · <strong>简体中文</strong></p>

## Android 演示

把小蝠鲼拖到屏幕上顺手的位置。轻点它就能打字，也可以点麦克风说出指令。操作结束后，输入框会收成一个小圆点。

<p align="center">
  <img src="docs/media/manta-home.png" width="30%" alt="悬浮在 Android 主屏幕上的小蝠鲼">
  <img src="docs/media/manta-listening.png" width="30%" alt="小蝠鲼正在聆听，旁边有白色停止按钮">
  <img src="docs/media/assist-answer.png" width="30%" alt="Freedive 助手在歌单上方显示 18 × 4 的答案 72">
</p>

<p align="center"><strong>主屏幕待命 · 聆听指令 · 在当前应用上方回答问题</strong></p>

以上演示使用 Android 12 及以上版本的模拟器。[设置 Freedive Control](docs/control-commands.md) 即可使用悬浮蝠鲼和屏幕操作。[Freedive 助手](docs/ANDROID.md#optional-assistant) 可以在当前应用上方回答问题。

### 从打字切换到语音

打字时麦克风保持关闭。点按麦克风，等 Android 准备好接收语音，小蝠鲼就会出现。点白色停止按钮可以取消，点小蝠鲼可以切回打字。

<p align="center">
  <img src="docs/media/manta-mic.gif" width="456" alt="输入框从文字模式切换到语音启动、聆听和停止状态">
</p>

### 在歌单里滚动和搜索

输入 `向下滚动` 浏览列表。在英文界面再试试 `点击 Search`，光标会从上次停留的位置移到搜索按钮。点小蝠鲼上的红色标记即可停止操作。

<p align="center">
  <img src="docs/media/manta-swipe.gif" width="35%" alt="输入向下滚动后，歌单向上移动，显示更多选项">
  <img src="docs/media/manta-search.gif" width="35%" alt="输入点击搜索后，光标移到搜索按钮并打开歌曲输入框">
</p>

文字指令在 Android 12 模拟器的 Playlists 示例应用中实际执行。Android 15 模拟器上的语音演示使用模拟的语音识别事件。

## 快速上手

**v0.2.0 是预发布版，仅在 Android 模拟器上测试过。** 真机兼容性、各厂商的系统设置和实际麦克风录音仍待验证。也可以下载[上一个正式版 v0.1.0](https://github.com/LarryWg/freedive/releases/tag/v0.1.0)。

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

### 更多用法

- 在练习列表点按 **圈出 Tide**，跟着按钮依次体验六种标注，点按**停止**即可清除。无需更换默认助理。
- 在主界面输入 `18 × 4` 或 `5英里转公里`，结果会随输入更新。
- 输入 `北京时间 09:00 是温哥华几点？` 或 `2027-01-02 北京时间 09:00 是温哥华几点？`，点按**预览**，查看[两地日期和时间](docs/ANDROID.md#offline-answers)。
- 在其他应用中选中 `３公里` 或 `北京时间 09:00 是温哥华几点？`，从文字菜单中选择 [Freedive 计算](docs/ANDROID.md#calculate-selected-text) 或 **Freedive 助手计算**，查看换算结果。原文会保持不变。
- 添加[桌面小组件](docs/ANDROID.md#launch-shortcuts)，或通过[本机应用](docs/ANDROID.md#open-an-installed-app)查找已安装的应用。安装歌单应用后，打开 Android 设置，唤起助手。输入 `启动应用 歌单`，应用名以手机上的显示为准。点按提交箭头，核对包名后再点按**确认**。
- 在 Freedive 助手中向下滑到[助理设置](docs/ANDROID.md#optional-assistant)，查看手势唤起、本机语音识别引擎和麦克风权限的状态。无需设置语音即可输入指令。
- 在设置中唤起助手，输入 `带我去无线网络设置`。查看建议，预览并确认后即可打开 Wi-Fi 设置页。Wi-Fi 开关仍保持关闭。
- 长按麦克风或提交箭头打开助理工具。点按或上下滑动手柄，即可移动引导面板。已输入的文字会保留。
- 点按**屏幕文字**，浏览或筛选当前屏幕上的文字。用**查找**旁的左右箭头翻页，点按没有重名的条目即可标出位置。
- 唤起助手，问 `东京现在几点？` 或 `十八乘以四`，答案会出现在当前应用上方。在设置中试试[圈出应用、指向电池或画一道波浪](docs/ANDROID.md#mark-the-screen)。点按**停止**关闭助手。

## 你能控制什么

- **直接执行。** 控制版可以立即打开应用和设置页面、启动新计时器或操作常见的导航控件。想逐步确认，可以关闭主界面的直接执行和悬浮蝠鲼的快速导航。文字版和助手版默认先预览。共享数据、替换计时器和模型建议仍需确认。目标或窗口发生变化时，待执行的操作会取消。
- **屏幕访问。** 只有控制版提供可选的无障碍服务，使用时会读取 Android 提供的控件标签和状态。受保护的界面或没有可读标签的页面可能无法操作。Freedive 不截屏。唤起助手时，Android 可以提供一次性的界面信息用于指引。
- **费用与隐私。** 本地指令**不收取模型费**。文字版、助手版和歌单都不申请联网权限。控制版只有在你主动请求模型时，才会把指令和你明确选择的标签发给指定服务器。服务商可能按用量收费。[了解估价和 llama.cpp、SGLang 配置](docs/custom-models.md)。
- **语言。** 界面支持英文和简体中文。可用 32 种语言的[固定句式](docs/languages.md)执行部分指令。也可以在[我的短语](docs/languages.md#teach-a-phrase)中为目标应用或设置页面保存自己的说法。语音输入需要手机支持相应的本地语音包。模型能否听懂其他说法取决于模型本身。

## 参与贡献

第一次贡献代码，可以从[指令测试](src/test/kotlin/dev/freedive)入手。比如，验证 `打开相机` 能生成预览，而 `不要打开相机` 不会触发操作。另请参阅[构建与测试命令](docs/ANDROID.md#build-or-install)、[路线图](docs/ROADMAP.md)和[贡献指南](.github/CONTRIBUTING.md)。

[研究笔记](docs/RESEARCH.md) · [项目约定](AGENTS.md) · [安全说明](.github/SECURITY.md) · [MIT 许可证](LICENSE)
