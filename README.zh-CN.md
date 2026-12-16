<p align="center">
  <img src="docs/media/manta.gif" width="160" alt="Freedive 的小蝠鲼动画，使用 Blender 建模和渲染">
</p>

<h3 align="center">Freedive</h3>

<p align="center"><strong>先看清下一步，再决定是否继续。</strong></p>

<p align="center">开源 Android 助手，支持中英文语音和文字指令，可离线使用。</p>

<p align="center">
  <a href="https://github.com/LarryWg/freedive/actions/workflows/android.yml"><img height="18" src="https://github.com/LarryWg/freedive/actions/workflows/android.yml/badge.svg?branch=main" alt="main 分支的 Android 持续集成状态"></a>
  <a href="#快速上手"><img height="18" src="https://img.shields.io/badge/Android-8%2B-17835B?logo=android" alt="Android 8 及以上版本"></a>
  <a href="build.gradle.kts"><img height="18" src="https://img.shields.io/badge/Kotlin-7155ce?logo=kotlin" alt="Kotlin"></a>
  <a href="LICENSE"><img height="18" src="https://img.shields.io/badge/MIT-1972b3" alt="MIT 许可证"></a>
</p>

<p align="center">
  <a href="https://github.com/LarryWg/freedive/releases/latest/download/Freedive-Assist.apk"><strong>下载助手版 · Android 12+</strong></a> ·
  <a href="https://github.com/LarryWg/freedive/releases/latest/download/Freedive.apk"><strong>下载文字版 · Android 8+</strong></a>
</p>

<p align="center">
  签名正式版 · v0.1.0 · <a href="#试试开发版">从源码构建，体验新功能</a>
</p>

<p align="center">
  <a href="#快速上手"><strong>安装</strong></a> ·
  <a href="#android-演示">演示</a> ·
  <a href="docs/ANDROID.md">文档</a> ·
  <a href=".github/CONTRIBUTING.md">参与贡献</a>
</p>

<p align="center"><a href="README.md">English</a> · <strong>简体中文</strong></p>

## Android 演示

以下视频均在开启飞行模式的 Android 15 模拟器上录制，使用的是开发版。先在无需权限的文字版中练习标注，再看助手如何在系统设置中指向电池、移动面板并打开歌单。

<p align="center">
  <a href="docs/media/practice.mp4?raw=true"><img src="docs/media/practice-point.png" width="28%" alt="箭头指向练习列表中的 Reef"></a>
  <a href="docs/media/screen-guide.mp4?raw=true"><img src="docs/media/point-to-battery.png" width="28%" alt="箭头指向 Android 设置中的电池选项"></a>
  <a href="docs/media/guide-playlists.mp4?raw=true"><img src="docs/media/guide-playlists.png" width="28%" alt="助手已核实歌单应用打开了 Weekend"></a>
</p>

<p align="center">
  <a href="docs/media/practice.mp4?raw=true"><strong>标注练习和实时换算 · 20 秒</strong></a> ·
  <a href="docs/media/screen-guide.mp4?raw=true"><strong>屏幕指引 · 25 秒</strong></a> ·
  <a href="docs/media/guide-playlists.mp4?raw=true"><strong>移动面板并打开 Weekend · 21 秒</strong></a>
</p>

<details>
<summary>早期设计原型和插图</summary>

<p align="center">
  <a href="docs/media/guide.mp4?raw=true"><img src="docs/media/freedive.png" width="100%" alt="观看设计预览。中间是 Freedive，两侧是 Android 设置和歌单确认界面"></a>
</p>

以下截图和录屏展示的是设计原型。当前开发版已经支持[标注屏幕文字和绘图](docs/ANDROID.md#mark-the-screen)，控件和图案与预览有所不同。想试试正式版，请看[快速上手](#快速上手)。要体验最新功能，可以[从源码构建](docs/ANDROID.md#build-from-source)。

<p align="center">
  <a href="docs/media/home.png"><img src="docs/media/home.png" width="23%" alt="Freedive 首页上的 Tide 和 Reef 练习卡片"></a>
  <a href="docs/media/point.png"><img src="docs/media/point.png" width="23%" alt="弧形箭头指向 Android 设置中的电池选项"></a>
  <a href="docs/media/answer.png"><img src="docs/media/answer.png" width="23%" alt="计算结果 43.2 浮现在设置界面上"></a>
  <a href="docs/media/playlist.png"><img src="docs/media/playlist.png" width="23%" alt="在 Playlists 中打开 Weekend 歌单前，Freedive 请你确认"></a>
</p>

<table>
  <tr>
    <td width="38%" align="center">
      <a href="docs/media/guide.gif"><img src="docs/media/guide.gif" width="166" alt="Freedive 在 Android 设置界面上圈出 Apps、画出波浪，再显示计算结果"></a>
    </td>
    <td>
      <p><strong>演示中的三条指令</strong></p>
      <p><code>Circle Apps</code> 会圈出 Android 设置里的 Apps。何时点开，由你决定。</p>
      <p><code>Draw a wave</code> 会在屏幕上画一道波浪。想画一颗星，试试 <code>画星星</code>。</p>
      <p>输入 <code>What is 18% of 240?</code>，答案 <strong>43.2</strong> 就会出现在当前界面上。</p>
      <p>开发版中，点按<strong>编辑</strong>可修改标注指令。先点按<strong>停止</strong>关闭指引，再操作原来的应用。</p>
      <p><a href="docs/media/guide.mp4?raw=true"><strong>观看屏幕指引演示</strong></a> · 22 秒</p>
      <p><a href="docs/media/playlist.mp4?raw=true"><strong>观看打开歌单前的确认流程</strong></a> · 23 秒</p>
      <p><a href="docs/media/cursor.gif"><strong>观看鱿鱼光标演示</strong></a> · 慢动作</p>
    </td>
  </tr>
</table>

</details>

## 快速上手

Freedive 在手机上运行，无需注册账号或下载模型。你可以问某个设置在哪里，也可以输入 `倒计时 5 分钟`，预览并确认后开始计时。离开应用时，倒计时会停止。

用手机选择一个版本下载。Android 12 及以上版本推荐[助手版](https://github.com/LarryWg/freedive/releases/latest/download/Freedive-Assist.apk)，支持文字输入，也可使用语音和屏幕指引。Android 8 及以上版本可以安装[文字版](https://github.com/LarryWg/freedive/releases/latest/download/Freedive.apk)，无需任何权限。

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

### 试试开发版

以下功能可通过[源码构建](docs/ANDROID.md#build-from-source)体验，已发布的 v0.1.0 暂未包含这些功能。

- 在练习列表点按 **圈出 Tide**，跟着按钮依次体验[六种标注](docs/media/practice.mp4?raw=true)，点按**停止**即可清除。无需更换默认助理。
- 在[主界面](docs/media/home-live.png)输入 `18 × 4` 或 `5英里转公里`，结果会随输入更新。
- 输入 `北京时间 09:00 是温哥华几点？` 或 `2027-01-02 北京时间 09:00 是温哥华几点？`，点按**预览**，查看[两地日期和时间](docs/ANDROID.md#offline-answers)。
- 在其他应用中选中 `３公里` 或 `北京时间 09:00 是温哥华几点？`，从文字菜单中选择 [Freedive 计算](docs/ANDROID.md#calculate-selected-text) 或 **Freedive 助手计算**，查看换算结果。原文会保持不变。
- 添加[桌面小组件](docs/ANDROID.md#launch-shortcuts)，或通过[本机应用](docs/ANDROID.md#open-an-installed-app)查找已安装的应用。安装歌单应用后，打开 Android 设置，唤起助手。输入 `启动应用 歌单`，应用名以手机上的显示为准。点按**预览**，核对包名后再点按**确认**。
- 在 Freedive 助手中向下滑到[助理设置](docs/ANDROID.md#optional-assistant)，查看手势唤起、本机语音识别引擎和麦克风权限的状态。无需设置语音即可输入指令。
- 在设置中唤起助手，输入 `带我去无线网络设置`。查看[Android 12 演示 · 16 秒](docs/media/wifi-handoff.mp4?raw=true)，了解如何从英文建议进入预览，确认后打开 Wi-Fi 设置页。Wi-Fi 开关仍保持关闭。
- 点按提示旁的箭头，或在箭头上向上或向下滑动，即可[移动引导面板](docs/media/guide-playlists.mp4?raw=true)。已输入的文字会保留。
- 点按**屏幕文字**，浏览或筛选当前屏幕上的文字。用**查找**旁的左右箭头翻页，点按没有重名的条目即可标出位置。
- 唤起助手，问 `东京现在几点？` 或 `十八乘以四`，答案会出现在当前应用上方。在设置中试试[圈出应用、指向电池或画一道波浪](docs/ANDROID.md#mark-the-screen)。点按**停止**关闭助手。

## 你能控制什么

- **屏幕访问。** 唤起助理时，Android 可以向 Freedive 提供当前界面的文字和布局。Freedive 只在内存中保留这一份界面信息，不请求屏幕截图，也无法代你点击其他应用。
- **本机处理。** [指令解析](src/main/kotlin/dev/freedive/Commands.kt)和[指令建议](benchmarks/README.md)都在手机上完成。三个应用都不申请联网权限，也不使用无障碍服务。接收请求的其他应用可能会联网。
- **操作确认。** 输入 `打开相机` 后，点按 **预览** 查看操作。只有点按 **确认**，Freedive 才会把请求交给 Android。修改指令、离开应用或点按 **停止** 都会取消待确认的操作。

## 参与贡献

第一次贡献代码，可以从[指令测试](src/test/kotlin/dev/freedive)入手。比如，验证 `打开相机` 能生成预览，而 `不要打开相机` 不会触发操作。另请参阅[构建与测试命令](docs/ANDROID.md#build-or-install)、[路线图](docs/ROADMAP.md)和[贡献指南](.github/CONTRIBUTING.md)。

[研究笔记](docs/RESEARCH.md) · [项目约定](AGENTS.md) · [安全说明](.github/SECURITY.md) · [MIT 许可证](LICENSE)
