# 构建与工具链（builder）

原始开发机为 macOS arm64，工具链不在源码目录（`/Users/lz/Desktop/lgz/`）。本文记录当时本机的
路径与命令；新电脑所需的环境、克隆后的验证步骤见 [CONTINUE.md](CONTINUE.md)。

## 路径

下表是原始开发机（当时本机）的路径；其他电脑把这些位置换成本机的工具链路径。

| 东西 | 原始开发机路径 |
|---|---|
| JDK | `/Users/lz/Library/Java/JavaVirtualMachines/corretto-21.0.12/Contents/Home`（Corretto 21，编译 Java 17） |
| Android SDK (`ANDROID_HOME`) | `/Users/lz/Desktop/lgz/android-sdk` |
| cmdline-tools | `.../android-sdk/cmdline-tools/latest`（sdkmanager / avdmanager） |
| platform-tools (adb) | `.../android-sdk/platform-tools/adb` |
| platforms | `.../android-sdk/platforms/android-35` |
| build-tools | `.../android-sdk/build-tools/35.0.0`（apksigner / aapt2 / zipalign） |
| emulator | `.../android-sdk/emulator/emulator`（37.3.10） |
| system image | `.../android-sdk/system-images/android-35/google_apis/arm64-v8a` |
| Gradle 8.9 | `/Users/lz/Desktop/lgz/gradle-8.9`（也可以直接用仓库的 wrapper） |
| Gradle 缓存 (`GRADLE_USER_HOME`) | `/Users/lz/Desktop/lgz/gradle-home` |
| AVD (`ANDROID_AVD_HOME`) | `/Users/lz/Desktop/lgz/avd`，名字 `mwi_api35` |
| Android 用户目录 | `/Users/lz/Desktop/lgz/android-user-home` |
| 临时日志 | `${TMPDIR:-/tmp}/mwi-build/logs/`（`MWI_EMU_LOG_DIR` 可覆盖） |

`tools/android-env.sh` 优先保留调用者已设置的 `JAVA_HOME`、`ANDROID_HOME` / `ANDROID_SDK_ROOT`、
`GRADLE_USER_HOME`、`ANDROID_AVD_HOME` 等；上表的原始开发机路径仅在目录确实存在时作为 fallback。
**每次构建前先 source**（`tools/build.sh` 会自动 source）：

```bash
cd mwi-webview
source tools/android-env.sh
```

## 构建（推荐直接跑脚本，脚本会 source 环境）

`dist/` 是本地构建输出目录，已 gitignore、不入库；`dist/mwi-shell-*.apk`、`dist/SHA256SUMS` 等都是
本地产物，克隆仓库后不存在，APK 需用下面的命令重新构建。

```bash
tools/build.sh release   # 需先恢复签名材料；./gradlew assembleRelease -> dist/mwi-shell-1.5.1.apk（已签名 + apksigner verify + sha256）
tools/build.sh debug     # -> dist/mwi-shell-1.5.1-debug.apk（有签名材料时与 release 同签名，没有时用 Android 默认 debug key；setWebContentsDebuggingEnabled）
tools/build.sh test      # testDebugUnitTest（JUnit4）+ node --test app/src/test/js/*.test.mjs
tools/build.sh clean
tools/verify.sh          # 校验 dist 中各 APK 的签名、zipalign、包信息，并打印 sha256（证书按 release 指纹比对）
```

等价的直接命令（必须先 source 环境）：

```bash
source tools/android-env.sh
./gradlew --console=plain --no-daemon assembleRelease
./gradlew --console=plain --no-daemon assembleDebug
./gradlew --console=plain --no-daemon testDebugUnitTest
```

- AGP 8.7.3 + Gradle 8.9（wrapper `distributionUrl` 指向
  `https://mirrors.cloud.tencent.com/gradle/gradle-8.9-bin.zip`；原始开发机访问官方源很慢，
  因此用镜像 URL 生成）。
- `local.properties` 在原始开发机写 `sdk.dir=/Users/lz/Desktop/lgz/android-sdk`（本机；不入库）。
  新电脑不需要提交它：可以依赖 `tools/android-env.sh` 导出的 `ANDROID_HOME`，或在本机创建
  `local.properties` 指向自己的 SDK。
- 若遇到 build-cache 的 RClass output 错误（并发构建时偶发），加 `--no-build-cache`；
  `tools/build.sh test` 已带。
- `minifyEnabled false`、`shrinkResources false`：不混淆 `@JavascriptInterface` / engine 类。
  `app/proguard-rules.pro` 预置了 keep 规则，将来开启 R8 也不会剥离桥方法。
- 依赖（版本集中在 `gradle/libs.versions.toml`）：appcompat 1.7.0、material 1.12.0、webkit 1.12.1、
  okhttp 4.12.0；test junit 4.13.2。
- `buildFeatures.buildConfig true`。
- 有私有签名材料时，debug 与 release 都用 `keystore/mwi-shell-release.jks` 签名，可互相覆盖安装；
  没有时 debug 使用 Android 默认 debug key，release 明确报错（见 [SIGNING.md](SIGNING.md)）。

## 签名

签名材料不在公开仓库中，只从私有备份恢复：`keystore/mwi-shell-release.jks`（PKCS12，RSA 4096，
10000 天，alias `mwi-shell`）+ 仓库根 `keystore.properties`（`storeFile/storePassword/keyAlias/keyPassword`，
600 权限；示例见 `keystore.properties.example`）。恢复后执行
`chmod 600 keystore/mwi-shell-release.jks keystore.properties`。
**两者一起保存在私有备份里，丢失后无法以同一签名升级**。证书 SHA-256：
`a6058156696a48487e89be30ae0e6a6a69d7a6312a91beceb29bbcab0bb541a8`。
详见 [SIGNING.md](SIGNING.md)。

## 模拟器

见 [EMULATOR.md](EMULATOR.md)。AVD `mwi_api35` 不在仓库中，新电脑需要按那里的说明自建。摘要：

```bash
source tools/android-env.sh
tools/emulator.sh start    # headless 启动 mwi_api35（已处理 HOME/TMPDIR）
tools/emulator.sh boot     # 等 sys.boot_completed=1
adb -s emulator-5554 install -r dist/mwi-shell-1.5.1-debug.apk
adb -s emulator-5554 shell am start -n com.lgz.mwishell/.MainActivity
tools/emulator.sh stop
```

## 产物校验

- `dist/mwi-shell-<versionName>.apk` / `dist/mwi-shell-<versionName>-debug.apk`
  （当前 1.5.1；`tools/build.sh` 从 `app/build.gradle.kts` 的 `versionName` 自动取名）。
- 当前 1.5.1：package `com.lgz.mwishell`，versionCode 18 / versionName 1.5.1，
  minSdk 26 / targetSdk 35 / compileSdk 35，application-label `银河奶牛放置`。本地产物：
  `dist/mwi-shell-1.5.1.apk`（7,731,528 B；SHA-256
  `73ae2eab6aa7a1e6a8447fdafffa3f859865cf3bc95dfcdb69193546cbace23d`；v2 release 签名，证书
  SHA-256 `a6058156696a48487e89be30ae0e6a6a69d7a6312a91beceb29bbcab0bb541a8`，非 debuggable）与
  `dist/mwi-shell-1.5.1-debug.apk`（9,244,657 B；SHA-256
  `892cb104d48157ce33d1e0aae7a6c869a1f598f6ab1b3c532a9aa4e162531df9`；同证书，debuggable）；
  `tools/verify.sh` 对两包均校验签名 / zipalign / 包信息通过，`dist/SHA256SUMS` 已更新为 1.5.1
  release APK。1.5.1 已发布：远程 `update.json` 指向 1.5.1（`apkUrl`
  `http://101.133.156.172:18080/mwi/mwi-shell-1.5.1.apk`，7,731,528 B，SHA-256
  `73ae2eab…ce23d`；manifest 683 B，SHA-256 `8c583d2db038ad95ac01a1713f96bd410ea1c77ab99188be5efedf542a0cd6ba`），
  当前已发布版本为 1.5.1（versionCode 18）；旧 1.5.0（7,434,778 B，`c8f268ef…cc2dd`）与 1.4.1
  APK 仍保留在远端。
- 历史已发布版本 1.4.1（versionCode 16，本地产物）：
  `dist/mwi-shell-1.4.1.apk`（7,419,622 B；SHA-256
  `b0a5a1c4bc84d09f20c3da833e3ec5e7f583ddb809a318d47ce5d2034f7521e3`）与
  `dist/mwi-shell-1.4.1-debug.apk`（8,929,327 B；SHA-256
  `fad8f5556dda1598514fcd5efdd5b2e1f5d9ad4ce05942f66f00135cf23b571c`）。
- 1.5.0（versionCode 17）的本地 release 产物为 `dist/mwi-shell-1.5.0.apk`（7,434,778 B；SHA-256
  `c8f268efe9164be7e83de6d241dca23a7655a3d0b88f64f86c07b42193fcc2dd`），曾作为发布版本，现由
  1.5.1 取代。1.4.0 的本地 release 产物保留为 `dist/mwi-shell-1.4.0.apk`（7,419,618 B；SHA-256
  `f1f302ec1a683ae79e7f82cb0067813bc596c645db5c35aee171f4ecdf822c95`，未改动），作为验证应用内自更新的基线。
- QA 验收（2026-12-28，Android 15 / API 35 模拟器）：1.4.0 基线 **PASS**
  （[releases/1.4.0.md](releases/1.4.0.md)），1.4.1 应用内更新端到端 **PASS**
  （[releases/1.4.1.md](releases/1.4.1.md)）；1.4.1 已安装 APK 的大小 / SHA-256 与清单及本地
  `dist` 产物一致（`docs/qa/evidence/app-update/62-1.4.1-installed-verify.txt`，本机证据）。
- 1.5.1 的 QA 验收结论为 **PASS**（2026-12-29，Android 15 / API 35 模拟器；移除 app 层脚本更新
  检查）：自动测试 JUnit 149 / Node bootstrap 21 / server Python 39 全通过，覆盖升级与 dist debug
  全新安装两轮通过（启动 15 步、无 `bg.version_check` / 脚本更新日志 / 1002 通知、旧
  `mwi_updates` 渠道清理、更多菜单 8 项、脚本管理两按钮、6 个脚本注入）；2026-12-29 已推送
  `origin/main`（`bbba52a`）、发布 `update.json` / APK 到 `lgz`（公网 GET/HEAD/下载、healthcheck
  通过），并完成 1.5.0 → 1.5.1 应用内更新（检查 → 下载校验 → 系统安装 → 1.5.1 已是最新）e2e
  **PASS**；详见 [releases/1.5.1.md](releases/1.5.1.md) 与本机证据
  `docs/qa/evidence/script-update-removal-1.5.1/`（`SUMMARY.md`、`publish/summary.md`）。
- 1.4.0 的应用更新实现与校验约定见 [ARCHITECTURE.md](ARCHITECTURE.md) 的「应用自更新」；新增
  `com.lgz.mwishell.update` 纯 JVM 单测 55 项（见 [TESTING.md](TESTING.md)）。
- 每次 `tools/build.sh release|debug` 打印实际文件与 sha256；`tools/verify.sh`
  默认校验 `dist/` 下全部 APK（当前版本排前）。
- 1.2.0 起 APK 内置 6 个用户脚本与 require 正文（不再只有 `mwi-bootstrap.js`）：
  `assets/scripts/*.user.js`（6 个）、`assets/scripts/requires/**`（5 个库文件）、
  `assets/scripts/require-map.txt`（6 个 URL → 5 份正文）、`assets/scripts/resource-map.txt`
  （1 个 `@resource` URL → 1 份资源）、`assets/scripts/resources/mwiCombat.json`（387,249 B，
  sha256 `d789231ed3fcb567d9551ddcad66151e8585c8154be5c4cb0161a49051096326`），以及
  `assets/mwi-bootstrap.js`。解压后 assets 与 `app/src/main/assets/` 逐字节一致；MWITools 为
  2,079,868 B / sha256 `360dc8e68672f8cf9a5b771402886e8fc865b94a7fb8d4bff3a03e6c731c7b7a`。

`dist/SHA256SUMS`（本地产物，不入库）记录当前版本的 sha256（旧版本产物可保留在本地 `dist/`，但不列入）。

1.2.0（versionCode 12）是 CursorWindow 溢出的 FAIL 中间版（MWITools 2.1MB 整行读取崩溃）；1.2.1 / versionCode 13 起 `ScriptStore.loadCode/loadRequires` 用 length + substr 分块（256K chars）读取，`CursorWindowChunkingGuardTest` 守卫。
