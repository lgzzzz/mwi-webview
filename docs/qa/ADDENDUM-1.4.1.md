# 1.4.1 验收 addendum — **PASS**（应用内自更新端到端；1.4.0 → 1.4.1；版本号 1.4.1 / versionCode 16）

日期：2026-12-28 17:34–17:44 CST · QA：qa-emulator（task-8，模拟器端到端实测）· 独立审查：updater-reviewer（task-7，只读）· 证据：`docs/qa/evidence/app-update/`（`50`–`74`、`99`，本机保留、gitignored）

**结论：PASS，1.4.1（versionCode 16）通过应用内自更新端到端验收。** 在 `emulator-5554`
（Android 15 / API 35，WebView 124.0.6367.219）上，1.4.0 在应用内「更多 → 检查应用更新」发现
1.4.1，用户确认后从 `http://101.133.156.172:18080/mwi/mwi-shell-1.4.1.apk` 下载 7,419,622 字节
APK 并完成大小 / SHA-256 校验；未授予「安装未知应用」时跳转系统设置，开启并返回后自动继续调起
系统安装器；用户确认 Update 后覆盖安装成功（`versionCode=16` / `versionName=1.4.1`，同签名证书，
`firstInstallTime` 保留），冷启动正常，再次检查显示「已是最新版本：1.4.1（versionCode 16）」
且「关于」显示版本 1.4.1，无崩溃 / ANR。

**边界：** 仅 Android 15 / API 35 模拟器、主成功路径；未在真机、API 26–28 真机或其它 ROM 验证；
取消下载 / 断网 / 校验失败 / 拒绝授权 / 进程回收等异常分支未端到端实测。同目录 `00`–`12` 为
task-3 的 1.2.1 准备，`20`–`40` 为 task-6 的 1.4.0 基线，均不计入本 addendum。

## 构建 / 静态

- release `dist/mwi-shell-1.4.1.apk`：**7,419,622 B**，SHA-256
  `b0a5a1c4bc84d09f20c3da833e3ec5e7f583ddb809a318d47ce5d2034f7521e3`；aapt2 versionCode **16** /
  versionName **1.4.1**，minSdk 26 / targetSdk 35，非 debuggable；v2 签名有效，证书 SHA-256
  `a6058156696a48487e89be30ae0e6a6a69d7a6312a91beceb29bbcab0bb541a8`；zipalign 通过。
- debug `dist/mwi-shell-1.4.1-debug.apk`：**8,929,327 B**，SHA-256
  `fad8f5556dda1598514fcd5efdd5b2e1f5d9ad4ce05942f66f00135cf23b571c`（本地构建产物；端到端实装
  的是 release 包）。
- 自动测试（`tools/build.sh test`）：JUnit **119** 项 / 0 失败 / 0 错误 / 1 项可选跳过（原 64 项 +
  应用更新 55 项）；Node bootstrap **19** 项 / 17 通过 / 0 失败 / 2 项可选跳过。独立审查以
  `--rerun-tasks` 复核结果一致（审查笔记 `/private/tmp/review-app-update.md`，本机临时文件，不入库）。
- `dist/SHA256SUMS` 当前列出 1.4.1 release 与 debug 两项（校验 OK）；1.4.0 产物保留未改动：
  `dist/mwi-shell-1.4.0.apk`，7,419,618 B，SHA-256
  `f1f302ec1a683ae79e7f82cb0067813bc596c645db5c35aee171f4ecdf822c95`。
- 远程托管清单 `http://101.133.156.172:18080/mwi/update.json`（561 B，`Content-Type:
  application/json; charset=utf-8`，`Cache-Control: no-store`）：`versionCode=16`、
  `versionName="1.4.1"`、`apkUrl="http://101.133.156.172:18080/mwi/mwi-shell-1.4.1.apk"`、
  `sha256="b0a5a1c4bc84d09f20c3da833e3ec5e7f583ddb809a318d47ce5d2034f7521e3"`、
  `sizeBytes=7419622`、`changelog` 为应用内更新说明。

## 更新前状态与可达性

- 更新前设备状态：`com.lgz.mwishell` **1.4.0（versionCode 15）**，`lastUpdateTime=2026-12-28 16:52:38`，
  `firstInstallTime=2026-12-28 15:43:08`，证书 SHA-256 `a6058156…541a8`，pid 5187 前台停在游戏
  首页（未登录）。
- 公网可达性：宿主机 `curl -m 8 http://101.133.156.172:18080/mwi/update.json` → `HTTP/1.1 200 OK`，
  561 字节；模拟器内 `nc` 探测同样 `HTTP/1.1 200`（0.13s，561 字节，JSON 一致）。
- 证据：`50-before-and-network.txt`、`67-remote-server-log-excerpt.txt`。

## 端到端时间线（2026-12-28，CST）

| 时间 | 步骤 | 实测结果 |
|---|---|---|
| 17:34:45 / 17:34:50 | 可达性预检 | 宿主机 curl 与模拟器内 nc 均返回 `HTTP/1.1 200`（561 B，versionCode 16 / 1.4.1） |
| 17:35:01–17:35:21 | 1.4.0 打开「更多」并点「检查应用更新」 | 下拉 → 更多菜单 9 项（含「检查应用更新」）；点击后发起清单请求 |
| 17:35:25（服务器） | App 请求清单 | `client=222.212.94.43 method=GET path="/mwi/update.json" status=200 bytes=561` |
| 17:35:33 | 「发现新版本」弹窗 | 正文含「当前版本：1.4.0（versionCode 15）」「新版本：1.4.1（versionCode 16）」「安装包大小：7.4 MB（7,419,622 字节）」及更新说明；按钮「立即更新 / 稍后」 |
| 17:35:59 | 点「立即更新」 | 开始下载；进度画面实拍「正在下载更新 / 版本 1.4.1 · 已下载 5.0 MB / 7.4 MB（67%）」，按钮「取消下载」 |
| 17:36:18（服务器） | APK 下载完成 | `GET /mwi/mwi-shell-1.4.1.apk status=200 bytes=7419622`（单次请求，无 Range） |
| 约 17:36:23 | 「更新已下载」弹窗 | 正文「新版本 1.4.1（versionCode 16，7.4 MB（7,419,622 字节））已下载并校验完成，等待安装。」；按钮「立即安装 / 稍后」 |
| 17:36:50 | 点「立即安装」 | 跳转系统设置 `Install unknown apps`（银河奶牛放置 1.4.0，`com.android.settings/.spa.SpaActivity`），“Allow from this source” 初始为关 |
| 17:37:09 | 打开未知来源开关 | 点开关行 → XML `checked=true`；`cmd appops get com.lgz.mwishell REQUEST_INSTALL_PACKAGES` = `allow` |
| 17:37:25 | 单次 Back 返回 App | App `onResume` 自动继续校验并调起系统安装器（未再弹「立即安装」对话框）；17:37:28 焦点为 `com.google.android.packageinstaller/.PackageInstallerActivity` |
| 17:37:28 | 系统安装器确认页 | 「银河奶牛放置 / Do you want to update this app?」Cancel / Update |
| 17:37:49 | 点 Update | `InstallInstalling` → `InstallSuccess`「App installed.」（Open / Done） |
| 17:37:53.561 | 覆盖安装完成 | 旧进程 5187 `ApplicationExitInfo reason=16 (PACKAGE UPDATED)`；系统日志 Integrity check passed、Update package code path；非崩溃 |
| 17:38:24–17:39:05 | 安装后启动 | 点 Open → 新进程 pid 7470；`[startup] complete total=36.05 s steps=15`（17:39:03.390），面板 17:39:05.400 自动消失 |
| 17:39:20 | 安装后核对 | 拉取已安装 `base.apk`：7,419,622 B，SHA-256 `b0a5a1c4…21e3` 与清单一致；apksigner v2 证书 `a6058156…541a8`；`versionCode=16` / `versionName=1.4.1` |
| 17:39:44 | 1.4.1 再次「检查应用更新」 | 弹窗「已是最新版本 / 当前已是最新版本：1.4.1（versionCode 16）。」/「知道了」；服务器新增 `GET /mwi/update.json 200 561` |
| 17:40:07 | 关闭「已是最新」弹窗 | 回到游戏首页，焦点 `MainActivity` |
| 17:40:40–17:41:25 | 显式冷启动 1.4.1 | `am force-stop` + `am start -W`：`LaunchState: COLD`、`TotalTime: 1275ms`，pid 8110；`[startup] complete total=37.15 s steps=15`，面板自动消失；无 FATAL / ANR |
| 17:42:45–17:43:14 | 「关于」版本旁证 | 对话框正文含「版本 1.4.1」及更新说明；关闭后回到首页 |

## 更新后验证 — PASS

```text
versionCode=16 minSdk=26 targetSdk=35
versionName=1.4.1
timeStamp=2026-12-28 17:37:26
lastUpdateTime=2026-12-28 17:37:53
installerPackageName=com.google.android.packageinstaller
signatures=PackageSignatures{350c858 version:2, signatures:[f65d2ba5], past signatures:[]}
firstInstallTime=2026-12-28 15:43:08     （保留，未卸载 / 未清数据）
```

- 拉取的已安装 `base.apk`：7,419,622 B，SHA-256
  `b0a5a1c4bc84d09f20c3da833e3ec5e7f583ddb809a318d47ce5d2034f7521e3`（与清单声明、服务器发送
  字节数一致）；`apksigner` v2 有效，证书 SHA-256
  `a6058156696a48487e89be30ae0e6a6a69d7a6312a91beceb29bbcab0bb541a8`，与更新前 1.4.0 及最初
  1.2.1 相同；aapt2：`versionCode='16' versionName='1.4.1'`。
- 进程替换：旧进程 5187 于 17:37:53.561 退出，`reason=16 (PACKAGE UPDATED)`；系统日志
  `Force stopping com.lgz.mwishell … installPackageLI`、`Update package … code path`；不是崩溃。
- 稳定性：更新后启动与显式冷启动均正常加载游戏首页；`logcat -b crash -d` 无输出，全量 logcat 无
  `FATAL EXCEPTION` / `ANR in com.lgz.mwishell` / `Force finishing`；1.4.1 的「更多」菜单仍为 9 项。
- 再次检查：1.4.1 中「检查应用更新」→「已是最新版本 / 当前已是最新版本：1.4.1（versionCode 16）。」；
  「关于」对话框显示「版本 1.4.1」。
- 证据：`62-1.4.1-installed-verify.txt`、`63-1.4.1-logs-and-crash-scan.txt`、
  `64-1.4.1-up-to-date-check.txt`、`65-1.4.1-up-to-date.png`、`65-1.4.1-up-to-date.xml`、`66-1.4.1-up-to-date-dismiss.txt`、
  `69-1.4.1-coldstart-home.png`、`69-1.4.1-coldstart-home.xml`、`69-1.4.1-coldstart.txt`、`72-1.4.1-about-dialog.png`、`72-1.4.1-about-dialog.xml`、
  `74-e2e-final-check.txt`。

## 远程访问日志（只读摘录）

与 App 端到端直接相关、来自公网客户端 IP `222.212.94.43` 的记录：

```text
2026-12-28T17:35:25+0800 ACCESS client=222.212.94.43 method=GET path="/mwi/update.json" status=200 bytes=561          （App 检查应用更新）
2026-12-28T17:36:18+0800 ACCESS client=222.212.94.43 method=GET path="/mwi/mwi-shell-1.4.1.apk" status=200 bytes=7419622   （App 下载 1.4.1 APK）
2026-12-28T17:39:44+0800 ACCESS client=222.212.94.43 method=GET path="/mwi/update.json" status=200 bytes=561          （1.4.1 再次检查 → 已是最新）
```

同一日志还包含宿主机预检（17:34:26 GET 清单 / HEAD APK、17:34:45 GET 清单）与模拟器内 nc 预检
（17:34:50 GET 清单）；期间没有其他客户端下载 APK。服务器记录的客户端 IP 是宿主机 NAT 出口公网
IP，与宿主机 curl 共用，因此 App 请求通过与 UI 操作时间的对应关系识别。远程服务仅被只读查看日志，
未修改；服务进程 pid 90303（16:36:00 START）在验收窗口内无重启记录。完整摘录见
`67-remote-server-log-excerpt.txt`。

## 独立审查与后续改进（task-7）

- 审查结论：**无阻断、无高、无中严重级别问题**。独立审查确认：唯一安装入口
  （`MainActivity.launchSystemInstaller`）必须经过 `verifyPendingForInstall` 的完整校验（文件存在、
  大小、SHA-256、包名、`versionCode` 等于清单且大于当前、签名证书集合一致）；清单与 APK 重定向均
  手动处理、最多 3 次且仅同源；FileProvider 不导出且仅暴露 `cacheDir/updates/`；明文仅白名单主机；
  取消安装后不重复弹出；pending 恢复与 Activity 销毁清理正常；旧脚本更新 / 启动日志 / WebView /
  保活逻辑未被改动。审查复核 `tools/build.sh test --rerun-tasks` 通过（JUnit 119 / 1 skipped，
  Node 19 / 17 pass / 2 skipped）。
- 以下低优先级改进**未纳入 1.4.0 / 1.4.1**，留作后续迭代：
  1. 下载无整体时长或停滞超时上限（当前为 connect 15s / read 30s / write 30s、清单总时长 30s、
     APK 150 MiB 上限与用户取消）；慢速滴流服务器可使下载长时间处于进行中。
  2. 进程重建恢复待安装状态时只核对文件存在与长度，点击「立即安装」前才重新做完整 SHA-256 /
     包 / 签名校验；不会绕过校验安装，但“已下载并校验完成”提示在同长度文件被破坏时可能短暂失真。
  3. `AppUpdateController` 构造与恢复路径在主线程执行少量 SharedPreferences 读取、JSON 解析与缓存
     目录清理 IO。
  4. pending 标记使用 `apply()` 异步落盘；在跳转设置页 / 安装器前后若进程被立即杀死，极端情况下
     可能丢失 awaiting / installerLaunched 标记（只影响自动续装或提示，不绕过安装前校验）。
  5. 少量单测边界缺口：所谓非 200 测试只覆盖 503（200 空 body 实际走“清单为空”）；chunked 且实际
     字节小于 `sizeBytes` 的路径未覆盖；重定向 `Location` 含换行 / userinfo 的端到端拒绝仅由工具
     函数单测覆盖；API 26/27 与 28+ 取证书分支、Activity 对话框 / 未知来源 / FileProvider / 安装器
     Intent 无 JVM 单测（由设备 QA 覆盖主路径）。
  6. 文档与注释小出入：`ARCHITECTURE.md` 称“每次点击重新请求清单”，实际在 `READY_TO_INSTALL` 状态
     点击只重显待安装弹窗；`UpdateApkStore` 清理逻辑会删除任意 `mwi-shell-*.apk` / `*.apk.part`，
     注释中“其他文件不触碰”只对非该前后缀文件成立。
  7. QA 观察到的检查失败文案重复（见 [ADDENDUM-1.4.0.md](ADDENDUM-1.4.0.md)「观察与局限」）。

## 未覆盖项与局限

- **设备范围**：仅 `emulator-5554`（AVD `mwi_api35`，Android 15 / API 35，WebView 124.0.6367.219）；
  未在真机、API 26–28 真机或其它厂商 ROM 上验证；未覆盖不同屏幕 / 系统导航 / 字体缩放下的更新对话框。
- **异常分支**：任务只走端到端成功路径与 task-6 的清单检查超时失败 / 重试 / 关闭；以下未端到端实测：
  取消下载、下载中途断网 / 服务器 5xx、大小或 SHA-256 不匹配、APK 包名 / versionCode / 签名不匹配、
  拒绝「安装未知应用」授权后返回、下载重试、取消系统安装器后返回、设置 / 安装器期间进程被回收后的
  恢复、安装器不可用、缓存被系统清理。安全对抗（恶意清单 / 恶意 APK / 跨源重定向攻击）仅由独立
  审查与 JVM 单测覆盖，未做真机对抗演练。
- **过程证据限制**：成功路径的「正在检查应用更新…」中间态因清单响应快（模拟器内 nc 实测 0.13s）
  只存在极短时间，未单独截到；检查中弹窗已由 task-6 的超时路径确认。下载进度受无窗口模拟器
  `screencap` 约 5–8 秒与 `uiautomator` 动画期间无法取空闲状态限制，仅实拍到 67% 一帧，完成态已截到；
  属取证限制，不是应用卡死。
- **应用侧无成功日志**：`AppUpdateController` 仅使用 `Log.w`，成功路径在 logcat 中没有 `MwiUpdate`
  成功日志；本次通过 UI 截图 / XML、`dumpsys`、系统 PackageManager / ActivityManager 日志与远程
  访问日志交叉证明成功。
- **性能**：1.4.1 两次首屏启动日志 `total=36.05 s` / `37.15 s`（steps=15，模拟器慢网络），加载正常
  但未做性能验收。
- **其他观察**：退出系统安装成功页时 `WindowManager: WindowLeaked` 警告属于系统
  `com.google.android.packageinstaller` 进程（非 mwi-shell），不影响安装与启动；QA 自动化在抓
  「关于」时曾误触同 resource-id 的「检查脚本更新」一次（发生于升级完成并验证之后，脚本已修正为
  rid + 文本联合匹配，不影响验收结论，详见 `50-e2e-update-report.md` 第 6.5 节）。
- 未登录真实游戏；脚本、启动日志等历史限制沿用 [ADDENDUM-1.3.0.md](ADDENDUM-1.3.0.md) 与
  [ADDENDUM-1.2.1.md](ADDENDUM-1.2.1.md)。

## 证据索引

均位于 `docs/qa/evidence/app-update/`（`docs/qa/evidence/` 被 `.gitignore` 忽略，仅本机保留）：

- 原始报告：[50-e2e-update-report.md](evidence/app-update/50-e2e-update-report.md)；基线报告
  [40-1.4.0-baseline-report.md](evidence/app-update/40-1.4.0-baseline-report.md)
- 更新前与网络：`50-before-and-network.txt`、`51-1.4.0-e2e-menu.txt`、`51-1.4.0-e2e-menu-before-pulldown.png`、`51-1.4.0-e2e-menu-more-menu.png`、`51-1.4.0-e2e-menu-pulldown.png`、`51-1.4.0-e2e-menu-more-menu.xml`、`51-1.4.0-e2e-menu-pulldown.xml`
- 检查 / 发现新版本：`52-1.4.1-check-tap-immediate.png`、`52-1.4.1-available-first-capture.xml`、
  `52-1.4.1-checking-and-available.txt`、`53-1.4.1-update-available.png`、`53-1.4.1-update-available.xml`
- 下载 / 待安装：`54-1.4.1-download-progress.txt`、`54-1.4.1-downloading-progress-67pct.png`、
  `54-1.4.1-download-ready.png`、`55-1.4.1-download-complete.png`、`55-1.4.1-download-complete.xml`
- 未知来源授权：`56-1.4.1-after-install-now.png`、`56-1.4.1-after-install-now.xml`、`56-1.4.1-after-install-now.txt`、
  `57-1.4.1-unknown-sources-allowed.png`、`57-1.4.1-unknown-sources-allowed.xml`、`57-1.4.1-unknown-sources-toggle.txt`
- 系统安装器与安装：`58-1.4.1-system-installer.png`、`58-1.4.1-system-installer.xml`、`58-1.4.1-system-installer.txt`、`59-1.4.1-after-tap-update.png`、`59-1.4.1-after-tap-update.xml`、
  `59-1.4.1-system-installer-update.txt`、`60-1.4.1-app-installed.png`、`60-1.4.1-app-installed.xml`、`60-1.4.1-open-app.txt`
- 安装后验证：`61-1.4.1-startup-panel.png`、`61-1.4.1-wait-ready.txt`、`62-1.4.1-installed-verify.txt`、
  `63-1.4.1-logs-and-crash-scan.txt`、`68-update-flow-logcat.txt`、`74-e2e-final-check.txt`
- 已是最新与再次检查：`64-1.4.1-e2e-menu-before-pulldown.png`、`64-1.4.1-e2e-menu-more-menu.png`、`64-1.4.1-e2e-menu-pulldown.png`、`64-1.4.1-e2e-menu-more-menu.xml`、`64-1.4.1-e2e-menu-pulldown.xml`、`64-1.4.1-up-to-date-check.txt`、
  `65-1.4.1-up-to-date.png`、`65-1.4.1-up-to-date.xml`、`66-1.4.1-up-to-date-dismiss.txt`、
  `66-1.4.1-after-up-to-date-close.png`、`66-1.4.1-after-up-to-date-close.xml`
- 远程访问日志：`67-remote-server-log-excerpt.txt`
- 冷启动 / 关于 / 最终状态：`69-1.4.1-coldstart-home.png`、`69-1.4.1-coldstart-home.xml`、`69-1.4.1-coldstart.txt`、
  `70-1.4.1-about-menu-before-pulldown.png`、`70-1.4.1-about-menu-more-menu.png`、`70-1.4.1-about-menu-pulldown.png`、`70-1.4.1-about-menu-more-menu.xml`、`70-1.4.1-about-menu-pulldown.xml`、`70-1.4.1-final-state.txt`、`72-1.4.1-about-dialog.png`、`72-1.4.1-about-dialog.xml`、
  `72-1.4.1-about-close.txt`、`73-1.4.1-final-home.png`、`73-1.4.1-final-home.xml`
- 校验清单：`99-sha256sums.txt`（111 个证据文件的 SHA-256，覆盖本轮与 1.4.0 基线证据）
