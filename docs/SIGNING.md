# Release 签名

本仓库是公开仓库，**不包含签名材料**：`keystore/` 与仓库根 `keystore.properties` 都已被
`.gitignore` 忽略，只保存在私有备份中。不要把它们加入 git。

- Keystore：`keystore/mwi-shell-release.jks`（PKCS12，RSA 4096，alias `mwi-shell`，有效期
  10000 天）。以后的版本必须用同一把钥匙签名才能直接覆盖升级。
- 凭据：仓库根 `keystore.properties`（0600，已 gitignore）：

  ```
  storeFile=keystore/mwi-shell-release.jks
  storePassword=...
  keyAlias=mwi-shell
  keyPassword=...
  ```

  字段示例见 [keystore.properties.example](../keystore.properties.example)。`app/build.gradle.kts`
  在配置阶段读取它，为 `signingConfigs.release` 提供取值；debug 也复用同一 signingConfig
  （`setWebContentsDebuggingEnabled`
  是 runtime 根据 `BuildConfig.DEBUG` 设的），所以 debug / release 可互相覆盖安装。

- 证书指纹 SHA-256：
  `a6058156696a48487e89be30ae0e6a6a69d7a6312a91beceb29bbcab0bb541a8`
  （CN=MWI Shell, O=lgz, C=CN）。
- 1.4.0 的应用内更新（更多 → 检查应用更新）在安装前用 `ApkInstallVerifier` 比较下载 APK 与
  已安装应用的签名证书 SHA-256；不是同一把 release 证书签名的 APK 会被拒绝安装。
- 未启用 minify（`minifyEnabled false`、`shrinkResources false`）；`proguard-rules.pro` 里仍保留
  `@JavascriptInterface` 与 engine 类的 keep 规则，供以后开启 R8 时使用。

## 没有签名材料时

- `tools/build.sh test` 与 `tools/build.sh debug` 可以继续运行：debug 使用 Android 默认 debug 签名，
  签名与 release 不同，不能覆盖已安装的 release 包。
- `tools/build.sh release` 与 `assembleRelease` / `bundleRelease` 会抛出 GradleException，明确提示
  缺少的签名文件并指向本文档。
- `tools/verify.sh` 校验的是上面的 release 证书指纹；用 debug key 签名的 APK 会显示 MISMATCH。

## 从私有备份恢复

把 `mwi-shell-release.jks` 放到 `keystore/mwi-shell-release.jks`，把 `keystore.properties` 放到
仓库根目录，并限制权限：

```bash
chmod 600 keystore/mwi-shell-release.jks keystore.properties
```

两者缺一不可，且不要提交到仓库。

## 备份（强烈建议）

把 `keystore/mwi-shell-release.jks` 与仓库根 `keystore.properties` 一起复制到安全位置；两者缺一不可。

## 验证

```bash
source tools/android-env.sh
$ANDROID_HOME/build-tools/35.0.0/apksigner verify --verbose --print-certs dist/mwi-shell-1.5.1.apk
$ANDROID_HOME/build-tools/35.0.0/aapt2 dump badging dist/mwi-shell-1.5.1.apk | head -3
```

当前已发布版本的 release `dist/mwi-shell-1.5.1.apk`（7,731,528 字节，SHA-256
`73ae2eab6aa7a1e6a8447fdafffa3f859865cf3bc95dfcdb69193546cbace23d`）经 `apksigner verify`
为 v2 签名，证书 SHA-256 与上面的指纹一致；调试包 `dist/mwi-shell-1.5.1-debug.apk` 使用同一证书。
远端 `update.json` 已指向 1.5.1（versionCode 18），其 APK 与本地 release 包逐字节一致。
历史发布版本 1.4.1（`dist/mwi-shell-1.4.1.apk`，7,419,622 字节，SHA-256
`b0a5a1c4bc84d09f20c3da833e3ec5e7f583ddb809a318d47ce5d2034f7521e3`）与 1.5.0
（7,434,778 字节，SHA-256 `c8f268efe9164be7e83de6d241dca23a7655a3d0b88f64f86c07b42193fcc2dd`）
的 APK 仍保留在远端；1.4.0 本地产物保留未改动。
1.4.0 → 1.4.1 与 1.5.0 → 1.5.1 的应用内覆盖升级已由 Android 15 / API 35 模拟器端到端验收验证
保持同一证书（[releases/1.4.1.md](releases/1.4.1.md)、[releases/1.5.1.md](releases/1.5.1.md)）。

## 重新生成（仅当确定要换签名）

```bash
keytool -genkeypair -keystore keystore/mwi-shell-release.jks -storetype PKCS12 \
  -alias mwi-shell -keyalg RSA -keysize 4096 -validity 10000 \
  -dname "CN=MWI Shell, OU=Personal, O=lgz, L=Shanghai, ST=Shanghai, C=CN"
```

（换钥匙后旧安装无法直接覆盖升级，除非卸载重装。）
