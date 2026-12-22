<div align="center">

# Twitter Download

纯净零广告、极致轻量（安装包仅 **~1.65 MB**）的 Android 多平台媒体下载工具。  
支持 **X (Twitter)**、**Instagram**、**Threads (脆)**、**Reddit** 的高清视频、动图与多图原画直存系统相册。

<sub>Android 8.0 (API 26) 及以上 · 纯原生 Kotlin & Jetpack Compose · 免登录直解 · <a href="LICENSE">Apache-2.0</a></sub>

</div>

---

## 核心特性

| 特性 | 说明 |
| :--- | :--- |
| **彻底纯净 & 极致袖珍** | 零广告、零追踪统计 SDK、零后台常驻进程；开启 R8 优化后正式安装包仅 **1.65 MB**。 |
| **双下载姿势** | **姿势一（系统分享半屏弹窗）**：在 X / INS / Threads / Reddit 官方客户端点击「系统分享 › Twitter Download」，原应用上方直接滑出轻量半屏卡片（亦可在设置中开启「一键静默最高画质下载」），不打断浏览流。<br>**姿势二（应用内粘贴与画廊）**：打开主应用自动检测剪贴板链接，支持多分辨率选择、多图自由勾选与本地画廊分类查看。 |
| **四大平台免登录直解** | • **X (Twitter)**：多通道免登录提取，支持多码率 MP4 视频、GIF 循环动图、4K 原图混合推文及 `t.co` 短链。<br>• **Reddit**：免登录直解 `.json` 与 `DASHPlaylist.mpd`，内置 Android 原生硬件级 **`MediaMuxer` 音视频分离流零损耗自动合成有声 MP4**，并支持多图画廊帖子。<br>• **Threads (脆)**：免登录提取 `threads.com` / `threads.net` 串文高清视频、单图与多图混合轮播。<br>• **Instagram**：支持公开 Reels 短视频、单图与轮播帖提取。 |
| **相册双向无感同步** | 采用现代 Android `MediaStore` API 按平台分目录直存系统相册（`Movies/TwitterDownload/<平台>`、`Pictures/TwitterDownload/<平台>`），**不申请宽泛的全局存储权限**。在系统相册中删除文件后，应用画廊会自动同步清理失效记录；亦支持在应用内一键连同相册原文件删除。 |
| **本地可选凭据（100% 本机沙盒）** | 日常公开内容默认免登录直下；针对极少数仅关注可见的私密锁推或强制登录墙，提供可选的内置 `WebView` 本地登录，Cookie 仅保存在用户手机本地应用沙盒，严禁上传任何外部服务器。 |

---

## UI 视觉体系与设计参考

本项目的界面视觉语言、色彩分层与核心交互动效深度参考并致敬了优秀的开源项目 **[揪咪 Jiumi (`ybblab/Jiumi`)](https://github.com/ybblab/Jiumi)**（`Apache-2.0`）：

- **安静的冷调中性灰分层 & 纯黑 OLED 深色模式**：浅色模式采用 `#F0F0F3` 冷灰画布搭配 `#FBFBFC` 柔白无阴影扁平卡片，深色模式采用 `#000000` 纯黑背景融于屏幕边框；主操作按钮统一采用高对比度的**石墨深黑（深色模式下为柔白）**，色彩仅克制地用于表达真实状态。
- **AGSL 液态玻璃悬浮胶囊底栏 (`LiquidGlass` + `GlassTabScaffold`)**：在 Android 13+ 上基于 `RuntimeShader` 实现胶囊边缘透镜折射与轻磨砂增艳效果，配合水滴拉伸双刚度物理弹簧滑块与细腻触觉反馈。
- **克制的 5 级字号阶梯与苹果风分段滑块 (`SegmentedControl`)**：全局严格限制 5 级字号并启用 `tnum` 等宽数字特性，详情规范见 [`docs/ui-references/DESIGN_SYSTEM.md`](docs/ui-references/DESIGN_SYSTEM.md)。

---

## 技术栈与工程结构

- **语言与界面**：`Kotlin` + `Jetpack Compose` (Material 3 自定义主题，内置 `1.5px` 极简矢量图标，零冗余图标库体积)
- **网络与图片**：`OkHttp 4`（默认兼容系统 VPN / 代理通道）+ `Coil`
- **音视频合成**：Android 原生硬件级 `MediaExtractor` + `MediaMuxer`
- **本地存储**：`Jetpack DataStore` + Android `MediaStore`

```text
Android-twitter-download/
├── app/src/main/java/com/clean/twitterdownload/
│   ├── data/
│   │   ├── extractor/      # X / Instagram / Threads / Reddit 纯原生免登录解析引擎
│   │   ├── download/       # MediaStore 相册直存、Reddit MediaMuxer 音画合流与后台通知中心
│   │   └── local/          # DataStore 偏好设置、历史持久化与相册存活状态巡检
│   ├── domain/model/       # 跨层领域模型与 URL 平台检测器
│   └── ui/
│       ├── components/     # AGSL 液态玻璃悬浮底栏、分段滑块、扁平分组卡片组件
│       ├── home/           # 下载首页（剪贴板识别、封面预览、清晰度/多图勾选、任务队列）
│       ├── gallery/        # 本地画廊页（按平台分段筛选、系统播放器直开、双向同步删除）
│       ├── share/          # 姿势一：系统分享 ACTION_SEND 透明半屏弹窗 Activity
│       ├── settings/       # 设置页与可选本地 WebView Cookie 授权页
│       └── theme/          # 冷灰/纯黑配色方案、5 级排版阶梯与圆角几何规范
├── docs/ui-references/     # UI 视觉系统设计规范文档
├── AGENTS.md               # AI 协作与工程规范准则
└── PROJECT_PLAN.md         # 项目阶段规划文档
```

---

## 本地构建指南

1. 准备 **JDK 17+** 与 **Android SDK (API 36)**。
2. 克隆仓库并在项目根目录确认 `local.properties` 指向你的本机 SDK 路径（例如 `sdk.dir=D\:\\app\\Android\\Sdk`）。
3. 执行构建命令：

```powershell
# 编译 Debug 调试包
.\gradlew.bat assembleDebug

# 编译开启 R8 极致压缩的正式版安装包 (~1.65 MB)
.\gradlew.bat assembleRelease
```

构建产物位于 `app/build/outputs/apk/release/app-release.apk`。

---

## 开源协议与致谢 (License & Acknowledgements)

本项目基于 **[Apache License 2.0](LICENSE)** 开源协议发布。

### 开源致谢
- **[ybblab/Jiumi (揪咪)](https://github.com/ybblab/Jiumi)** (`Apache-2.0`)：本项目中的中性灰/纯黑色彩 Token、5 级排版阶梯、AGSL 液态玻璃折射着色器（`LiquidGlass`）、悬浮胶囊底栏与分段滑块等 UI 基础组件均移植并改编自 Jiumi 开源仓库，特此向原作者 **ybblab** 致以诚挚感谢。
- **[Android Jetpack](https://developer.android.com/jetpack)**、**[OkHttp](https://square.github.io/okhttp/)** 与 **[Coil](https://coil-kt.github.io/coil/)** (`Apache-2.0`)：提供稳定轻量的现代 Android 原生底层支持。

> **免责声明**：本工具仅供个人学习交流以及保存用户拥有合法访问权限的公开网络媒体内容，请尊重原创作者版权并遵守各平台服务条款。所有网络请求与可选登录凭据均仅在用户手机本地直接与目标平台通信，本应用不设任何中间服务器，亦不收集任何用户数据。
