# AGENTS.md — Android 无广告多平台媒体下载器项目规范

本文件是当前项目（`Android-twitter-download`）的全局 AI 协作与开发准则，对整个仓库及所有子目录生效。

## 1. 项目定位与核心红线
- **产品目标**：一款运行在 Android 手机上的无广告、极致轻量（约 4~8MB）、高颜值媒体下载工具 **Twitter Download**，支持 **X (Twitter)**、**Instagram**、**Reddit** 的视频、GIF、单图与多图画廊下载。
- **核心交互（双入口必做）**：
  1. **姿势一（系统分享半屏弹窗）**：注册 `Intent.ACTION_SEND` (`text/plain`)，使用透明背景 Activity + `ModalBottomSheet` 实现。用户在 X / INS / Reddit 点击“分享”选择本应用时，在原应用上方滑出轻量解析与下载卡片，无需打断浏览流。
  2. **姿势二（主应用内粘贴与管理）**：主 Activity 支持自动读取/一键粘贴剪贴板链接、多图勾选与清晰度选择、下载进度与历史画廊查看、本地 Cookie 登录管理。
- **隐私与纯净红线**：
  - **零广告、零第三方统计/追踪 SDK**。
  - **账号安全**：用于突破 X (NSFW/受限推文) 和 Instagram 登录墙的账号 Cookie 仅通过本地内置 `WebView` (`CookieManager`) 获取，并使用加密存储保存在用户手机本地，严禁上传至任何外部服务器。

## 2. 技术栈与架构约定
- **开发语言与 UI**：`Kotlin` + `Jetpack Compose` (Material 3 + 自定义主题，严格遵循 `docs/ui-references/DESIGN_SYSTEM.md` 中提炼自开源项目 `ybblab/Jiumi` (`Apache-2.0`) 的视觉体系：冷调中性灰分层画布、石墨黑主按钮、5 级克制字号阶梯、32dp 浅灰图标砖与 0.5dp 缩进分割线、以及 AGSL 液态玻璃悬浮胶囊底栏)。
  - **目标 SDK**：
  - `minSdk = 26` (Android 8.0，兼顾现代 API 与常见机型)
  - `compileSdk = 36` / `targetSdk = 35` (适配本机已安装的 `android-36` SDK 与 Android 15 行为规范)
- **推荐架构**：单模块清晰分层（`ui` / `domain` / `data`），采用 `ViewModel` + `StateFlow` 单向数据流（UDF），解析器抽象为可插拔 `MediaExtractor` 接口。
- **核心能力组件选型（极致轻量纯原生路线）**：
  - **网络与图片加载**：`OkHttp` + `Coil`（支持视频帧与封面预览）。
  - **本地数据库**：`Room`（记录下载历史、原帖链接、作者与本地媒体 URI）+ `DataStore`（用户偏好设置）。
  - **媒体解析与音视频处理**：纯 Kotlin 原生轻量接口解析（X 公开接口 + 本地 Cookie、Instagram 原生提取 + 本地 Cookie、Reddit `.json` 直解），配合 Android 原生硬件级 `MediaMuxer` 实现 **Reddit 音视频分离流零体积开销无损合并**（安装包保持在 ~4-8MB，秒级弹窗响应）。
  - **后台任务与存储**：使用 `WorkManager` / 前台通知保障后台下载不被系统杀掉；使用 Android `MediaStore` API 将图片/视频按平台分类写入系统公共相册（`Movies/TwitterDownload/<Platform>`、`Pictures/TwitterDownload/<Platform>`），**不申请宽泛的 `MANAGE_EXTERNAL_STORAGE` 权限**。

## 3. 目录与文档规范
- `PROJECT_PLAN.md`：项目整体筹备、环境清单与阶段路线图。
- `docs/ui-references/`：存放用户提供的参考 UI 截图、录屏或设计说明。写 UI 代码前必须先检查并对照该目录下的视觉稿。
- `.agents/skills/`：存放本项目专用的本地 Agent Skills（按需激活的操作手册，如平台解析与存储规范、真机构建调试流程）。
- `app/`：Android Studio 标准工程模块目录（待环境就绪后初始化）。

## 4. 代码与协作风格
- **沟通语言**：始终使用简体中文与用户沟通；代码注释关键逻辑使用中文或清晰英文。
- **渐进式交付**：每完成一个阶段（如 UI 骨架、单个平台解析、分享弹窗），确保 Gradle 构建通过（`.\gradlew.bat assembleDebug`），并给出真机验证指引。
- **网络代理友好**：考虑到目标平台（X / INS / Reddit）的网络特性，所有 `OkHttpClient` 与内置解析器需默认兼容系统 VPN / 系统代理环境，并妥善处理超时与错误提示（区分“网络不可达”、“需登录 Cookie”、“链接不包含媒体”三类错误）。

## 5. Git 版本控制约定
- **分工红线**：**本地 `git commit` 由 Agent 负责，`git push` 由用户自己执行**；Agent 在任何情况下都**不得**执行 `git push`（包括 `git push --force`、推送分支或标签、配置 remote 后推送等）。
- **提交时机与粒度**：以**用户交办的「一次任务（一个活）」为提交单位**，而非每改完一处内部改动就立刻提交。任务体量较大时，可在该任务内拆成多个逻辑清晰的 commit；任务较小（如只改一个文件、一处样式）时，整个任务一个 commit 收尾即可。同一任务中若夹杂与本次无关的顺手改动，不要混进同一个提交。
- **提交前检查**：核对 `git status` / `git diff --cached`，确认构建产物、`.gradle/`、`.kotlin/`、`.idea/`、`local.properties`、keystore 等敏感或本机专属文件被 `.gitignore` 排除；确认无真实账号 Cookie、Token、签名密钥等敏感信息入库。
- **提交信息风格**：使用中文 +  Conventional Commits 类型前缀（`feat:` / `fix:` / `docs:` / `chore:` 等），正文说明改动要点；界面文案保持纯中文。
- **收尾汇报**：commit 完成后向用户汇报 commit 号与改动摘要，并提示可由用户自行推送。
