# 1.3.0 验收 addendum — **PASS**（启动日志；版本号 1.3.0 / versionCode 14）

日期：2026-12-28 · QA：build-qa（功能实测）+ Lead 集成复核
**结论：PASS，1.3.0（versionCode 14）可交付。** 相对 1.2.1 新增「启动日志」；版本号由 1.2.1 / versionCode 13
升为 1.3.0 / versionCode 14；release 仍使用既有证书签名，可直接覆盖旧 release 安装。

## 构建 / 静态

- release `dist/mwi-shell-1.3.0.apk`：**7,382,154 B**，sha256 `19ef8f492c1ee6c84224ef935442e7307a766b604b6c42552953a585789ec523`；
  aapt2 versionCode **14** / versionName **1.3.0**，minSdk26 / targetSdk35 / compileSdk35，非 debuggable，v2 签名 true，
  证书 SHA-256 `a6058156696a48487e89be30ae0e6a6a69d7a6312a91beceb29bbcab0bb541a8`；zipalign 通过。
- debug `dist/mwi-shell-1.3.0-debug.apk`：**8,878,470 B**，sha256 `b1e558facbdda49ef3330143003c13d2f149e5987c37dbbaa3121a816b93058f`；
  与 release 同签名，debuggable true。
- 自动测试：JUnit **64** 项 / 0 失败 / 0 错误 / 1 项可选跳过（含 `StartupTraceTest` 19 项）；
  Node bootstrap **19** 项 / 17 通过 / 0 失败 / 2 项可选跳过（`tools/build.sh test`）。
- 静态检查：`xmllint`（layout / strings）通过；47 个 `startup_*` 字符串全部定义并被 Java 引用；旧控件 id
  （`loading_overlay`、`loading_progress`、`loading_text`、`loading_detail`、`loading_actions`、`retry_fetch`、
  `enter_anyway`）全部保留；APK 内 `assets/mwi-bootstrap.js` 与工作区一致，含 `prepare` / `dom-ready` 事件；
  DEX 含 `StartupTrace` / `PageTraceListener`；`git diff --check` 通过。
- 版本号审计：`app/build.gradle.kts` 是应用版本唯一来源（About 页读取 PackageInfo.versionName）；
  `tools/build.sh` / `tools/verify.sh` 动态读取 versionName 生成 `dist/mwi-shell-<versionName>*.apk`；本次同步更新
  README、ARCHITECTURE、BUILD、CONTINUE、SIGNING、EMULATOR、QA 索引与 CHANGELOG 的当前版本引用；
  1.2.1 及更早记录按历史保留。`MWI-Shell/1.0.0` UA 与脚本桥协议版本属于内部协议标识，不是应用版本，未改动。

## 模拟器实测（Android 15 / API 35 / WebView 124.0.6367.219，mwi_api35）

启动日志功能在版本号升级前的 1.2.1 debug 构建（同源代码，仅 manifest 版本号不同）上完成模拟器实测，
升级后重新构建并完成上述静态/签名/包信息校验：

- 冷启动：面板显示处理项清单、当前项、每项耗时与实时总耗时；6 个脚本按 `@run-at` 顺序执行；后台脚本版本检查
  灰显「后台·不阻塞」，11.88 秒并行完成，不计入总耗时；完成后 2.011 秒自动收起，点击后 0.435 秒收起。
  一次冷启动总计 86.12 秒：壳侧 app/UI/WebView/seed/install 约 0.5 秒，6 个脚本合计约 2.2 秒，
  「游戏页面加载」83.56 秒（模拟器慢网络，`onPageFinished` 迟至约 84 秒；既有加载完成边界）。
- `EXTRA_RELOAD` 重新载入：开启新一轮（仅页面轮次 10 项）启动日志，2.0 秒自动收起。
- M1 边界：`onPageFinished` 等待脚本期间再次顶层跳转时修复前面板会永久停留；已动态复现，修复后同一路径
  正常 `complete`（6.44 秒）并 2.012 秒自动收起、点击收起正常；修复后完整冷启动回归通过（81.64 秒，2.015 秒收起）。
- 证据：`/private/tmp/mwi-startup-analysis/`（`logcat-*.txt`、`cold2-complete.png`、`cold3-complete.png`、
  `m1-fixed-complete.png` 等，本机临时证据，不入库）。

## 残余风险 / 限制

- 启动日志行内只展示状态、名称与耗时，失败原因在 `adb logcat -s MwiMain:I MWIEngine:I` 的 `[startup]` 日志
  与脚本管理中查看；后台版本检查若在启动完成后才结束，完成态面板不刷新该行。
- 慢网络下 `onPageFinished` 可能很晚，期间面板保持「游戏页面加载」▶（沿用既有加载遮罩只等 `onPageFinished` 的行为）。
- 页面错误层 / 渲染进程崩溃 / seed 失败重试与「仍然进入」路径为静态审查与既有单测覆盖，未在模拟器动态触发；
  release 包完成构建与静态校验，未在模拟器实装（模拟器上实测的是同源代码的 debug 包）。
- 未登录真实游戏 / 真实战斗 DOM 等限制沿用 [ADDENDUM-1.2.1.md](ADDENDUM-1.2.1.md)。
