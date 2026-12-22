<h1 align="center">
  <img src="docs/media/logo.png" width="112" height="112" alt="Pip 和珍珠白光标"><br>
  Freedive
</h1>

<p align="center">
  <strong>告诉 Pip，你想用手机做什么。</strong><br>
  说出或输入目标，跟着珍珠白的小光标看进度。轻点红色方块，随时停止。
</p>

<p align="center">
  <a href="https://larrywg.github.io/freedive/">官网</a> ·
  <a href="https://github.com/LarryWg/freedive/releases/latest/download/Freedive-Control.apk">下载 APK</a> ·
  <a href="docs/custom-models.md">选择模型</a> ·
  <a href="README.md">English</a>
</p>

<p align="center">
  <img src="docs/media/freedive.webp" width="100%" alt="毛茸茸的 Pip 和珍珠白光标，旁边的 Pixel 9 上正在画一条鲸鱼。">
</p>

## 快速上手

要体验新的规划方式，请[使用当前源码构建 Freedive 控制](docs/ANDROID.md)，并安装到 Android 12 或更高版本的手机上。[最新发布的 APK](https://github.com/LarryWg/freedive/releases/latest) 的操作方式可能有所不同。

1. 打开 Freedive，轻点**选择模型**。可以登录已有账号、输入 API 密钥、在支持的手机上使用 Gemini Nano 或[连接自己的服务器](docs/local-models.md)（英文）。
2. 轻点**启用屏幕控制**，在 Android 无障碍设置中启用 **Freedive 控制**。
3. 在 Freedive 设置中打开**智能体模式**，允许模型查看屏幕上可见的文字和控件。Android 14 及以上版本还可单独开启截屏分享。两项功能默认关闭。
4. 如需使用语音，请在 Freedive 中轻点**设置 → 麦克风**并允许访问。也可以直接打字。
5. 轻点**显示 Pip**，再轻点悬浮的 Pip。输入或说出“打开时钟，切换到秒表”，看看秒表标签是否已选中。也可以通过[快捷设置中的「问问 Pip」或助理手势](docs/ANDROID.md#optional-assistant)唤起 Pip。

开启**智能体模式**后，默认启用的**快速导航**可以让 Pip 自动操作。模型选择下一步，Pip 显示预览，核对目标后再操作。每一步结束后，Pip 都会查看屏幕上的变化。如果结果不明确，请先在应用中检查，再决定是否重试。登录、发送、购买和删除等敏感操作仍由你完成。

想逐步确认，可以在设置中关闭**快速导航**。如果模型难以使用新工具，可以保持快速导航开启，试试[经典规划器](docs/control-commands.md#choose-how-pip-works)（英文）。

[观看 GPT](https://larrywg.github.io/freedive/#run) · [观看 Qwen](https://larrywg.github.io/freedive/#qwen) · 两段 Android 模拟器录屏均以原速播放。

如需连续发出指令，请开启[**任务完成后继续聆听**](docs/ANDROID.md#voice)并轻点一次麦克风。启用**Pip 操作时也能说话**可中断任务或追问刚才的回答。轻点停止即可结束。

打开**设置 → [实时会话](docs/custom-models.md#live-sessions)**，可以使用 GPT-Live 进行语音对话、共享屏幕和操作 Android 应用，或使用 Gemini Live 进行屏幕问答。两者均需各自的 API 密钥，每次共享都要在 Android 上确认。通过 ChatGPT 登录可使用文字和图片。[实时模式](docs/custom-models.md#live-mode)会发送语音转写和屏幕更新。

试着问“什么是单圈时间？”Pip 会用一张[可以移动的卡片](https://larrywg.github.io/freedive/#answer)显示答案。拖动卡片或轻点卡片上的小横条，就能调整位置。

![两段 Pixel 9 真机录屏，Pip 一笔一笔画出一只小猫和一头鲸鱼。](docs/media/ink.gif)

如果模型支持流式输出，Pip 收到最先生成的几笔就能开始画。轻点**保存**就能留下这幅画。也可以[看看 Pip 如何在 Slate 里画画](https://larrywg.github.io/freedive/#cabin)。

[真机测试记录](docs/device-testing.md) · [速度测试](docs/performance.md)

[Android 指南](docs/ANDROID.md) · [屏幕控制](docs/control-commands.md) · [网站](website/) · [Blender 模型](art/pip/) · [参与开发](.github/CONTRIBUTING.md) · [安全](.github/SECURITY.md) · [MIT](LICENSE)
