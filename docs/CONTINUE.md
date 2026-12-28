# 在新电脑上继续开发

公开仓库不含签名材料（`keystore/` 与仓库根 `keystore.properties` 已 gitignore）；`dist/` 是本地
构建输出，也已 gitignore、不入库。克隆后按本文准备环境；构建 release 前需要先从私有备份恢复
签名材料，见 [SIGNING.md](SIGNING.md)。

## 环境

- JDK 17+（`JAVA_HOME`）。Java 源码级别 17；原始开发机用 Corretto 21。
- Android SDK（`ANDROID_HOME` 或 `ANDROID_SDK_ROOT`）：platform 35、build-tools 35.0.0、platform-tools。
- Gradle 8.9：用仓库自带的 wrapper（`./gradlew`），不需要另装。
- Node.js（`node`）：只用于 `app/src/test/js` 的 JS 测试；没有时 `tools/build.sh test` 会跳过并提示。
- 模拟器（可选）：emulator 与 `system-images;android-35;google_apis;arm64-v8a`；AVD `mwi_api35` 需自建。

```bash
# 例如 SDK 在 macOS 默认位置时；其他路径按本机修改
export ANDROID_HOME="$HOME/Library/Android/sdk"
export JAVA_HOME="/path/to/jdk-17"
```

缺 SDK 包时用 `sdkmanager` 安装（`cmdline-tools/latest/bin` 在 source 环境后进入 `PATH`）：

```bash
sdkmanager "platforms;android-35" "build-tools;35.0.0" "platform-tools"
```

`tools/android-env.sh` 优先保留你已设置的 `JAVA_HOME`、`ANDROID_HOME`、`ANDROID_SDK_ROOT`、
`GRADLE_USER_HOME`、`ANDROID_AVD_HOME` 等；原始开发机的路径仅在目录存在时作为 fallback，缺 SDK
时会给出提示。

## 克隆后验证

```bash
git clone https://github.com/lgzzzz/mwi-webview.git mwi-webview
cd mwi-webview
source tools/android-env.sh
tools/build.sh test
tools/build.sh debug
```

- `tools/build.sh test`：JUnit 单元测试 + Node bootstrap 测试。
- `tools/build.sh debug`：生成 `dist/mwi-shell-1.3.0-debug.apk`。没有签名材料时用 Android 默认
  debug key（不能覆盖已安装的 release 包，签名不同）；有签名材料时与 release 同签名。
- `local.properties` 不入库；需要时可在本机创建它指向自己的 SDK。

## release 签名

从私有备份恢复 `keystore/mwi-shell-release.jks` 与仓库根 `keystore.properties`（字段示例见
[keystore.properties.example](../keystore.properties.example)），并限制权限：

```bash
chmod 600 keystore/mwi-shell-release.jks keystore.properties
tools/build.sh release    # -> dist/mwi-shell-1.3.0.apk
```

未恢复时 `tools/build.sh release` / `assembleRelease` 会明确报错并列出缺少的文件。签名材料绝不
提交；`tools/verify.sh` 的证书校验以 release 指纹为准，debug key 构建会显示 MISMATCH。详见
[SIGNING.md](SIGNING.md)。

## 模拟器（可选）

AVD 不是仓库文件，需要在本机创建：

```bash
source tools/android-env.sh
sdkmanager "emulator" "system-images;android-35;google_apis;arm64-v8a"
echo no | avdmanager create avd -n mwi_api35 \
  -k "system-images;android-35;google_apis;arm64-v8a" -d pixel_6
tools/emulator.sh start
tools/emulator.sh boot
```

其他主机架构请改用匹配的 system image。AVD 配置、手动启动与已测记录见
[EMULATOR.md](EMULATOR.md)。

## 文档索引

- [docs/README.md](README.md)：全部文档的索引
- [README.md](../README.md)：产品说明、安装使用、当前版本
- [ARCHITECTURE.md](ARCHITECTURE.md)：架构、接口与工作分工
- [BUILD.md](BUILD.md)：原始开发机工具链、构建命令与产物校验
- [SIGNING.md](SIGNING.md)：签名、备份与恢复
- [EMULATOR.md](EMULATOR.md)：模拟器 / AVD
- [TESTING.md](TESTING.md)：测试说明
- [DPS-ATTRIBUTION.md](DPS-ATTRIBUTION.md)：DPS 归因规则、边界与合成测试
- [qa/README.md](qa/README.md)：QA 文档结构与本地证据说明
- [qa/ADDENDUM-1.3.0.md](qa/ADDENDUM-1.3.0.md)：1.3.0 QA 验收记录（当前）
- [qa/ADDENDUM-1.2.1.md](qa/ADDENDUM-1.2.1.md)：1.2.1 QA 验收记录（历史）
- [designs/README.md](designs/README.md)：设计稿

## 当前状态

- 当前版本 1.3.0（versionCode 14），minSdk 26 / targetSdk 35 / compileSdk 35。
- 1.3.0 的 QA 验收结论为 PASS（启动日志；Android 15 / API 35 模拟器、WebView 124 冷启动实测），
  详见 [qa/ADDENDUM-1.3.0.md](qa/ADDENDUM-1.3.0.md)。1.2.1 的 QA 验收为 PASS（历史），详见
  [qa/ADDENDUM-1.2.1.md](qa/ADDENDUM-1.2.1.md)。各版本 QA 摘要见
  [README](../README.md) 的「验证与开发」。
