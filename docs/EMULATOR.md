# 模拟器 / AVD

下表是原始开发机（macOS arm64，2026-12-24）的实测环境。AVD 与 system image 不在仓库中，
新电脑按下文「在新电脑上创建 AVD」自建。

| 项目 | 值 |
|---|---|
| AVD 名 | `mwi_api35` |
| 系统镜像 | `system-images;android-35;google_apis;arm64-v8a`（Android 15 / API 35） |
| 设备 | pixel_6，1080x2400，420dpi，4 核，4GB RAM，`hw.keyboard=yes` |
| emulator | `$ANDROID_HOME/emulator/emulator` 37.3.10（原始开发机 `/Users/lz/Desktop/lgz/android-sdk/emulator/emulator`） |
| adb | `$ANDROID_HOME/platform-tools/adb` 37.0.3（原始开发机 `/Users/lz/Desktop/lgz/android-sdk/platform-tools/adb`） |
| serial | `emulator-5554` |
| AVD 文件 | 原始开发机 `/Users/lz/Desktop/lgz/avd/mwi_api35.avd` + `mwi_api35.ini`（`ANDROID_AVD_HOME`） |
| 系统 WebView | `com.google.android.webview` 124.0.6367.219（镜像自带且已启用，系统当前 WebView） |
| 启动日志 | `${TMPDIR:-/tmp}/mwi-build/logs/emulator-mwi_api35.log`（`MWI_EMU_LOG_DIR` 可覆盖） |

## 在新电脑上创建 AVD

AVD 不是仓库文件，需要在本机创建。最小示例（Apple Silicon，API 35）：

```bash
source tools/android-env.sh
sdkmanager "platform-tools" "platforms;android-35" "build-tools;35.0.0" "emulator" \
  "system-images;android-35;google_apis;arm64-v8a"
echo no | avdmanager create avd -n mwi_api35 \
  -k "system-images;android-35;google_apis;arm64-v8a" -d pixel_6
```

- 其他主机架构请改用匹配的 system image（`sdkmanager --list` 可查）；`MWI_AVD` 可覆盖 AVD 名。
- 原 AVD 还设为 1080x2400、420dpi、4 核、4GB RAM、`hw.keyboard=yes`，可在
  `${ANDROID_AVD_HOME:-$HOME/.android/avd}/mwi_api35.avd/config.ini` 中调整。
- `ANDROID_AVD_HOME` 可指定 AVD 存放位置。

## 使用

```bash
cd mwi-webview
source tools/android-env.sh      # ANDROID_HOME、ANDROID_AVD_HOME、PATH 等
tools/emulator.sh start          # nohup headless（-no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect）
tools/emulator.sh boot           # 等 sys.boot_completed=1，并关动画 / stay_on
tools/emulator.sh status
tools/emulator.sh stop           # adb -s emulator-5554 emu kill
tools/emulator.sh logcat         # adb logcat -v time
```

或手动：

```bash
TMP_BASE="${TMPDIR:-/tmp}/mwi-build"
HOME="$TMP_BASE/home" TMPDIR="$TMP_BASE/logs/tmp" \
  $ANDROID_HOME/emulator/emulator -avd mwi_api35 -no-window -no-audio -no-boot-anim \
  -no-snapshot -gpu swiftshader_indirect
adb -s emulator-5554 wait-for-device
adb -s emulator-5554 shell getprop sys.boot_completed   # 1
```

**坑：** 原始测试机器的沙箱里真实 `$HOME`（`/Users/lz`）不可写，emulator 会因
`~/Library/Caches/TemporaryItems/avd/running/...` 创建失败而 FATAL 退出；adb 也可能报
`Cannot mkdir '/Users/lz/.android'`。`tools/emulator.sh` 已把 emulator 进程的 `HOME` 指到
`${TMPDIR:-/tmp}/mwi-build/home`、`TMPDIR` 指到 `${TMPDIR:-/tmp}/mwi-build/logs/tmp`。手动 adb 时把
`HOME` 指到可写目录（如 `${TMPDIR:-/tmp}/qa-home`），或 source 环境后复用已有 server。

## 安装与启动 App

```bash
source tools/android-env.sh
adb -s emulator-5554 install -r dist/mwi-shell-1.2.1-debug.apk
adb -s emulator-5554 shell am start -n com.lgz.mwishell/.MainActivity
adb -s emulator-5554 exec-out screencap -p > "${TMPDIR:-/tmp}/mwi-build/shot.png"
adb -s emulator-5554 logcat -d -s AndroidRuntime:E chromium:* | tail
```

首次启动会弹 POST_NOTIFICATIONS 授权；点允许后可见加载层
「正在从来源站点获取脚本（仅首次需要）」。

## WebView DevTools（debug 构建）

debug 构建里 runtime 调用了 `WebView.setWebContentsDebuggingEnabled(true)`。取证：

```bash
pid=$(adb -s emulator-5554 shell pidof com.lgz.mwishell | tr -d '\r')
adb -s emulator-5554 forward tcp:9222 localabstract:webview_devtools_remote_$pid
curl -s http://127.0.0.1:9222/json/version
curl -s http://127.0.0.1:9222/json/list
```

用 WebSocket 连 `webSocketDebuggerUrl`，发 CDP `Runtime.evaluate`（示例脚本曾放
`/private/tmp/mwi-build/cdp-probe.mjs`）。实测（13:18）返回：
url `https://www.milkywayidle.com/`（站点重定向后）、title
`Milky Way Idle - Free Idle MMO Game - Gather, Craft, Battle, Trade, and Cows!`、
`document.readyState=interactive`、`visibilityState=visible`、
`typeof window.__mwiShellHost === 'object'`，说明 WebView 已真正打开页面且 JS bridge 已注册。

## 已测记录

- `sys.boot_completed=1`，`ro.build.version.release=15`，`ro.product.cpu.abi=arm64-v8a`，`wm size=1080x2400`。
- `dumpsys webviewupdate`: Current WebView package `(com.google.android.webview, 124.0.6367.219)`，
  Valid package ... targetSdkVersion 34。
- debug APK 安装成功，MainActivity 启动成功（pid 3079），截图显示首次加载层。
- CDP `/json/version`：Android-Package `com.lgz.mwishell`，Browser `Chrome/124.0.6367.219`；
  `/json/list` 里有 type=page 的条目。
