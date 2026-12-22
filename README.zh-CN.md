<h1 align="center">
  <a href="https://larrywg.github.io/freedive/"><img src="docs/media/logo.png" width="112" height="112" alt="Pip 和珍珠白光标"></a><br>
  Freedive
</h1>

<p align="center">
  <strong>开源的 Android 小助手，陪你聊天，也能帮你操作手机。</strong><br>
  打字或说出目标，随时查看进度、改口或点按停止。
</p>

<h3 align="center"><a href="https://github.com/LarryWg/freedive/releases/download/v0.7.0-beta.1/Freedive-Control.apk">下载 Freedive Control 测试版，支持 Android 12 及以上</a></h3>
<p align="center">
  0.7.0 Beta 1 · 103 MB ·
  <a href="https://github.com/LarryWg/freedive/releases/tag/v0.7.0-beta.1">已知问题</a> ·
  <a href="https://larrywg.github.io/freedive/#demos">观看演示</a> ·
  <a href="https://github.com/LarryWg/freedive/releases/latest">稳定版</a> ·
  <a href="README.md">English</a>
</p>

<p align="center">
  <img src="docs/media/freedive.webp" width="100%" alt="毛茸茸的 Pip 和珍珠白光标，旁边的 Pixel 9 上正在画一条鲸鱼。">
</p>

## 看看 Pip 能做什么

<p align="center">
  <a href="https://larrywg.github.io/freedive/#demo-drawing"><img width="31%" src="website/assets/beta/drawing.gif" alt="Pip 画了一只睡着的小猫和一颗粉色爱心"></a>
  <a href="https://larrywg.github.io/freedive/#demo-command"><img width="31%" src="website/assets/beta/command.gif" alt="Pip 打开时钟并切换到秒表"></a>
  <a href="https://larrywg.github.io/freedive/#demo-virtual"><img width="31%" src="website/assets/beta/virtual.gif" alt="Pip 在副屏打开文件，用户接手后切回主屏"></a>
</p>

- [画一只小猫](https://larrywg.github.io/freedive/#demo-drawing)。Pip 回放预先录好的模型回复，在手机上逐笔画出 24 笔。画好后可以编辑或保存。
- [打开时钟，切到秒表](https://larrywg.github.io/freedive/#demo-command)。从输入指令到确认秒表标签页，全程原速播放，保留了模型等待时间。
- [在副屏打开文件](https://larrywg.github.io/freedive/#demo-virtual)。主屏仍然显示聊天。用户轻点 **Open here** 接手，文件应用回到主屏。还可以[在后台启动秒表](https://larrywg.github.io/freedive/#demo-stopwatch)。这个功能需要手机保持解锁，运行 Android 16 或更新版本，并有兼容的副屏。[设置或关闭副屏](https://github.com/LarryWg/freedive/blob/v0.7.0-beta.1/docs/pip-workspace.md#try-a-second-display)。

这些视频录自运行签名测试版的 Android 16 模拟器。除画画外，演示使用 Mac 上的 Qwen3.5-4B 本地服务。副屏演示使用 Android 模拟的副屏，剪掉了接手前的空等时间。

## 开始使用

<p align="center">
  <a href="https://larrywg.github.io/freedive/#demo-setup"><img width="31%" src="website/assets/beta/setup.gif" alt="Pip 的五步设置向导"></a>
  <a href="https://larrywg.github.io/freedive/#demo-reply"><img width="31%" src="website/assets/beta/reply.gif" alt="Pip 在主屏幕解释什么是小组件，用户把回答移到一边"></a>
  <a href="https://larrywg.github.io/freedive/#demo-chat"><img width="31%" src="website/assets/beta/chat.gif" alt="不用共享屏幕也可以问 Pip 萤火虫为什么会发光"></a>
</p>

1. 打开 [设置向导](https://larrywg.github.io/freedive/#demo-setup)，[选择模型](https://github.com/LarryWg/freedive/blob/v0.7.0-beta.1/docs/custom-models.md)。无需注册 Freedive 账号。模型提供商可能需要登录或收费。
2. 选择 **Chat**，可以直接[聊天](https://larrywg.github.io/freedive/#demo-chat)，无需无障碍权限。在 **Settings → Appearance** 选择[浅色](website/assets/beta/light.webp)、[深色](website/assets/beta/dark.webp)或跟随系统。
3. 要使用 **Watch Pip**，在 Android 无障碍设置中启用 **Freedive Control**。打开 **Agent mode** 后，模型可以收到可见文字和控件信息。Android 14 及以上可单独开启截屏分享。
4. 点按 **Show Pip**，在其他应用上方输入问题。[回答气泡](https://larrywg.github.io/freedive/#demo-reply)可以拖动或关闭，输入栏仍然可用。点击红色方块可取消后续步骤。

[![新界面的浅色和深色主题，Pip 在两个手机屏幕之间微笑](website/assets/beta/themes.webp)](https://larrywg.github.io/freedive/#setup)

> 测试版可能因弹窗、键盘或界面变化而中断，也可能过早报告完成。请先在应用中核实结果再重试。Android 已经接收的操作可能仍会执行。

[使用指南](https://github.com/LarryWg/freedive/blob/v0.7.0-beta.1/docs/pip-workspace.md) · [实时语音和屏幕共享](https://github.com/LarryWg/freedive/blob/v0.7.0-beta.1/docs/custom-models.md#live-sessions) · [测试版源码](https://github.com/LarryWg/freedive/tree/v0.7.0-beta.1) · [稳定版下载](https://github.com/LarryWg/freedive/releases/latest)

[官网](https://larrywg.github.io/freedive/) · [早期演示](https://larrywg.github.io/freedive/#how) · [Android 构建](docs/ANDROID.md) · [故障排查](docs/troubleshooting.md) · [参与开发](.github/CONTRIBUTING.md) · [安全](.github/SECURITY.md) · [MIT](LICENSE)
