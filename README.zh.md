<p align="center">
  <img src="docs/icon.png" width="112" alt="Sound Downloader 应用图标">
</p>

<h1 align="center">Sound Downloader</h1>

<p align="center">
  <b>从准备好的列表下载全部 Freesound、BigSoundBank 和 OpenGameArt 声音</b><br>
  HTML 列表 · 三个来源 · 后台下载 · ZIP 与来源
</p>

<p align="center">
  <a href="LICENSE"><img alt="License: Apache-2.0" src="https://img.shields.io/badge/License-Apache--2.0-blue"></a>
  <img alt="Android 10+" src="https://img.shields.io/badge/Android-10%2B-3DDC84">
  <a href="../../releases/latest"><img alt="Version 4.0" src="https://img.shields.io/badge/Version-4.0-success"></a>
  <img alt="Internet: Freesound, BigSoundBank and OpenGameArt only" src="https://img.shields.io/badge/Internet-Freesound%2C%20BigSoundBank%20%26%20OpenGameArt%20only-lightgrey">
</p>

<p align="center">
  <a href="README.md">English</a> ·
  <a href="README.fr.md">Français</a> ·
  <a href="README.de.md">Deutsch</a> ·
  <a href="README.ru.md">Русский</a> ·
  <b>中文</b> ·
  <a href="README.hi.md">हिन्दी</a>
</p>

---

Sound Downloader 读取一个 HTML 页面，其中包含指向 [Freesound](https://freesound.org)、
[BigSoundBank](https://bigsoundbank.com) 和 [OpenGameArt](https://opengameart.org) 的音效链接，下载全部声音，
并把文件分类放入文件夹。Freesound 和 BigSoundBank 使用你自己的账户。
当电影、游戏或播客需要一份清单中的几十个声音时，非常方便。

**下载：** APK 位于[发布页面](../../releases/latest)。需要 Android 10 或更高版本。

<p align="center">
  <img src="docs/screenshots/zh/list.png" width="24%" alt="已载入的分类列表">
  <img src="docs/screenshots/zh/progress.png" width="24%" alt="正在下载">
  <img src="docs/screenshots/zh/bank-step.png" width="24%" alt="BigSoundBank 的唯一一步">
  <img src="docs/screenshots/zh/progress-dark.png" width="24%" alt="深色界面下的下载">
</p>

## 功能

- **读取列表。** 标题会成为类别。每个声音旁显示说明、作者、大小和许可。包含链接的文本和 Markdown 文件也可以使用。
- **登录 Freesound 和 BigSoundBank；** OpenGameArt 无需账户。在“设置 > 账户”中，你在网站自己的页面上登录。应用既不读取密码，也不读取会话：下载同样在内置浏览器中进行。
- **显示进度：** 百分比、已用时间、估计剩余时间、当前声音。
- **在后台工作**，并显示通知。中断的下载会续传，下次开始时会继续下载剩余部分。
- **保留来源信息。** `Credits.txt` 列出每个声音的作者、许可和来源，符合 CC BY 的要求。
- **按需打包 ZIP** 并打开分享窗口。
- **11 种语言：** 英语、德语、中文、印地语、西班牙语、法语、阿拉伯语、孟加拉语、葡萄牙语、俄语、乌尔都语。首次启动时应用会询问语言。
- **调试日志**为 .txt 文件：首次启动后 24 小时内开启，之后在每次启动后的第一分钟内开启。时长可调整直至始终记录，也可以立即开启。错误始终会被记录，并附上出错前的最后步骤。
- 提供**重置**全部输入和**退出**应用的按钮。

## 列表的格式

```html
<h1>短片音效</h1>
<h3>雨</h3>
<ul>
  <li><a href="https://freesound.org/people/USER/sounds/12345/">Rain on leaves</a>
      <small>细雨 · USER · 8.6 MB · CC0</small></li>
  <li><a href="https://bigsoundbank.com/s0123.html">Thunder</a></li>
  <li><a href="https://opengameart.org/content/example-page">猫头鹰叫声 (owls.zip)</a></li>
</ul>
```

只有链接是必需的。`<h1>` 是列表名称，链接上方最近的标题是它的类别，`<small>` 中的文字可省略：说明、作者、大小、许可。

OpenGameArt 的一个页面可能有多个文件。如果链接像上面那样写明其中一个，应用只下载该文件，否则下载全部。ZIP 文件按原样保存。

用应用内的按钮打开列表，或从其他应用把文件分享给 Sound Downloader。

## 应用如何对待这三个网站

- **Freesound：** 应用逐个打开声音页面并使用页面上的下载按钮，两个声音之间至少暂停两秒。Freesound 限制每个账户每天的下载次数
  （根据其 2026 年 12 月的[源代码](https://github.com/MTG/freesound)为 200 次）。达到上限后，应用会停止下载，把剩余声音保留在列表中，
  并告诉你何时可以继续。日期按 UTC 计算。
- **OpenGameArt：** 应用打开作品页面并下载其中的文件。它遵守网站要求的两次请求之间间隔 10 秒（[robots.txt](https://opengameart.org/robots.txt)），
  因此较长的列表需要一些时间。作者关于署名的说明会写入 `Credits.txt`。
- **BigSoundBank** 请求脚本不要逐个获取其音频文件（[ai.txt](https://bigsoundbank.com/ai.txt)），为大量声音提供
  “Download favorites”，并希望由真人开始下载。因此应用会在你的账户中为声音点上红心并打开页面。你在那里点按
  *Download*；应用接收 ZIP 文件，解压，然后移除它添加的红心。你自己的收藏会保留。该网站由一个人运营，依靠
  [捐助](https://bigsoundbank.com/donation.html)维持。

Google 不允许在应用内使用“Continue with Google”。登录 BigSoundBank 请使用电子邮箱和密码。

如果 ZIP 步骤失败，请在浏览器中下载收藏，然后在菜单中选择“读取 BigSoundBank ZIP”。应用会以同样方式整理文件。

## 文件保存位置

`Download/Sound Downloader/<列表>/<类别>/`，或你选择的文件夹。

## 须知

- 这些网站都可能随时更改页面。如果某个声音无法下载，旁边会显示原因；详情见调试日志。
- 4.0 版使用三个网站的仿制页面进行了测试：内置浏览器部分用 Chromium，其余在模拟环境和模拟器中。OpenGameArt 的页面根据该网站
  [公开的源代码](https://github.com/OpenGameArt)仿制。在真实网站上，目前仅确认了手机上从 Freesound 的下载。
- Google Play Protect 曾对本应用的第一个版本发出警告。从 2.0 版起，应用不再读取任何会话数据，这可能是当时的原因。是否仍会出现警告由
  Google 决定。
- Android 将此类后台工作限制为每天六小时。之后请再次开始以继续。
- 与 Freesound、BigSoundBank 和 OpenGameArt 无关联。每个声音适用其自身许可。

## 隐私

没有服务器，没有统计，没有广告。应用只与这三个网站通信。会话保留在内置浏览器中，应用不会读取。Android 备份已关闭。
调试日志不含密码、Cookie 或令牌，但包含声音的名称和地址。

## 构建

需要 JDK 17 或更高版本，以及带有 37.2 平台的 Android SDK。

```
./gradlew assembleGithubDebug
./gradlew testGithubDebugUnitTest
./gradlew connectedGithubDebugAndroidTest
```

最后一条命令需要已连接的设备或模拟器。它使用设备上的测试服务器，并在 `Download/Sound Downloader` 中保存小型测试文件。

浏览器测试需要无界面的 Chromium：在第二条命令后加上 `-Pchromium=<路径>`。

要生成签名版本，请把密钥库和 `signing.properties` 放入 `signing` 文件夹（键名 `github.storeFile`、`github.storePassword`、
`github.keyAlias`、`github.keyPassword`），然后运行 `./gradlew assembleGithubRelease`。该文件夹已从 Git 中排除。

## 许可

[Apache 许可证 2.0](LICENSE)。使用 AndroidX 和 Kotlin（Apache 许可证 2.0）以及 jsoup（MIT 许可证）。
