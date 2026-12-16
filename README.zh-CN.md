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

**开发预览** · [v0.1.0 签名版](#快速上手)暂未包含悬浮小蝠鲼。演示录自 Android 12 和 15 模拟器，语音识别结果由程序模拟。

## 快速上手

<p align="center">
  <a href="https://github.com/LarryWg/freedive/actions/workflows/android.yml"><img height="18" src="https://github.com/LarryWg/freedive/actions/workflows/android.yml/badge.svg?branch=main" alt="main 分支的 Android 持续集成状态"></a>
  <a href="#快速上手"><img height="18" src="https://img.shields.io/badge/Android-8%2B-17835B?logo=android" alt="Android 8 及以上版本"></a>
  <a href="build.gradle.kts"><img height="18" src="https://img.shields.io/badge/Kotlin-7155ce?logo=kotlin" alt="Kotlin"></a>
  <a href="LICENSE"><img height="18" src="https://img.shields.io/badge/MIT-1972b3" alt="MIT 许可证"></a>
</p>

Freedive 是一款开源助手，在手机上离线处理中文和英文指令，无需注册账号或下载模型。你可以问某个设置在哪里，也可以输入 `倒计时 5 分钟`，预览并确认后开始计时。离开应用时，倒计时会停止。

在手机上选择一个 v0.1.0 签名版 APK 下载。

- [**助手版**](https://github.com/LarryWg/freedive/releases/latest/download/Freedive-Assist.apk)适用于 **Android 12 及以上版本**，支持文字输入，也可使用语音和屏幕指引。
- [**文字版**](https://github.com/LarryWg/freedive/releases/latest/download/Freedive.apk)适用于 **Android 8 及以上版本**，无需任何权限。

打开下载的 APK。如果系统提示，请临时允许浏览器或文件管理器安装应用，点按**安装**，完成后关闭该权限。[发布说明与校验值](https://github.com/LarryWg/freedive/releases/latest) · [从源码构建](docs/ANDROID.md#build-or-install)

### 试试第一条指令

1. 点按 **Tide 在哪？**，练习列表中的 Tide 卡片会高亮显示。
2. 点按 **打开它**，查看预览，再点按 **确认**。你会看到“Tide · 正午涨潮”。
3. 点按 **打开 Reef**，在确认前点按 **更改列表**。刚才的预览立即失效。此时列表中有两张 Tide 卡片，再问一次 `Tide 在哪？`，Freedive 会提示有多个匹配项。再点一次 **更改列表**，恢复为一张 Tide 卡片。

还可以试试[指令目录和计时器](https://github.com/LarryWg/freedive/blob/v0.1.0/docs/ANDROID.md#quick-tools)、[桌面快捷方式](https://github.com/LarryWg/freedive/blob/v0.1.0/docs/ANDROID.md#launch-shortcuts)和[离线指令建议](https://github.com/LarryWg/freedive/blob/v0.1.0/docs/ANDROID.md#offline-suggestions)。

### Freedive 助手 · Android 12+

语音识别和屏幕指引都可选。要使用屏幕指引，请在 **Freedive 助手** 中点按 **选择数字助理**，按照 [v0.1.0 设置指南](https://github.com/LarryWg/freedive/blob/v0.1.0/docs/ANDROID.md#optional-assistant) 将其设为默认数字助理。使用语音需要设备支持本机识别，并安装相应的语言包。

设置好默认数字助理后，打开 Android 设置。看到“显示”时，唤起助理，输入 `显示在哪里？`，点按 **查找**。提问时请使用屏幕上的原文。如果屏幕上写的是 Display，就问 `Where is Display?`。

要验证跨应用操作，请另外安装[歌单应用 Playlists](https://github.com/LarryWg/freedive/releases/latest/download/Playlists.apk)。打开 **歌单**，点按 **唤起助理**，输入 `Weekend 在哪里？`，点按 **查找**。找到 Weekend 后，依次点按 **打开它** 和 **确认**。Freedive 会核对打开的歌单是否为 Weekend。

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

### 小蝠鲼开发预览

点按小蝠鲼就能打字，此时麦克风保持关闭。点按麦克风，等 Android 准备就绪，小蝠鲼就会出现在输入框上方。点按白色停止按钮取消聆听，或点按小蝠鲼切回文字输入。

<p align="center">
  <a href="docs/media/manta-mic.gif"><img src="docs/media/manta-mic.gif" width="504" alt="语音输入特写，依次显示启动语音、说话或打字、正在聆听，最后收回小圆钮"></a>
</p>

开发中的 Control 版可以在设置页面上悬浮。在歌单应用里说 `Tap Search`，就能看到光标移到搜索按钮。点按小蝠鲼上的红色停止标记可以中止操作。助手版还能直接在当前应用上方算出 `18 × 4`。

<p align="center">
  <a href="docs/media/manta-settings.png"><img src="docs/media/manta-settings.png" width="32%" alt="小蝠鲼停在 Android 设置页面右侧"></a>
  <a href="docs/media/floating-manta.gif"><img src="docs/media/floating-manta.gif" width="32%" alt="模拟识别到 Tap Search 后，光标移到搜索按钮并打开歌曲输入框"></a>
  <a href="docs/media/assist-answer.png"><img src="docs/media/assist-answer.png" width="32%" alt="助手在歌单上方显示 18 乘 4 等于 72"></a>
</p>

<p align="center"><strong>系统设置 · 点按搜索 · 快速计算</strong></p>

### 试试开发版

[从源码构建](docs/ANDROID.md#build-from-source)即可试试下面三个演示。动图录自开启飞行模式的 Android 15 模拟器。点按图下的文字可观看原始视频。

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
- 点按提示旁的箭头，或在箭头上向上或向下滑动，即可[移动引导面板](docs/media/guide-playlists.mp4?raw=true)。已输入的文字会保留。

<details>
<summary>更多指令与设置技巧</summary>

- 输入 `北京时间 09:00 是温哥华几点？` 或 `2027-01-02 北京时间 09:00 是温哥华几点？`，点按**预览**，查看[两地日期和时间](docs/ANDROID.md#offline-answers)。
- 在其他应用中选中 `３公里` 或 `北京时间 09:00 是温哥华几点？`，从文字菜单中选择 [Freedive 计算](docs/ANDROID.md#calculate-selected-text) 或 **Freedive 助手计算**，查看换算结果。原文会保持不变。
- 添加[桌面小组件](docs/ANDROID.md#launch-shortcuts)，或通过[本机应用](docs/ANDROID.md#open-an-installed-app)查找已安装的应用。安装歌单应用后，打开 Android 设置，唤起助手。输入 `启动应用 歌单`，应用名以手机上的显示为准。点按**预览**，核对包名后再点按**确认**。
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

- **屏幕访问。** 唤起助理时，Android 可以向 Freedive 助手版提供当前界面的文字和布局。助手版只在内存中保留这一份界面信息，不请求屏幕截图，也无法代你点击其他应用。
- **本机处理。** [指令解析](src/main/kotlin/dev/freedive/Commands.kt)和[指令建议](benchmarks/README.md)都在手机上完成。v0.1.0 的三个签名版应用都不申请联网权限，也不使用无障碍服务。接收请求的其他应用可能会联网。
- **操作确认。** 输入 `打开相机` 后，点按 **预览** 查看操作。只有点按 **确认**，Freedive 才会把请求交给 Android。修改指令、离开应用或点按 **停止** 都会取消待确认的操作。

## 参与贡献

第一次贡献代码，可以从[指令测试](src/test/kotlin/dev/freedive)入手。比如，验证 `打开相机` 能生成预览，而 `不要打开相机` 不会触发操作。另请参阅[构建与测试命令](docs/ANDROID.md#build-or-install)、[路线图](docs/ROADMAP.md)和[贡献指南](.github/CONTRIBUTING.md)。

[研究笔记](docs/RESEARCH.md) · [项目约定](AGENTS.md) · [安全说明](.github/SECURITY.md) · [MIT 许可证](LICENSE)
