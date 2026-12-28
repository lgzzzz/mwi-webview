# 1.4.0 验收 addendum — **PASS**（应用自更新基线；版本号 1.4.0 / versionCode 15）

日期：2026-12-28 16:52–16:58 CST · QA：qa-emulator（task-6，模拟器实测）· 证据：`docs/qa/evidence/app-update/`（`20`–`40`、`99`，本机保留、gitignored）

**结论：PASS，1.4.0（versionCode 15）可作为应用自更新基线交付。** 1.4.0 从 1.2.1（versionCode 13）
同签名覆盖安装成功；「更多」菜单为 9 项并包含「检查应用更新」入口，原 8 项全部保留；在更新服务端口
尚未放行时，「检查应用更新」正确进入检查中，约 15 秒后显示「检查更新失败 / 连接更新服务器超时…」
（可重试 / 关闭），重试后同样失败，关闭后回到游戏首页，**无崩溃 / ANR**。1.4.0 同时作为
1.4.0 → 1.4.1 应用内更新的起点；成功检查、下载、校验与系统安装路径见
[ADDENDUM-1.4.1.md](ADDENDUM-1.4.1.md)。

**边界：** 仅 Android 15 / API 35 模拟器（`emulator-5554`，AVD `mwi_api35`，1080x2400 / 420dpi，
WebView 124.0.6367.219）；未安装 1.4.1、未卸载或清数据、未操作远程主机或安全组。同目录
`00`–`06`、`10`–`12` 是 task-3 在 1.2.1 上的历史准备记录，不计入本 addendum。

## 构建 / 静态

- release `dist/mwi-shell-1.4.0.apk`：**7,419,618 B**，SHA-256
  `f1f302ec1a683ae79e7f82cb0067813bc596c645db5c35aee171f4ecdf822c95`；aapt2 versionCode **15** /
  versionName **1.4.0**，minSdk 26 / targetSdk 35，非 debuggable；v2 签名有效，证书 SHA-256
  `a6058156696a48487e89be30ae0e6a6a69d7a6312a91beceb29bbcab0bb541a8`。
- debug `dist/mwi-shell-1.4.0-debug.apk`：**8,957,132 B**，SHA-256
  `db81973e9e0effdc37a4dec522419392df2a4a0f0beacb267aba91d6129443d1`（本地构建产物；本次模拟器
  实际安装的是 release 包）。
- 自动测试（`tools/build.sh test`）：JUnit **119** 项 / 0 失败 / 0 错误 / 1 项可选跳过（含
  `com.lgz.mwishell.update` 55 项）；Node bootstrap **19** 项 / 17 通过 / 0 失败 / 2 项可选跳过。
  独立审查 task-7 以 `--rerun-tasks` 复核结果一致（审查笔记 `/private/tmp/review-app-update.md`，
  本机临时文件，不入库）。
- 静态检查（task-1 / task-4 记录与独立审查复核）：合并 Manifest 含 `REQUEST_INSTALL_PACKAGES`
  与非导出 FileProvider（authority `com.lgz.mwishell.fileprovider`，仅 `cacheDir/updates/`）；
  `network_security_config` 的 base 禁用明文、仅对 `101.133.156.172` 放行；`usesCleartextTraffic=false`；
  `tools/verify.sh` 通过（签名 / zipalign / 包信息）。

## 覆盖安装与签名 — PASS

| 项 | 结果 |
|---|---|
| 安装前 | `com.lgz.mwishell` 1.2.1（versionCode 13），`signatures=PackageSignatures{350c858 version:2, signatures:[f65d2ba5], past signatures:[]}` |
| 安装命令 | `adb -s emulator-5554 install -r dist/mwi-shell-1.4.0.apk` → `Performing Streamed Install` / `Success`（0.84s） |
| 安装后版本 | `versionCode=15`、`versionName=1.4.0`；`lastUpdateTime=2026-12-28 16:52:38`；`firstInstallTime=2026-12-28 15:43:08` 保留 |
| 安装后签名 | `signatures=PackageSignatures{350c858 version:2, signatures:[f65d2ba5], past signatures:[]}`，与 1.2.1 一致；证书 SHA-256 `a6058156…541a8` |
| APK 复核 | 从设备拉取的已安装 `base.apk` 与 `dist/mwi-shell-1.4.0.apk` 逐字节相同（7,419,618 B，SHA-256 `f1f302ec…2c95`）；launchable-activity `com.lgz.mwishell.MainActivity` |

证据：`20-install-1.4.0.txt`、`21-installed-1.4.0-signature.txt`。

## 冷启动与启动日志 — PASS

- `am force-stop` + `am start -W -n com.lgz.mwishell/.MainActivity`：`Status: ok`、`LaunchState: COLD`、
  `TotalTime: 1108ms`，进程 pid 5187。
- 数据沿用（此前已询问过通知权限），冷启动未再出现通知权限弹窗；`POST_NOTIFICATIONS` 仍未授予。
- 启动日志面板正常：显示处理项清单、当前项与耗时（应用初始化、界面初始化、创建 WebView、准备内置
  脚本、安装脚本注入、发起页面加载、页面脚本引导、6 个脚本、页面 DOM 就绪、游戏页面加载、后台检查
  脚本版本灰显）；`[startup] complete total=83.32 s steps=16`，面板于 16:54:26.542 自动消失。首屏
  耗时约 83 秒属模拟器慢网络下的既有加载行为，本任务不做性能验收。
- 证据：`22-1.4.0-startup-log.png`、`23-1.4.0-wait-ready.txt`、`38-1.4.0-final-state.txt`。

## 「更多」九项菜单与「检查应用更新」入口 — PASS

在 1.4.0 上从顶部触发带下拉 → 更多，`uiautomator` 实测 **9 项**，顺序与内容如下（原 8 项全部保留，
新增第 2 项「检查应用更新」）：

1. 检查脚本更新
2. **检查应用更新**（新增）
3. 脚本菜单
4. 保活状态与电池优化
5. 顶部安全区
6. 底部安全区
7. 下拉触发区
8. 退出游戏
9. 关于

证据：`24-1.4.0-menu-verify.txt`、`30-1.4.0-before-pulldown.png`、`30-1.4.0-pulldown.png`、
`30-1.4.0-pulldown.xml`、`30-1.4.0-more-menu.png`、`30-1.4.0-more-menu.xml`、
`37-1.4.0-menu-dialog-check.txt`。

## 「检查应用更新」失败态、重试与关闭 — PASS（18080 未放行）

前提：此时安全组尚未放行 18080，连接超时属预期失败路径；本次只验证检查失败分支，未进入清单解析、
版本比较或 APK 下载。成功路径见 [ADDENDUM-1.4.1.md](ADDENDUM-1.4.1.md)。

| 时间（CST） | 操作 / 观察 |
|---|---|
| 16:55:42 | 在「更多」点「检查应用更新」→ 弹窗「检查应用更新 / 正在检查应用更新… / 取消」 |
| 16:56:05 | 约 15 秒超时后切换为「检查更新失败」；正文「连接更新服务器超时，请检查网络后重试\n\n请检查网络后重试。」；按钮「重试 / 关闭」；pid 5187 存活，焦点仍为主窗口 |
| 16:56:31 | 点「重试」→ 弹窗回到「检查应用更新 / 正在检查应用更新… / 取消」 |
| 16:56:52 | 重试约 14.1 秒后再次出现相同「检查更新失败」弹窗；pid 仍为 5187 |
| 16:57:06 | 点「关闭」→ 失败弹窗消失，回到游戏首页（未登录），无残留弹窗，pid 5187 存活 |

崩溃 / ANR 检查：`logcat -b crash -d` 无输出；logcat 无 `FATAL EXCEPTION`、`ANR in com.lgz.mwishell`、
`Force finishing activity`；`exit-info` 在本次时间窗内无新退出记录。

证据：`31-1.4.0-checking.png`、`31-1.4.0-checking.xml`、`31-1.4.0-checking.txt`、`32-1.4.0-check-failed.png`、`32-1.4.0-check-failed.xml`、`32-1.4.0-check-failed.txt`、
`33-1.4.0-retry-checking.png`、`33-1.4.0-retry-checking.xml`、`33-1.4.0-retry.txt`、`34-1.4.0-retry-failed.png`、`34-1.4.0-retry-failed.xml`、
`35-1.4.0-after-close.png`、`35-1.4.0-after-close.xml`、`35-1.4.0-after-close.txt`、`36-1.4.0-crash-scan.txt`。

## 观察与局限

- **非阻塞文案重复（QA 观察）**：失败正文实际显示为
  「连接更新服务器超时，请检查网络后重试\n\n请检查网络后重试。」——超时原因本身已含
  「请检查网络后重试」，外层 `app_update_check_failed_message` 又追加一次。功能、重试与关闭均正常；
  本版本未改代码，作为后续 UI 文案改进项。
- 本任务未验证成功检查、发现新版本、下载、未知来源授权与安装（当时端口未放行）；这些成功路径由
  后续 1.4.1 端到端验收以 1.4.0 为更新前版本覆盖（同一套更新实现，见
  [ADDENDUM-1.4.1.md](ADDENDUM-1.4.1.md)）。
- 未端到端验证：取消下载、下载中断网、大小 / SHA-256 / 包名 / 版本号 / 签名校验失败、拒绝「安装未知
  应用」授权、待安装状态在进程回收后的恢复等异常分支。
- 仅 Android 15 / API 35 模拟器（WebView 124）；未在真机、API 26–28 真机或其它厂商 ROM 上验证。
- 独立审查（task-7，覆盖 1.4.0 / 1.4.1 同一套逻辑）：无阻断 / 高 / 中问题；低优先级后续项见
  [ADDENDUM-1.4.1.md](ADDENDUM-1.4.1.md) 的「独立审查与后续改进」。
- 未登录真实游戏；脚本、启动日志等历史限制沿用 [ADDENDUM-1.3.0.md](ADDENDUM-1.3.0.md) 与
  [ADDENDUM-1.2.1.md](ADDENDUM-1.2.1.md)。

## 证据索引

均位于 `docs/qa/evidence/app-update/`（`docs/qa/evidence/` 被 `.gitignore` 忽略，仅本机保留）：

- 原始报告：[40-1.4.0-baseline-report.md](evidence/app-update/40-1.4.0-baseline-report.md)
- 安装与签名：`20-install-1.4.0.txt`、`21-installed-1.4.0-signature.txt`
- 冷启动：`22-1.4.0-startup-log.png`、`23-1.4.0-wait-ready.txt`、`38-1.4.0-final-state.txt`
- 菜单：`24-1.4.0-menu-verify.txt`、`30-1.4.0-before-pulldown.png`、`30-1.4.0-pulldown.png`、`30-1.4.0-pulldown.xml`、
  `30-1.4.0-more-menu.png`、`30-1.4.0-more-menu.xml`、`37-1.4.0-menu-dialog-check.txt`
- 失败态、重试与关闭：`31-1.4.0-checking.png`、`31-1.4.0-checking.xml`、`31-1.4.0-checking.txt`、`32-1.4.0-check-failed.png`、`32-1.4.0-check-failed.xml`、`32-1.4.0-check-failed.txt`、
  `33-1.4.0-retry-checking.png`、`33-1.4.0-retry-checking.xml`、`33-1.4.0-retry.txt`、`34-1.4.0-retry-failed.png`、`34-1.4.0-retry-failed.xml`、
  `35-1.4.0-after-close.png`、`35-1.4.0-after-close.xml`、`35-1.4.0-after-close.txt`
- 崩溃扫描：`36-1.4.0-crash-scan.txt`
- 校验清单：`99-sha256sums.txt`（全部证据文件的 SHA-256）
