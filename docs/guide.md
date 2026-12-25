# 曲库和构建指南

[返回首页](../README.md)

## 选择曲库

点首页右上角的收音机。可以保留默认目录，也可以接入自己有权使用的录音。

- **手机文件夹**　选择存放歌曲的目录并授权。应用会递归扫描子目录，建议按「专辑名/歌名」整理。支持 MP3、FLAC、WAV、M4A、AAC、OGG、Opus 和 OGA，解码能力因设备而异。
- **个人 API**　填入能直接返回 JSON 的 HTTPS 地址。接口无需额外请求头，适合自用服务。应用也允许连接本机回环地址。
- **GitHub 目录**　「更换仓库」接受公开仓库主页或 `用户名/仓库名`。应用读取默认分支的文件树，以父目录为专辑名。暂不支持私有仓库、指定分支、子目录链接和登录验证。目录获取失败会保留原索引。

匹配依据是歌名与专辑。缺少专辑信息时，只有曲名唯一才能自动匹配。多个版本建议分目录保存。曲序为应用中的列表顺序，可能不同于原始唱片轨号。

「刷新目录」更新公开目录，「刷新音源」重新扫描手机文件夹或请求个人接口。「断开」会解除个人音源关联，保留手机上的原文件。「恢复默认仓库」会重新载入内置快照。

## 个人音乐库 API

客户端对填写的完整地址发起 GET。返回一个带非空 tracks 数组的 JSON 对象。title 和 url 必填，album、year 可选。相对路径按接口的最终 URL 解析。音频服务建议支持 HTTP Range，方便拖动进度。

```json
{
  "tracks": [
    {
      "title": "热河",
      "album": "1701",
      "year": 2014,
      "url": "/library/1701/track.flac"
    }
  ]
}
```

App 缓存接口地址和曲目 URL 到应用私有存储。仅缓存地址和目录，不主动离线下载歌曲。首次导入或主动刷新时更新个人曲库，播放时按需串流。接口地址和文件路径不会发给公共索引服务。

### 通过 USB 访问电脑上的音乐目录

电脑安装 Python 3.9+ 和 adb。手机开启 USB 调试并授权这台电脑。在项目目录里打开两个终端，分别运行下面的命令。

```sh
python3 tools/library_api.py "/你的李志音乐目录"
```

```sh
adb reverse tcp:8787 tcp:8787
```

如连接多台设备，在 adb 后加 `-s 设备序列号`。在 App 填入 `http://127.0.0.1:8787/tracks`。使用期间保持服务和 USB 连接。该服务只绑定电脑回环地址，没有登录验证，仅在自用设备上运行，建议只分享专门的音乐目录。使用完毕后按 Ctrl+C，再运行 `adb reverse --remove tcp:8787`。

## 构建与签名

`personal` 使用 R8 和资源压缩。要使用自己的签名，先将密钥库和签名配置放在工程外，在项目根目录的 `local.properties` 中设置 `bside.signingProperties` 指向签名配置文件。配置文件使用 `storeFile`、`storePassword`、`keyAlias`、`keyPassword` 和可选的 `storeType`（默认 PKCS12）。相对路径以签名配置文件所在目录为准。不要把签名文件和密码提交到 Git。

执行 `./gradlew :app:assemblePersonal` 后可在 `app/build/outputs/apk/personal/` 找到 APK。未配置签名时生成未签名包。调试证书、自签证书和发布证书各自独立，签名不同的安装包无法直接覆盖。

## 字体

仓库已经包含可用字体，正常构建不需要额外处理。重新生成时准备 Google Fonts 提供的 Noto Serif SC 和 Ma Shan Zheng，安装 HarfBuzz 后执行以下命令。

```sh
python3 tools/subset_fonts.py 'NotoSerifSC[wght].ttf' MaShanZheng-Regular.ttf
./gradlew :app:testDebugUnitTest
```

宋体保留完整字符集和可变字重。歌词用 400，正文和控件用 500，歌名用 700。跟唱时只改变颜色，保持每行歌词的字号和字重一致。手写字体只用于固定题字、印章和装饰。
