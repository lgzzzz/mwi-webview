# 银河奶牛放置 · Android WebView 壳 — 独立 QA 报告

日期：2026-12-24 · 角色：qa（只写 `docs/qa/**`，未改产品代码）
验收基线：`docs/ARCHITECTURE.md`、用户需求、lead 追加的 KeepAliveWebView 验证项（`docs/qa/PLAN.md` §11）。
证据目录：`docs/qa/evidence/`（run1 = debug 13:14 构建实测；final = 冻结后 release 实测）。

## 0. 结论摘要

**整体：PASS（核心需求均有实测证据）。** 无阻断缺陷；3 个静态审查发现已由 runtime 修复并复验；若干边角项未实测，在 §8 明确标为 PARTIAL/BLOCKED。

- 最终 release：`dist/mwi-shell-1.0.0.apk`，5,118,256 B，sha256 `d73249535e9770a7d97be7eaf6a213e4032e29cc5d55e16d76c730663a8abf46`，APK Signature Scheme v2 通过（证书 DN `CN=MWI Shell, OU=Personal, O=lgz, L=Shanghai, ST=Shanghai, C=CN`，SHA-256 `a6058156696a48487e89be30ae0e6a6a69d7a6312a91beceb29bbcab0bb541a8`），非 debuggable，assets 仅 `mwi-bootstrap.js`。
- 最终 debug（CDP 用）：sha256 `f9a21b4c64d8b1894604f580ef517db819b3c90e8d7ce111114fe7d355fc565d`。运行实测用的是 13:14 debug `1855dfca…b4b0`（冻结源相同，仅少了最后一次 clean 重建）；最终版重新跑过 release 冷启动验收。
- 自动化：Node bootstrap 16/16 通过（`node --test app/src/test/js/bootstrap.test.mjs`）；JUnit 22/22（engine 跑的 `:app:testDebugUnitTest`，待机验证未发现失败）；`docs/qa/source_audit.mjs` 66/66；`docs/qa/wrapper_compile_check.mjs` 6/6 真实脚本可编译；`docs/qa/apk_static_check.mjs` 0 failure。
- 模拟器：AVD `mwi_api35`，Android 15 / API 35，arm64-v8a，系统 WebView 124.0.6367.219（Google WebView，非旧版）。
- **关键实测**：清数据首次启动 → 加载层 → 6 个脚本从来源下载并注入（6 个 start/ok 事件，0 scriptError）→ 游戏页。Home 103 s + 息屏 76 s 期间 `document.visibilityState` 始终 `visible`，1 s `setInterval` 计数 196 @ elapsed 196.4 s（未冻结），同一页面未重载，PID 不变，FGS + PARTIAL_WAKE_LOCK 全程持有。

## 1. 测试环境与可重复命令

```sh
cd /Users/lz/Documents/deepseek-harness/default-workspace/mwi-shell
source tools/android-env.sh
export HOME=/private/tmp/qa-home      # adb 需要可写 HOME（沙箱内 /Users/lz 不可写）
adb -s emulator-5554 ...              # AVD mwi_api35 由 builder 启动

node --test app/src/test/js/bootstrap.test.mjs        # 16 pass
node docs/qa/source_audit.mjs                              # 66/66 PASS
node docs/qa/wrapper_compile_check.mjs                     # 6 个真实脚本 OK
node docs/qa/apk_static_check.mjs --apk dist/mwi-shell-1.0.0.apk
node docs/qa/cdp_probe.mjs {list|state|start|mark <k>|eval '<js>'}   # debug 构建 CDP
python3 docs/qa/ui_helpers.py {texts|tap-text '...'|tap-desc '...'}  # adb uiautomator 辅助
```

- `docs/qa/apk_static_check.mjs`：解压所有 APK entry，扫描 6 个真实脚本源文件的全文 SHA-256 与 24~40 个正文片段指纹、检查 assets 无 `*.user.js`、aapt2 badging/xmltree 检查包名/版本/SDK/权限/导出组件/cleartext/specialUse 属性、apksigner verify。
- `docs/qa/cdp_probe.mjs`：用 `/proc/net/unix` 找 `webview_devtools_remote_<pid>`，`adb forward` 后通过 CDP 读写 `visibilityState`、`performance.now()` 与页面内 1 s 计时器。只在 debug APK（BuildConfig.DEBUG 才开 `setWebContentsDebuggingEnabled(true)`）可用。
- `docs/qa/wrapper_compile_check.mjs`：按 `mwi-bootstrap.js` 的实际参数表（19 个 GM grant + globalThis/window/self）把 6 个真实脚本 + @require 正文拼成 Function 体做编译（不执行），验证无语名冲突/语法错误。
- 测试源：`/private/tmp/mwi-source/` 的 6 个线上脚本（0.515 / 1.6.8 / 1.2.20 / 26.4.25 / 8.22 / 2.0.19），快照见 `docs/qa/evidence/sources-snapshot.txt`；@require 实测哈希与 CDN 文件一致（Chart.js `AaB6…`、zoom `UDxw…`、hammer `eVNj…`）。

## 2. 逐项验收

状态：PASS=有实测或可复核静态证据；PARTIAL=部分未测；BLOCKED=未实测。
（每项完整定义见 `docs/qa/PLAN.md`；下表按验收主题汇总。）

### 2.1 固定参数 / 应用壳 — PASS

| 项 | 结论 | 证据 |
|---|---|---|
| A1–A5 包名/版本/名称/SDK/签名 | PASS | `docs/qa/evidence/apk_static_release_final.txt`；aapt2：`com.lgz.mwishell` code 1 name 1.0.0，minSdk 26，targetSdk 35，label 银河奶牛放置；依赖版本见 `app/build.gradle.kts`（appcompat 1.7.0 / material 1.12.0 / webkit 1.12.1 / okhttp 4.12.0）；release 非 debuggable，v2 签名通过 |
| B1 固定 URL | PASS | `MainActivity.GAME_URL = "https://www.milkywayidle.com/game?characterId=681769"`；CDP `performance.getEntriesByType('navigation')[0].name` 为该 URL（未登录后站点自身跳转到 `/`，`history.length=2`，`document.referrer==''`）|
| B2 不用 loadData/本地 html | PASS | 源码无 loadData*；`docs/qa/source_audit.mjs` |
| B3 WebView 安全设置 | PASS | `setAllowFileAccess(false)/setAllowContentAccess(false)/setAllowFileAccessFromFileURLs(false)/setAllowUniversalAccessFromFileURLs(false)/MIXED_CONTENT_NEVER_ALLOW`；popup WebView 由 runtime 补齐同设置（静态复验） |
| B4 renderer 优先级 | PASS | `setRendererPriorityPolicy(RENDERER_PRIORITY_IMPORTANT,false)` |
| B5 JS alert/confirm/prompt | PASS（alert 实测） | 脚本菜单命令触发脚本自身 `alert` → 出现「脚本提示」Material 对话框（`run1/13_script_menu_invoked.png`）；confirm/prompt 静态实现完整（未逐一点击）|
| B6 外链策略 | PASS（静态） | `isGameHost` 含 milkywayidle.com / milkywayidlecn.com 及子域；其余 http(s) main-frame → `ACTION_VIEW`；iframe 不外抛；SSL 错误 `handler.cancel()` |
| B7 debugging 仅 debug | PASS | `if (BuildConfig.DEBUG) WebView.setWebContentsDebuggingEnabled(true)`；release badging 无 debuggable；CDP 只在 debug 可用 |
| B8 旋转/分屏不重建 | PASS（静态）；运行时未做 | manifest `configChanges=orientation|screenSize|screenLayout|smallestScreenSize|keyboard|keyboardHidden|navigation`；`redirect` 未实测，列入 §8 |
| C9 engine.install 先于 loadUrl | PASS | 源码顺序：createWebViewAndEngine→engine.install→loadGameUrl；`addJavascriptInterface` 仅在 engine.install 内，一次 |

### 2.2 首次冷启动 / 脚本来源 / 不打包正文 — PASS

| 项 | 结论 | 证据 |
|---|---|---|
| C1 加载层文案 | PASS | `strings.xml` 原文一致；`run1/01_first_loading.png`, `02_after_5s.png` |
| C2 6 个 meta + 动态 @name/@version | PASS | logcat：installed edible 0.515 requires=1、labyrinth 1.6.8、combat-bridge 1.2.20、mwitools 26.4.25 requires=3、ranged 8.22 requires=2、sunny 2.0.19；6 个 catalog URL 与 docs/ARCHITECTURE.md 表一致（source_audit `CAT-*` 6/6）|
| C3 @require + `#sha256-...` Base64 校验 | PASS | 源码 `verifySha256Base64` 在 `saveInstalled` 之前执行，校验失败 throw→不保存；单测 RequireHashTest 4 项；实测 requires 行数 1/0/0/3/2/0；3 个 SHA 与 CDN 一致 |
| C4 首次安装不进 updated，不弹升级通知 | PASS | 源码 wasInstalled 才 add updated；实测首次启动无 1002 通知，通知栏只有 1001 保活 |
| C5 首次失败提供 重试 / 仍然进入游戏 | PASS（静态）；未真断网 | `activity_main.xml` 有 `retry_fetch`、`enter_anyway`；`strings.xml` 含对应中文；`startFirstRunFetch`/`enterAnyway` 逻辑存在。未在模拟器实际断网触发。|
| C6 部分失败可进入并标错 | PASS（静态 + 单测路径）| `startFirstRunFetch` 中 hasInstalled→loadGameUrl + Snackbar「脚本检查失败」；`ScriptRecord.error` 在脚本管理中显示 ⚠。未模拟部分源失败。|
| C7 有缓存立刻 loadUrl；后台 refresh 不 auto reload | PASS | 实测：首次成功后的后续启动直接进入页面，background refresh 在 logcat 出现；debug 更新模拟中升级后无额外 pageBoot，直到用户点通知|
| C8 6 个默认 enabled，可独立开关、持久化 | PASS | 首启 DB：6 行 enabled=1 installed=1；关 edible→UI「已启用 5 / 6」→重载后 logcat `boot scripts=5`、edible 无 start；CDP getScriptIndex 5 个；重开/重载 6 个 |
| C10 脚本正文不写死/不打进 APK | PASS | APK 所有 898 个 entry 解压并按 6 个源文件全文 SHA + 片段指纹扫描：0 命中；assets 只有 `assets/mwi-bootstrap.js`（34,411 B）；无 `.user.js`/`.meta.js`/`game.html` 条目 |
| C10b 运行时落盘 | PASS | 拉取 debug `/data/data/com.lgz.mwishell/databases/mwi_userscripts.db`，6 行 code 长度与源一致（263560/1288908/104088/2036445/442202/1988235）、requires、GM 值（首次 383 条）|

### 2.3 更新流程 — PASS（模拟旧版端到端实测）

| 项 | 结论 | 证据 |
|---|---|---|
| D1 启动/恢复检查 + 服务周期检查 | PASS（逻辑）；30 分钟真实周期未等 | `App.FOREGROUND_CHECK_MIN_INTERVAL_MS=10min`，`KeepAliveService.PERIODIC_CHECK_INTERVAL_MS=30min`，handler postDelayed；实测启动时自动 refresh 出现。|
| D2 版本比较 | PASS | JUnit VersionComparatorTest 5 项（26.4.25 vs 26.4.9 数字段比较、0.515>0.500 等）；`VersionComparator.compare(meta.version, cur.version)>0` |
| D3 跟随 meta 的 updateURL/downloadURL | PASS（静态）| engine 使用 meta.updateUrl/downloadUrl，保存 codeMeta 的 URL 优先 |
| D4 updated → 系统通知；installed 不通知 | PASS | **更新模拟**：force-stop 后把 DB 中 edible version 改为 0.500（其余不动）→ 启动 → logcat `upgraded edible v0.515 requires=1` + `Script update notification shown for [银河奶牛]食用工具`；`dumpsys notification` 有 id 1002、channel mwi_updates、标题「脚本更新」、正文「[银河奶牛]食用工具 已更新，点击重新载入以应用。」、action「重新载入」|
| D4b 不自动 reload | PASS | 升级日志 13:28:58 之后到用户点通知前**无** pageBoot；页面内 marker 计时 continue（CDP），直到用户点通知（见 D4c）|
| D4c 通知/重载生效 | PASS | 点通知正文 → logcat `pageBoot` / `boot scripts=6`，`edible start v0.515`；通知 1002 消失；另验证通知 1001 的「重新载入」action → pageBoot |
| D5 更新失败保留旧版本 | PASS（源码/单测路径）| 先取完代码+requires+hash 才 `saveInstalled`（单事务）；任何异常在 try 内，不删除旧行；`recordCheck` 只写 error；旧 code 不动。未在模拟器实际制造源失败。|
| D6 只下新版或未安装 | PASS | `if (wasInstalled && !checkUpdates) continue`；只有 `VersionComparator.compare(meta.version, cur.version)>0` 才下正文；实测首次下 6、更新只下 edible|
| D7 并发刷新 | PASS（静态）| engine pendingRefresh 合并 callbacks；App.checkForScriptUpdates 合并 waiters；单飞 executor |
| D8 30min 周期 | PARTIAL | 代码与常量、handler 证据；模拟器未等 30 分钟真实触发（无加速）|

### 2.4 注入引擎与 GM 兼容 — PASS（单测 + 真机注入）

| 项 | 结论 | 证据 |
|---|---|---|
| E1 仅 bootstrap 进入 addDocumentStartJavaScript | PASS | `WebViewCompat.addDocumentStartJavaScript(webView, js, {"*"})`，js=assets bootstrap 34 KB；正文经同步 `__mwiShellHost.getScriptBundle(id)` 一条一条取；`getScriptIndex` 只含元数据|
| E2 不支持时降级 | PASS（静态）| `isDocumentStartSupported()`=WebViewFeature.DOCUMENT_START_SCRIPT；MainActivity onPageStarted→`injectFallback()`；UI 横幅/升级对话框存在 |
| E3 top frame + try/catch 隔离 | PASS | bootstrap `if (window.top !== window) return;`；`runScript` 分别 try/catch、`reportError` + console.error；Node 测试「throw + syntax error + continue」通过 |
| E4 主世界、每脚本独立 GM/globalThis、eval grant、不污染 window.GM_* | PASS | Node 单测 16 项覆盖 lexical eval、globalThis 代理、window.GM_getValue undefined；模拟器 CDP 实测 `typeof window.GM_getValue === 'undefined'`，`__mwiShell` `__mwiShellHost` 存在；MWITools globalThis.GM_* 42 处、Sunny eval 取 grant 都正常跑（ok 事件）|
| E5 GM_info.script 字段齐全 | PASS | bootstrap 构造 name/namespace/version/description/author/runAt/grant/match/icon/license/homepage/supportURL/updateURL/downloadURL + scriptHandler；Node 单测检查版本；真实脚本 6 个都读到 GM_info 未报失 |
| E6 run-at | PASS | document-start 同步；document-body/idle/end 调度；Node 单测顺序 `start1,start2,end,body,idle`；真实：combat-bridge/mwitools/ranged/sunny 为 start，edible/labyrinth 为 idle（logcat 时间顺序）|
| E7 GM_xmlhttpRequest / GM.xmlHttpRequest 回调+then/abort/FormData/cookies | PASS | Node 单测（camel + lower case、FormData、then、abort、arraybuffer、json、text、blob、timeout）；GmBridge 用 OkHttp、CookieManager.getCookie 注入、multipart text parts；camel/lower 别名 |
| E8 responseType text/json/arraybuffer/blob | PASS（单测）| Node 16 项含 blob/text；GmBridge 返回 bodyBase64/bodyText；bootstrap 组装 ArrayBuffer/Blob |
| E9 批量 GM 值（≤4096）| PASS | SQLite IN chunk 500 / 事务批量；`getValues`/`setValues`/`deleteValues`/`listValues`/`addValueChangeListener`；Node 单测值变化监听；实测首次 383 个 GM 值存在（MWITools 的 4096 批量路径真实运行且 ok）|
| E10 GM_addStyle early-safe / menu | PASS | Node 单测（document-start 无 head/documentElement 时 MutationObserver 后挂）、menu register/invoke/unregister；模拟器：脚本菜单显示 combat-bridge 两条并成功 invoke（alert 框出现）|
| E11 openInTab 交系统 / GM_notification → NotificationHelper | PASS（静态 + 单测）| `GmBridge.gmOpenInTab` ACTION_VIEW；`gmNotification` → `NotificationHelper.showScriptNotification`；Node 单测确认 host 调用 |
| E12 @require 拼接/缓存 | PASS | `reqs[i].code` 用 `\n;\n` 拼入同函数体（共享词法作用域，Node 单测）；@require 存 `requires` 表按 position；6 脚本 wrapper 编译通过 + 真实加载无语法错误 |
| E13 菜单命令刷新后作废 | PASS | `pageBoot` 清 menuCommands；WebView 触发 JS `__mwiShell.runMenuCommand`；实测重载/退出未留错 |
| E14 每脚本命名空间 | PASS | script_values PRIMARY KEY(script_id,key)；getScriptIndex/bundle 都按 id；Node 单测 a/b 分开存储；升级保留（saveInstalled 不动 script_values）|
| E15 6 个真实脚本 @grant 全覆盖 | PASS | Node 测试「every @grant named by the current online scripts is available」；bootstrap 文本对照所有 GM 名 0 缺失 |
| E16 真实脚本 wrapper 编译 | PASS | `wrapper_compile_check.mjs` 6/6 OK |
| E17 真实脚本在 WebView 主世界运行 | PASS | 首启 logcat 6×`scriptEvent <id> start`+`ok`，0 条 scriptError；MWITools UI 出现在页面（欢迎引导截图）、compat 提示、2 条菜单、383 条存储值 → 证实 MWITools/Sunny/Ranged 在页面实际工作（未登录只到官网首页）|

### 2.5 生命周期 / 保活 / 通知 — PASS（含 KeepAliveWebView 实测）

| 项 | 结论 | 证据 |
|---|---|---|
| F1 specialUse FGS + 34+ 权限 + property + 26–33 兼容 | PASS（API35 实测）| aapt xmltree：service exported=false, foregroundServiceType=0x40000000（specialUse），`PROPERTY_SPECIAL_USE_FGS_SUBTYPE`；`dumpsys activity services`：`isForeground=true foregroundId=1001 types=0x40000000`；SDK>=34 才传 specialUse type，旧版本传 0（静态）|
| F2 PARTIAL_WAKE_LOCK + WifiLock；退出释放 | PASS | `dumpsys power`: `PARTIAL_WAKE_LOCK 'mwi:keepalive' ACQ=… uid=10208 pid=3079`；`dumpsys wifi` WifiLock mwi:keepalive-wifi；退出后 `Wake Locks: size=0`，有 REL 日志；服务停 |
| F3 Home/切 App 不 pause/pauseTimers/finish；WebView 不销毁 | PASS | 源码 onPause 只 clearResumedActivity+super；实测 Home 103s + screen off 76s 同 pid，同页 state 保留，可见性 visible，计时继续 |
| F4 configChanges | PASS（静态）; 运行时未做（§8）| manifest `configChanges` 7 项；onDestroy 现在只在真正销毁时清理（runtime 修）|
| F5 明确退出路径 | PASS | ① 通知「退出」→ logcat `Explicit exit requested via service action` / `Explicit exit: …`；pid 消失、service 0、notification count 0、Wake Locks size=0。② 连按两次返回（≥~1s 间隔）→ 同日志/pids 消失。③ 最近任务划掉 → `Task removed from recents; stopping keepalive and process`，pid 消失、service 0、wakelock 0。|
| F5b 0.4s 间隔双 back 未触发 | 观察 | 第一次按太快时第二次没在 2s 内的实际到达时间（adb input 自身启动延迟）；用 1s sleep 正常。非产品缺陷，建议 README 说明「连按两次」按正常手速。|
| F6 onTaskRemoved | PASS | `onTaskRemoved` → exitNow；manifest stopWithTask=false；实测见 F5③ |
| F7 onDestroy 不误杀 | PASS | 源码 onDestroy 只清资源/engine，不 stopService/releaseLocks；rotation 被 configChanges 挡住；runtime 按 QA 意见补齐 shutdown 清理 |
| F8 渠道/ID | PASS | `dumpsys notification`: mwi_keepalive importance=2、mwi_updates/importance=3、mwi_scripts/importance=3；1001 ongoing+2 actions；1002 更新通知；script 通知用 tag `script:<id>` + id 2100（静态）|
| F9 Intent extras + singleTask + onNewIntent | PASS | 源码 EXTRA_RELOAD/OPEN_SCRIPTS/EXIT；manifest launchMode=singleTask；通知正文→reload 实测 pageBoot（见 D4c）；OPEN_SCRIPTS 静态 |
| F10 Android 13+ POST_NOTIFICATIONS | PASS | 首次启动弹系统权限框（截图 03）、点 Allow 后 `dumpsys package`: POST_NOTIFICATIONS granted=true；`requestPermissions` 逻辑 + `wasNotificationPrompted` 记住一次 |
| F11 电池优化入口/状态 | PASS | 保活对话框（run1/08）：前台服务运行中 / 唤醒锁已持有 / 电池优化 系统限制中 / 通知已开启；按钮「关闭电池优化」「关闭」；源码 ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS + 状态显示 |
| F12 renderer 崩溃 | PASS（静态），运行时未做（§8）| onRenderProcessGone 判断 didCrash、`handleRendererGone`、`return true`、800ms 后 rebuild WebView+engine、错误层「重试」；新 engine re-install 先于 loadUrl |
| F13 后台进程/页面持久 | PASS | 同 pid 3079 全程；Home 103s→visible；息屏 76s→visible；FGS + WakeLock 每阶段查证；回来后同页面（MWITools 引导仍在）|
| F14 30min 更新检查 | PARTIAL | 同上 D8 |
| F15 重启/恢复 | PASS（静态）| START_NOT_STICKY（退出后不复活）；服务 START_KEEPALIVE 由 onStart 在可见时启动（避免 Android 12+ 限制）|
| **K1** 后台 visibilityState 仍 visible | **PASS** | CDP：Home+30s `visible/hidden=false`；+103s 同；screen off+30s 141 计；+76s 同；回前台同；`run1/cdp_02..06.json` |
| **K2** 后台计时器仍在走（重复 setTimeout/setInterval）| **PASS** | 1s setInterval：count 37 @37.3s、102 @103.0s、141 @141.8s、209 @209.0s（相对 probe start）；未冻结/未按 hidden 策略停 |
| **K3** 后台期间未重载 | **PASS** | 同一 `window.__qaProbe`（含 start 时间）在 Home/息屏/回前台后仍存在；`__qaMarkers.home` 仍在；perfNow 连续增长 188663→347788；无 pageBoot 日志；同一 WebView target/socket 3079 |
| **K4** 息屏后同样保持 | **PASS** | screen off (`mWakefulness=Asleep`) + 30s/76s 读数见上；`mwi:keepalive` 一直 ACQ；screen on 后 `am start` 回同一页面 |
| **K5** logcat/dumpsys 真证据 | **PASS** | 全程无 `onRenderProcessGone`、无 freeze/crash 日志；FGS isForeground=true、foregroundId=1001、type=specialUse；WakeLock ACQ 全程；WifiLock 持有；退出后 wake locks size=0 |

### 2.6 界面与说明 — PASS

| 项 | 结论 | 证据 |
|---|---|---|
| G1 入口 | PASS | toolbar：重载（content-desc 重新载入）、脚本管理、more options → 检查脚本更新 / 脚本菜单 / 保活状态与电池优化 / 退出游戏 / 关于；全部能打开（截图/UI dump）|
| G2 兼容提示 + 默认 6 全启用 | PASS | 脚本管理顶部文案已显示（`release_scripts_dialog.txt` 第 2 行）；`已启用 6 / 6 · 已安装 6`；源码 `RANGED_NOTICE`；实测没有自动关脚本 |
| G3 保活状态可见 | PASS | 顶部 subtitle「保活运行中 · 建议关闭电池优化」；保活对话框四行状态（运行中/已持有/系统限制中/已开启）|
| G4 README 不夸大 | PASS | README §后台保活 有「已验证范围」限定 Android15 + API35 + WebView124 + 196s 数据；边界段明确写 Doze/厂商省电/系统节流不能保证；结尾建议关电池优化。无绝对保证用语 |
| G5 失败/重试路径 | PASS（静态）| 见 C5/C6；未实测 |
| G6 更新后不自动 reload，有提示/入口 | PASS | D4b + 更新通知 1002 + Snackbar 提示「重新载入」（UI 展示 `scripts_status_updates_found` 文案）|
| 菜单命令 invoke | PASS | combat-bridge 两条菜单在「脚本菜单」中带 `[新战斗模拟数据助手]` 前缀；点第一条 → JS alert「脚本提示」正常弹出（脚本自身 "The complete guild roster..." 文案）→ onJsAlert 生效（run1/12,13）|

### 2.7 安全 — PASS

| 项 | 结论 | 证据 |
|---|---|---|
| H1 仅 launcher Activity exported | PASS | final release aapt xmltree：activity MainActivity exported=true；service/provider exported=false；原 androidx.profileinstaller exported receiver 已被 manifest `tools:node="remove"` 移除（APK 内无 receiver）|
| H2 cleartext 禁 | PASS | manifest usesCleartextTraffic=false + `network_security_config.xml` base-config cleartextTrafficPermitted=false；MIXED_CONTENT_NEVER_ALLOW |
| H3 无 file access / universal access | PASS | 见 B3；popup 同样（runtime 修）|
| H4 JS bridge 面最小 | PASS | `@JavascriptInterface` 只在 GmBridge：script delivery / GM 值 / 菜单 / 通知 / openInTab / clipboard / GM_xhr；无 eval、无文件读写、无任意 URL 代理（okhttp 按 details.url 请求，是 GM_xhr 所需）；`known(scriptId)` 校验只在 6 个 catalog id；JS 名 `__mwiShellHost` 仅此一个 |
| H5/H6 APK 无附件正文 | PASS | 见 C10（全 entry SHA + 片段扫描 0 命中）；assets 仅 bootstrap；`docs/qa/evidence/apk_static_release_final.txt` |
| H7 权限限定 | PASS | aapt badging：INTERNET / WAKE_LOCK / FOREGROUND_SERVICE / FOREGROUND_SERVICE_SPECIAL_USE / POST_NOTIFICATIONS / REQUEST_IGNORE_BATTERY_OPTIMIZATIONS + androidx 自动 DYNAMIC_RECEIVER 权限（无其他危险权限）|
| H8 @require sha 强制 | PASS | 见 C3；hash 不匹配 throw → 不保存（旧版保留）|
| H9 注入转义 | PASS | script code 通过 JSON 传给 bootstrap（JSONObject.quote），不拼进 JS 源码；菜单 id/commandId 用 JSONObject.quote；GmBridge HTML 无拼接 |
| H10 network security | PASS | networkSecurityConfig 引用存在、base-config cleartext=false；无 trust-anchors 放宽 |

## 3. QA 发现并已修复的静态问题（复验）

| 发现 | owner | 状态 |
|---|---|---|
| popup WebView 没套用主 WebView 的 security 设置（file/content access、mixed content）| runtime | 已修：popup 共用设置、popup 放入 webContainer（1x1 透明）保证回调，路由后销毁。复验源码 |
| MainActivity.onDestroy 没清 App.engine（若 Activity 在 FGS 存活时被销毁，服务 30min 检查会拿到陈旧 engine）| runtime | 已修：onDestroy 统一 engine.shutdown→移除销毁 WebView→仅当还是旧实例时 App.setEngine(null)。复验源码 |
| Manifest 里 androidx.profileinstaller 的 exported receiver（DUMP 权限保护）虽安全但与「唯一 exported 组件」目标不符 | runtime | 已修：tools:node="remove"；最终 APK 唯一 exported 是 MainActivity |
| ScriptStore.onUpgrade 会 DROP 所有表含 script_values（未来 DB_VERSION 升级会丢 GM 值）| engine | **未改**；当前 DB_VERSION=1，不会触发；列入残余风险 |
| 首次页面 console：`Uncaught (in promise) SyntaxError: Unexpected end of JSON input`（MwiMain console） | 观察 | 每次加载都出现一次，但**没有对应 MWIEngine scriptError/事件**；bootstrap 日志没有 error，6 脚本全 ok，页面本身也正常。大概率页面/游戏自身代码（空响应 JSON.parse）。非阻断，记入残余风险 |

## 4. 模拟器冒烟结果（摘要，按时间顺）

| 步 | 操作 | 结果与证据 |
|---|---|---|
| 1 | `adb uninstall` → `install -r dist/mwi-shell-1.0.0-debug.apk` | Success |
| 2 | `pm clear` → `am start` → 截图 | 启动页图标 →「正在加载游戏…」→ 加载层文案；`run1/01,02,03,04` |
| 3 | 通知权限弹窗 → Allow | 授予 POST_NOTIFICATIONS granted=true；截图 03/04 |
| 4 | 首次 6 源下载 | logcat 6×installed；DB 6/6 enabled+installed，requires 1/0/0/3/2/0；`run1/mwi_userscripts.db` |
| 5 | 注入验证 | logcat pageBoot / boot scripts=6 / 6×start+ok；无 scriptError；CDP `__mwiShellBooted__=true`、GM_getValue undefined；截图 05 MWITools 引导出现 |
| 6 | 通知/服务/锁 | 1001 常驻通知含「重新载入」「退出」两 action；3 渠道；FGS specialUse foreground；PARTIAL_WAKE_LOCK + WifiLock；`run1/fgs_service.txt`、`wakelock.txt` |
| 7 | 后台保活（K1–K5）| Home 103s + 息屏 76s：visible=visible, timer 37→102→141→196，PID 3079 不变，未重载；`cdp_00..06.json` |
| 8 | 脚本管理 UI | 09：6/6、兼容提示、版本/作者/来源/最后检查；关闭 edible → 5/6 并提示「重新载入后生效」 |
| 9 | 重载（toolbar）| boot scripts=5；edible 未 start；CDP getScriptIndex=5 且 probe=null（确认新 document）|
| 10 | 脚本菜单 | 12：两条 combat-bridge 命令；13：点击后 JS alert 弹出（脚本提示），onJsAlert 生效 |
| 11 | 更新模拟（DB edible=0.500）| 启动自动检查 → upgraded edible 0.515 → 1002 通知（channel mwi_updates）→ 无自动 reload；点通知正文 → pageBoot+boot=6+edible start v0.515；1002 消失 |
| 12 | 通知「重新载入」action | pageBoot（1001 的 action）|
| 13 | 通知「退出」| 日志 Explicit exit…；pid 无、service 0、notification 0、Wake Locks size=0 |
| 14 | 连续两次返回退出 | sleep 1 秒间隔有效（同 13）；0.4s 间隔那次因 adb input 延迟未触发（观察项）|
| 15 | 最近任务划掉 | `Task removed from recents; stopping keepalive and process` → pid 无 / service 0 / WakeLock size=0 |
| 16 | 最终 release（冻结后 13:34 构建）| 卸载 debug → install release → pm clear → 启动 → Allow → 首次下载 6（logcat installed×6）→ boot scripts=6 → 6×start/ok → 脚本管理「已启用 6 / 6 · 已安装 6」；`docs/qa/evidence/final/` |

## 5. 未实测 / 残余风险（重要，不夸大）

| 项 | 状态 | 说明 |
|---|---|---|
| 旋转 / 分屏 | 未实测（静态 PASS）| `configChanges` 7 项 + onDestroy 不重建；建议真机手动转一次确认。|
| renderer 崩溃恢复 | 未实测（静态 PASS）| `onRenderProcessGone` 返回 true + 重建；未在模拟器 kill renderer（时间不够）。|
| 30 分钟周期检查真实触发 | 未等 | 只验证常量、handler、启动检查真实触发。|
| Android 8–14 / Android 13 通知权限旧路径 / 其他 ROM | 未测 | 只测 Android 15 API35 emulator。FGS 兼容（<34 type=0）仅静态。|
| 断网 / 首次全失败「重试/仍然进入」/ 部分来源失败 | 未实测（静态 PASS）| 代码路径与文案存在；无实际飞行模式测试。|
| 更新下载失败保留旧版 | 单测/源码证实，无模拟器断网实测 | 事务顺序 + 异常路径；详见 engine 单测。|
| 真实账号登录 & 游戏完整功能 | 未测 | 未注册/未输入任何凭据；只到未登录官网首页（/game?characterId 重定向到 /），6 个脚本已注入并在页面起作用（MWITools UI、菜单、存储）|
| 30 分钟后的后台保活 & 长时 Doze | 未测 | 只测 103s 后台 + 76s 息屏；Android Doze/深度冻结与厂商省电可能进一步限制（README 已说明不保证）|
| WebView 124 以外的版本 / 旧版降级注入 | 未测 | WebView 124.0.6367.219 支持 document-start；injectFallback 未启用过。|
| Android 15 预测返回 / 3 键返回差异 | 部分 | 3 键 back 实测；0.4s 太快不触发，1s 正常；建议按正常手速双击。|
| ScriptStore.onUpgrade DROP 表 | 风险（未触发）| 当前 DB_VERSION=1；未来若 bump version 会把 GM 值/脚本清空。建议后续改成迁移。|
| 页面 console JSON 错误 | 观察 | 每次加载一次 `Uncaught (in promise) SyntaxError: Unexpected end of JSON input`；无 scriptError，页面/脚本均正常，疑似游戏页面自身；若后续有功能异常可查。|
| 更新通知/脚本通知在无权限时的表现 | 静态 | NotificationHelper 显式检查 POST_NOTIFICATIONS，未授权跳过（runtime 修）；未实际拒绝权限再测。|

## 6. 每个运行结论对应的原始证据

- 首启/加载/权限/游戏页/脚本管理/保活弹窗/脚本菜单截图：`docs/qa/evidence/run1/01..13*.png`
- 后台/息屏 CDP 读数：`docs/qa/evidence/run1/cdp_00_start.json`（start）→ `cdp_01_before_home.json`（visible，probe 0）→ `cdp_02_after30s.json`（count 37/elapsed 37308）→ `cdp_03_after90s.json`（102/102978）→ `cdp_04_screenoff_30s.json`（141/141771, `mWakefulness=Asleep`）→ `cdp_05_screenoff_75s.json`（196/196433）→ `cdp_06_back_to_app.json`（209/209034）
- FGS/WakeLock：`docs/qa/evidence/run1/fgs_service.txt`（isForeground=true foregroundId=1001 types=0x40000000）、`wakelock.txt`（PARTIAL_WAKE_LOCK mwi:keepalive ACQ）
- DB 快照：`docs/qa/evidence/run1/mwi_userscripts.db`（+ -wal；host 可用 sqlite3 打开查 scripts/requires/script_values）
- 最终 release：`docs/qa/evidence/final/release_logcat.txt`、`release_scripts_dialog.txt`、`release_first_run_loaded.png`、`release_scripts_dialog.png`
- 静态：`docs/qa/evidence/apk_static_release_final.txt`、`source_audit.txt`（66/66）、`wrapper_compile_check.txt`、`sources-snapshot.txt`、`apk_static_debug.txt`
- 自动单测：`node --test app/src/test/js/bootstrap.test.mjs` → 16 tests / 16 pass；JUnit `:app:testDebugUnitTest` 22 tests / 0 failures（engine 执行，XML 在 app/build/test-results/testDebugUnitTest/）。

## 7. 验收所需的最短复现（按顺序）

1. `source tools/android-env.sh && export HOME=/private/tmp/qa-home`；`adb -s emulator-5554 install -r dist/mwi-shell-1.0.0.apk`；`adb shell pm clear com.lgz.mwishell`；`adb logcat -c`；`adb shell am start -n com.lgz.mwishell/.MainActivity`；弹窗点 Allow；等 ~25s。
2. `adb logcat -s MWIEngine` 应看到 6×`installed <id> v…`、`pageBoot`、`boot scripts=6`、6×`scriptEvent … start/ok`、无 `scriptError`。
3. `adb shell dumpsys activity services com.lgz.mwishell | grep isForeground` → `isForeground=true foregroundId=1001 types=0x40000000`；`dumpsys power | grep mwi:keepalive` → ACQ；`dumpsys notification | grep 1001` → 常驻通知。
4. （debug）`node docs/qa/cdp_probe.mjs start`；`adb shell input keyevent KEYCODE_HOME`；等 70s 后 `node docs/qa/cdp_probe.mjs read` → `visibilityState=visible` 且 `probe.count≈elapsedMs/1000`；`input keyevent KEYCODE_POWER` 再等 30s 再 read，仍 visible、count 增长。
5. 退出：展开通知点「退出」→ `pidof` 空、service 0、`dumpsys power` Wake Locks size=0、notification 空。最近任务划掉 / 双 back 同理。
6. 静态：`node docs/qa/source_audit.mjs`、`node docs/qa/apk_static_check.mjs --apk dist/mwi-shell-1.0.0.apk`、`shasum -a 256 dist/mwi-shell-1.0.0.apk`。
