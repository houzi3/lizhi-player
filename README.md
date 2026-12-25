<h1 align="center">南京李志</h1>

<p align="center">一台听李志的 Android 唱机</p>

<p align="center">
  <a href="https://github.com/houzi3/lizhi-player/releases/latest">下载 APK</a> ·
  <a href="https://github.com/houzi3/lizhi-player/releases/download/v1.3.5/NanjingLizhi-preview.mp4">看 22 秒演示</a> ·
  <a href="docs/guide.md">接入自己的曲库</a>
</p>

<p align="center">
  <img src="docs/images/home.webp" alt="南京长江大桥和唱片架" width="31%">
  <img src="docs/images/player.webp" alt="旋转的黑胶唱片与播放控制" width="31%">
  <img src="docs/images/lyrics.webp" alt="逐句高亮的同步歌词，图中为演示文字" width="31%">
</p>

从南京长江大桥翻到郑州的站台，点一张唱片，听完一整张专辑。

这是一个非官方的个人项目。支持 **Android 8.0 及以上**，无需注册。安装包带有 24 组、304 条曲目索引和专辑封面，不含歌曲录音。请只播放你有权使用的音乐。上面的截图和录屏使用静音测试文件，歌词是自拟的演示文字。

## 从第一首歌开始

到 [Releases](https://github.com/houzi3/lizhi-player/releases) 下载以 `.apk` 结尾的文件。安装后打开歌本，可以按歌名、专辑搜索，也可以点首页右上角的收音机，选择本地文件夹或连接自己的音乐库。

| 想做什么 | 在哪里操作 |
| --- | --- |
| 收藏歌曲 | 点歌名旁的心形，红心会出现在「喜欢」里 |
| 打开唱机 | 点底部正在播放的曲名，再点唱片暂停或继续 |
| 查看歌词 | 在唱片上向左滑，或点「歌词」印章。右滑回到唱片 |
| 跳到某一句 | 点歌词跳转。手动翻看后，停稳 3.5 秒会回到当前句 |
| 补上不同版本的歌词 | 在歌词页导入 UTF-8 编码的带时间戳的 `.lrc` 文件 |
| 切换播放顺序 | 点唱机右上角的票根查看队列，下方可选随机、单曲或列表循环 |
| 锁屏后听歌 | 通过系统媒体通知暂停、继续或切歌 |

首页有八张插画。左右滑动可以翻页，按住画面可以停留。

<p align="center">
  <img src="app/src/main/res/drawable-nodpi/platform.webp" alt="郑州站台" width="48%">
  <img src="app/src/main/res/drawable-nodpi/last_bus.webp" alt="雨夜末班车" width="48%"><br>
  <img src="app/src/main/res/drawable-nodpi/ferry.webp" alt="下关晨渡" width="48%">
  <img src="app/src/main/res/drawable-nodpi/snow.webp" alt="雪落鸡鸣寺" width="48%">
</p>

<details>
<summary>看更多手机截图</summary>

<p align="center">
  <img src="docs/images/station.webp" alt="郑州站台与歌本" width="31%">
  <img src="docs/images/night.webp" alt="雨夜末班车与唱片架" width="31%">
  <img src="docs/images/queue.webp" alt="播放队列" width="31%">
</p>

</details>

## 接上车机

**普通蓝牙**　歌曲、歌手、专辑和封面会交给 Android 媒体会话。能否显示图片取决于手机和接收端对蓝牙封面的支持。需要逐句歌词时，在收音机菜单打开「蓝牙歌词」。开启后，当前歌词会附在歌手名后，手机系统媒体控件也可能同步显示。只在切歌时读取信息的车机可能仍然看不到逐句更新。此选项默认关闭。

**Android Auto**　可从车载媒体浏览器进入「唱片」或「喜欢」。应用提供封面和播放控制，投屏时保留正常的歌手信息。通过 APK 安装的应用能否出现在启动器中，取决于 Android Auto 的安装来源和设备设置。行车前完成设置。

## 数据与隐私

- 曲库可以来自手机文件夹、个人 HTTPS 接口或公开 GitHub 目录。默认目录会在缓存超过 24 小时后尝试更新，播放时按需读取音频。匹配到的个人曲库版本优先。详见[曲库指南](docs/guide.md)。
- 打开歌词页或启用蓝牙歌词并在蓝牙设备上播放时，应用先查本地缓存，缺少歌词才将歌手和曲名发给 [LRCLIB](https://lrclib.net/)。优先匹配同一张专辑。手动导入会覆盖匹配结果，现场版时间轴不同可以自行更换。
- 收藏、最近听过的 50 首歌、音源配置和歌词缓存留在本机。外部应用可以通过只读封面接口获取内置专辑图和默认图，不能用这个接口读取用户文件。

## 从源码构建

使用 JDK 17、Android SDK 36 和仓库中的 Gradle Wrapper。

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
python3 -B tools/test_library_api.py
```

调试包在 `app/build/outputs/apk/debug/app-debug.apk`。连接测试设备后，可执行 `./gradlew :app:connectedDebugAndroidTest` 验证媒体浏览、封面读取和蓝牙歌词元数据。自行签名及字体构建见[开发说明](docs/guide.md#构建与签名)。

## 致谢

曲库组织和歌词匹配参考 [mygo-lizhi](https://github.com/djyde/mygo-lizhi)。[曲目信息和封面来源](https://github.com/nj-lizhi/song/tree/df082c18bfd2169bbc5ea52deed0193d67c91eba/audio)及相关作品权利归各自权利人所有。专辑年份参考 [MusicBrainz](https://musicbrainz.org/artist/e54bc357-19aa-4e1f-9795-3346e486d5db) 和[现场专辑列表](https://en.wikipedia.org/wiki/Li_Zhi_(singer)#Live_albums)。

应用使用 Kotlin、Jetpack Compose 和 Media3。界面内置 [Noto Serif SC](app/src/main/assets/licenses/NotoSerifSC-OFL.txt) 完整字符集，手写题字使用 [Ma Shan Zheng](app/src/main/assets/licenses/MaShanZheng-OFL.txt) 字形子集。
