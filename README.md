# Busic

Busic 是一款 Android 本地音乐播放器。它通过 Android 媒体库读取设备上的音乐，提供文件夹浏览、逐字歌词和端侧实时人声分轨。

## 界面截图

<table>
  <tr>
    <th>首页</th>
    <th>本地曲库</th>
    <th>全屏播放</th>
    <th>人声分轨</th>
  </tr>
  <tr>
    <td><img src="docs/screenshots/home.png" alt="Busic 首页的本地音乐入口和迷你播放器" width="176"></td>
    <td><img src="docs/screenshots/library.png" alt="Busic 本地曲库的歌曲列表" width="176"></td>
    <td><img src="docs/screenshots/now-playing.png" alt="Busic 展示专辑封面和播放队列入口的全屏播放页" width="176"></td>
    <td><img src="docs/screenshots/stem-mixer.png" alt="Busic 播放页的人声与伴奏分轨面板" width="176"></td>
  </tr>
</table>

## 功能

- **本地曲库**　通过 MediaStore 扫描设备上的音频，按歌曲、专辑和文件夹浏览。支持 FLAC、WAV、MP3、M4A 等常见格式，以及收藏、自建歌单和最近播放。
- **歌词**　支持内嵌歌词和 LRC、TTML、YRC 等本地歌词格式。曲目有逐字时间轴时，可在播放页逐字显示。
- **实时分轨**　使用内置的 Breeze 模型在设备上分离人声和伴奏，播放时可在原声、纯人声和纯伴奏之间调节。
- **播放管理**　保存上次的曲目、队列和进度，支持后台播放、定时关闭和 Android 系统媒体控件。

在线音源作为补充，支持添加音频直链或歌单地址。

## 开始使用

需要 Android 14 或更高版本。安装后，在「本地音乐」授予「音乐与音频」权限，即可查看系统媒体库中的音频。添加歌曲后，可在本地曲库手动重新扫描。

## 从源码构建

使用 Android Studio 打开项目，准备 JDK 21 和 Android SDK 37.2。项目使用 Kotlin、Jetpack Compose、Miuix、Media3 和 ONNX Runtime。

在项目根目录运行以下命令构建 Debug APK。

```bash
./gradlew :app:assembleDebug
```

Windows PowerShell 使用 `./gradlew.bat :app:assembleDebug`。APK 位于 `app/build/outputs/apk/debug/app-debug.apk`。默认构建 `arm64-v8a`，为 x86_64 模拟器构建时可加上 `-PincludeX86_64=true`。

## 致谢

- 网易云音乐 API 备份 + 增强。[NeteaseCloudMusicApiEnhanced](https://github.com/neteasecloudmusicapienhanced/api-enhanced)
- 用于构建应用界面的 Compose 组件库。[Miuix](https://github.com/compose-miuix-ui/miuix)

## 免责声明

本项目仅供个人学习与研究使用，禁止用于商业及非法用途。部分功能依赖第三方 API，使用者须自行确保其使用符合相关法律法规及服务协议。对于因使用本项目而产生的任何直接或间接后果，作者不承担任何责任。
