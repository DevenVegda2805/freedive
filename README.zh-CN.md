<p align="center">
  <a href="website/assets/freedive.mp4?raw=true"><img src="docs/media/freedive.webp" width="100%" alt="Android 版 Freedive 和毛茸茸的小助手 Pip"></a>
</p>

<p align="center">
  <strong>告诉 Pip，你想用手机做什么。</strong><br>
  说出或输入目标，跟着橙色光标看进度。轻点红色方块，随时停止。
</p>

<p align="center">
  <a href="website/assets/freedive.mp4?raw=true"><strong>观看短片 · 1:22</strong></a> ·
  <a href="#快速上手">安装</a> ·
  <a href="docs/custom-models.md">选择模型</a> ·
  <a href="README.md">English</a>
</p>

## 快速上手

本预览版需从源码构建。请在电脑上准备 JDK 17 和 Android SDK 35，连接一部运行 Android 12 或更高版本的手机，再安装 **Freedive 控制**。

```sh
./gradlew installControlDebug
```

1. 打开 Freedive，轻点**选择模型**。可以登录已有账号、输入 API 密钥、连接自己的服务器或在支持的手机上使用 Gemini Nano。
2. 轻点**设置 Pip**，在 Android 无障碍设置中启用 **Freedive 控制**。
3. 在 Freedive 设置中打开**智能体模式**，允许模型查看屏幕上可见的文字和控件。截屏分享需单独开启。两项功能默认关闭。
4. 轻点**显示 Pip**，返回桌面，试试问它“时钟里的计时器在哪儿？”

Pip 会观察当前画面，预览下一步并在执行后检查结果。快速导航可以自动搜索和点按普通控件，修改内容前会请你确认。如果应用失去焦点或操作结果无法核实，Pip 会提醒你。

[![Pip 在 Pixel 9 上用 29 笔画出一只蜂鸟和一朵花。](docs/media/ink.gif)](website/assets/freedive.mp4?raw=true)

模型提供每一笔的路径，Pip 一笔一笔画出来。轻点**保存**就能留下这幅画。也可以[看看 Pip 在 Pixel 8a 上如何用另一个应用画画](website/assets/24-strokes.mp4?raw=true)。

[短片](website/assets/freedive.mp4?raw=true)在 Pixel 9 真机上录制，使用合成语音，并缩短了等待时间。[查看真机测试记录](docs/device-testing.md)。

[Android 指南](docs/ANDROID.md) · [屏幕控制](docs/control-commands.md) · [网站](website/) · [Blender 模型](art/pip/) · [参与开发](.github/CONTRIBUTING.md) · [安全](.github/SECURITY.md) · [MIT](LICENSE)
