---
name: android-build-and-adb
description: >-
  Build, install, and debug the Android app on Windows using Gradle Wrapper and ADB.
  Use this skill whenever compiling the APK, checking Android SDK/JDK setup, deploying
  to a connected physical phone, testing ACTION_SEND share intents via adb, or inspecting logcat crashes.
---

# Android 构建、安装与真机 ADB 调试指南 (Windows)

在 Windows 环境下编译、安装或调试本项目时，请遵循以下步骤。

## 1. 环境探测（当前机器已确认路径）
本机 Android 开发工具安装在 `D:\app\` 下，构建与调试时直接使用以下确定路径：
- **JDK 17（命令行默认 & Gradle 稳健兼容）**：`D:\app\jdk-17`（Android Studio 内置 JBR 25 位于 `D:\app\AndroidStudio\jbr`）
- **Android SDK**：`D:\app\Android\Sdk`（已安装 `android-36`、`build-tools 36.1.0`）
- **ADB 工具路径**：`D:\app\Android\Sdk\platform-tools\adb.exe`

在 PowerShell 中注入环境变量并构建：
```powershell
$env:JAVA_HOME = "D:\app\jdk-17"
$env:ANDROID_HOME = "D:\app\Android\Sdk"
.\gradlew.bat assembleDebug
```

## 2. 真机连接与一键安装
1. 检查已连接手机：
   ```powershell
   & "D:\app\Android\Sdk\platform-tools\adb.exe" devices -l
   ```
   - 若列表为空：提醒用户检查手机“开发者选项 -> USB 调试”及数据线模式。
   - 若显示 `unauthorized`：提醒用户看一眼手机屏幕，勾选“始终允许使用这台计算机进行调试”并点确定。
2. 编译并直接安装 Debug 包到手机：
   ```powershell
   .\gradlew.bat installDebug
   ```

## 3. 快速测试“姿势一（系统分享半屏弹窗）”
无需每次手动打开推特客户端，可直接通过 `adb` 模拟向本应用发送系统分享 `ACTION_SEND` Intent：
```powershell
# 将 <applicationId> 替换为实际包名，测试推文/INS/Reddit 链接唤起半屏卡片
adb shell am start -a android.intent.action.SEND -t "text/plain" --es android.intent.extra.TEXT "https://x.com/example/status/1234567890" <applicationId>/.ui.share.ShareReceiverActivity
```

## 4. 查看崩溃与解析日志
只过滤当前应用进程或关键 Tag 的日志，避免刷屏：
```powershell
adb logcat -v time -s "MediaExtractor:*" "DownloadWorker:*" "AndroidRuntime:E"
```
