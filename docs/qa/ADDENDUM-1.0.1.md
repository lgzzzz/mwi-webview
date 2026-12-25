# 1.0.1 快速复验 addendum（顶部文字移除）

日期：2026-12-24 13:46–13:49 · QA：qa · 证据：`docs/qa/evidence/addendum101/`
范围：只复验 1.0.1 的变化（去掉顶部工具栏标题/保活提醒文字）；不重复 1.0.0 的全套验收（见 `docs/qa/REPORT.md`）。

## 构建

- APK：`dist/mwi-shell-1.0.1.apk`，5,118,452 B，sha256 `38a3621958aafdf551ad8930b019b4118cbda70998b533eca279eca13b180ead`。
- aapt2 badging：`versionCode='2' versionName='1.0.1'`，minSdk 26 / targetSdk 35，包名 `com.lgz.mwishell`。
- apksigner v2 通过，证书 SHA-256 `a6058156696a48487e89be30ae0e6a6a69d7a6312a91beceb29bbcab0bb541a8`（与 1.0.0 相同）。
- `docs/qa/apk_static_check.mjs --apk dist/mwi-shell-1.0.1.apk` → 0 failures / 0 warnings；APK 仍只有 `assets/mwi-bootstrap.js`、唯一 exported 组件是 MainActivity、非 debuggable。
- **QA 脚本过期修复**：`docs/qa/apk_static_check.mjs` 原先硬编码期望 `code=1/name=1.0.0`、默认路径 `dist/mwi-shell-1.0.0.apk`，对 1.0.1 会误报 `package/version mismatch`。已改为从 `app/build.gradle.kts` 读取 `versionCode/versionName` 作为期望并从 `dist/mwi-shell-<versionName>.apk` 取默认路径（`--apk` 仍可覆盖）。重跑：`--apk dist/mwi-shell-1.0.1.apk` 和默认调用均 0 failures。**非产品 bug。**

## 实测（emulator-5554，Android 15 / API 35，WebView 124）

| 项 | 结果 | 证据 |
|---|---|---|
| 覆盖安装 1.0.0 → 1.0.1 | PASS：`adb install -r` Success；`dumpsys package` versionCode=2, versionName=1.0.1；旧数据/脚本保留（脚本管理「已启用 6 / 6 · 已安装 6」，reload 后 `boot scripts=6`）| `package_version.txt`, logcat |
| 顶部不再显示两行文字 | PASS：截图顶部只有右侧 3 个图标，无「银河奶牛放置」标题、无「● 保活运行中 · 建议关闭电池优化」；uiautomator 的 toolbar 子树 `text=""` | `01_toolbar_no_text.png`, `02_loaded.png`, `ui_after_install.xml` |
| 3 个图标仍在 | PASS：content-desc `重新载入` [721,148][848,274]、`脚本管理` [848,148][975,274]、`More options` [975,148][1080,274] | `ui_after_install.xml` |
| 重新载入 | PASS：点后 logcat `pageBoot` / `boot scripts=6` | logcat 13:47:36 |
| 脚本管理 | PASS：对话框打开，显示兼容提示、`已启用 6 / 6 · 已安装 6`、脚本列表 | `03_scripts_dialog_101.png`, UI dump |
| 更多菜单 | PASS：5 项（检查脚本更新 / 脚本菜单 / 保活状态与电池优化 / 退出游戏 / 关于）全部可见 | `04_more_menu_101.png`, UI dump |

## 观察（不阻断）

- toolbar 的 **visibility** 已移除，但无障碍 `content-desc` 仍为「银河奶牛放置，● 保活运行中 · 建议关闭电池优化」（供 TalkBack 读状态，不是屏幕文字）。若要求无障碍描述也去掉，可后续调整。
- 未重跑：后台保活/CDP 可见性、退出路径、更新通知、冷启动首次下载等 1.0.0 已有全套实测；1.0.1 只改 toolbar 呈现（MainActivity 不再 setTitle/setSubtitle，layout 去掉 title/subtitle）。尚未在真机其他系统版本验证。
- 旧的 1.0.0 `docs/qa/REPORT.md` 结论仍有效（1.0.0 产物保留在 dist/）。
