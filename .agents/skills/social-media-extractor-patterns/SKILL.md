---
name: social-media-extractor-patterns
description: >-
  Implementation guidelines for extracting, merging, and saving media from X (Twitter),
  Instagram, and Reddit on Android, including ACTION_SEND share sheet UX, WebView Cookie
  injection, Reddit audio/video muxing, and MediaStore gallery saving. Use this skill when
  implementing link parsing, media downloading, cookie login, or gallery storage.
---

# 多平台媒体解析、系统分享弹窗与相册存储实施规范

在编写 X (Twitter)、Instagram、Reddit 解析核心、系统分享弹窗或相册保存逻辑时，严格遵循以下工程模式。

## 1. URL 清洗与链接提取
从系统分享（`Intent.EXTRA_TEXT`）或剪贴板拿到的文本经常带有标题前缀或追踪参数（例如 `"看看这条推文 https://x.com/...?t=xxx&s=19"`）：
1. 先使用正则提取文本中的第一个 `https?://[^\s]+` URL。
2. 域名归一化：
   - **X / Twitter**：识别 `twitter.com`、`x.com`、`vxtwitter.com`、`fxtwitter.com`、`t.co`（短链需先跟随重定向）。
   - **Instagram**：识别 `instagram.com/p/`、`instagram.com/reel/`、`instagram.com/reels/`、`instagram.com/stories/`、`instagr.am`。
   - **Reddit**：识别 `reddit.com/r/.../comments/...`、`redd.it`、`v.redd.it`（短链跟随 301/302 拿到完整帖子地址）。

## 2. 三大平台解析与特殊媒体处理要点
- **X (Twitter)**：
  - 注意单条推文可能同时包含 **视频 + 图片**（混合媒体推文），数据结构应设计为 `List<MediaItem>`，允许用户在 UI 上全选或单选。
  - GIF 在 X 底层是无声循环 `.mp4`，保存时可保持高质量 `.mp4`（相册兼容性最好）或提供转 `.gif` 选项。
  - 遇到 NSFW / 年龄限制推文报错时，提示用户在设置页使用内置 WebView 登录 X 以注入本地 Cookie（关键字段：`auth_token`、`ct0`）。
- **Instagram**：
  - 轮播帖（Carousel）包含多张高清图与视频混排，支持勾选下载。
  - 未登录状态极易触发风控跳登录页，解析引擎需支持挂载用户本地通过内置 WebView 授权生成的 Netscape 格式 `cookies.txt`（仅存 `context.filesDir`，严禁外传）。
- **Reddit**：
  - Reddit 托管视频（`v.redd.it`）采用 DASH/HLS 音视频分离机制，直接下载 `DASH_1080.mp4` 会没有声音！
  - **必须处理音视频合并**：
    - 若使用 `youtubedl-android` (`yt-dlp` + `ffmpeg`)：开启 `ffmpeg` 插件，使用格式选择器 `bestvideo+bestaudio/best` 并指定 `--merge-output-format mp4`。
    - 若使用轻量直解：分别下载视频轨与音频轨（注意新版音频文件名可能是 `DASH_AUDIO_128.mp4` 或 `DASH_audio.mp4`），用 Android 原生 `MediaMuxer` 无损封装为单个 `.mp4` 后清理临时分片。

## 3. “姿势一”：系统分享透明半屏弹窗 (`ShareReceiverActivity`)
- 在 `AndroidManifest.xml` 中独立声明一个 `ShareReceiverActivity`：
  - 配置 `<intent-filter>` 接收 `android.intent.action.SEND` + `category.DEFAULT` + `mimeType="text/plain"`。
  - 使用透明、无标题栏、悬浮窗口主题（`windowIsTranslucent=true`，无生硬跳转动画），搭配 `excludeFromRecents="true"`，这样用户下载点完后按返回或点空白处立即回到原 X / INS 客户端，不会污染最近任务列表。
- 弹窗内部状态流：`解析中骨架屏` -> `媒体预览 + 清晰度/多图选择 + [立即下载] 主按钮` -> 点击下载后移交后台 `WorkManager` 并优雅收起弹窗（顶部通知栏展示实时进度）。

## 4. Android `MediaStore` 无权限相册直存（Android 10+）
- **不要申请已废弃或高敏感的全局存储权限**（Android 10 及以上向公共媒体目录写入自己的文件无需任何运行时存储权限；仅需 `POST_NOTIFICATIONS` 用于 Android 13+ 显示下载完成通知）。
- 写入流程：
  1. 使用 `ContentValues` 设置 `DISPLAY_NAME`（如 `X_用户名_推文ID_1.mp4`）、`MIME_TYPE` 以及 `RELATIVE_PATH`（视频放 `Environment.DIRECTORY_MOVIES + "/CleanDownloader/X"`，图片放 `Environment.DIRECTORY_PICTURES + "/CleanDownloader/X"`）。
  2. 设置 `IS_PENDING = 1`，通过 `ContentResolver.openOutputStream(uri)` 写入文件流。
  3. 写入完成后，将 `IS_PENDING` 更新为 `0`，系统相册即可瞬间识别展示，不会出现半截损坏文件。
