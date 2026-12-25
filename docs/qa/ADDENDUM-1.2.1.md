# 1.2.1 验收 addendum — **PASS**（1.2.0 CursorWindow FAIL 已修复）

日期：2026-12-24 19:20–19:49 · QA：qa · 证据：`docs/qa/evidence/addendum121/`
**结论：PASS，1.2.1（versionCode 13）可交付。** 1.2.0 的硬 FAIL（内置 MWITools 2,104,117 B 超 CursorWindow 2 MB → `SQLiteBlobTooBigException` → mwitools 脚本未运行）已通过 `ScriptStore.loadCode/loadRequires` 分块 `substr` 读取修复：升级 DB 与全新数据两种路径均 `boot scripts=6` + `mwitools start v26.4.25` → `ok`，0 条 scriptError / SQLiteBlobTooBigException。A/B/C/D 全项通过；**未登录真实游戏/真实战斗 DOM 未验证**（见“限制”）。

上一版 `docs/qa/ADDENDUM-1.2.0.md`：1.2.0 官方包 **FAIL**（同一 CursorWindow 缺陷）。1.2.1 未改变 MWITools asset（sha 仍 98520…）。

## 构建 / 静态

- release `dist/mwi-shell-1.2.1.apk`：**7,328,676 B**，sha256 `fe6d2983f27601dcc440579e625bb5edd24f4cbb680c5d8dd3ea82b052f50430`。
- debug `dist/mwi-shell-1.2.1-debug.apk`：**8,838,182 B**，sha256 `315cb0b601b44c715855c6eb9c0fdb37d0e23481eefbed4e7eb79a3c6e1ab1bc`。`dist/SHA256SUMS` 只列 1.2.1 两项（与实测一致，`01_hashes.txt`）。
- aapt2：versionCode **13** / versionName **1.2.1**，minSdk26 / targetSdk35 / compileSdk35；v2 签名 true（v1/v3 false），同一证书 `a6058156696a48487e89be30ae0e6a6a69d7a6312a91beceb29bbcab0bb541a8`；release pkgFlags `[ HAS_CODE ALLOW_CLEAR_USER_DATA ]`（非 debuggable，`03_badging.txt`）。
- `node docs/qa/apk_static_check.mjs --apk dist/mwi-shell-1.2.1.apk` → **0 failures / 0 warnings**；builtinMode=true；assets 13 项：`mwi-bootstrap.js` + 6 个 `scripts/*.user.js` + 5 个 `scripts/requires/**` + `require-map.txt`（`02_apk_static_121.txt`）。
- MWITools 解压自 APK：**2,104,117 B**，sha256 `98520cf08a1ea603daaab5280630a5ffe85d28edd99a258fc174abf0832aac04`（与源 asset 一致）。
- JUnit `app/build/test-results/testDebugUnitTest` 9 个 XML：**45 tests / 0 failures / 0 errors**；`node --test app/src/test/js/bootstrap.test.mjs`：**16 pass / 0 fail**（`39_node_tests.txt`）。
- `wrapper_compile_check` 1.2.0 时已改读 assets（6/6 可编译）；1.2.1 用 APK 解压 asset 重跑 harness（下 C）。

## ★ 1.2.0 FAIL 修复复验（最高优先级）— PASS

1.1.6 升级基线 `docs/qa/evidence/addendum120/01_pre_upgrade_116.db`（mwitools 26.4.26、sunny enabled=0、script_values 427、requires 1/0/0/3/2/0、user_version 1）→ 覆盖安装 `dist/mwi-shell-1.2.1-debug.apk`（vc13）→ 冷启动（`04_121_upgrade_fix_log.txt`，`05_after_121_upgrade.db`）：

```
seed builtins written=[edible, labyrinth, combat-bridge, mwitools, ranged, sunny] unchanged=[]
scriptEvent - boot scripts=5 url=https://www.milkywayidle.com/game?characterId=681769
scriptEvent mwitools start v26.4.25
scriptEvent mwitools ok v26.4.25
```

- 全 logcat：`SQLiteBlobTooBigException` / `CursorWindow` **0 条**，`scriptError` **0 条**；mwitools start→ok 仅 15 ms。
- 升级后 DB：6 行 installed=1、bundle_hash 非空；**mwitools code == 内置 asset（sha 98520cf0…，2,043,662 chars / 2,104,117 UTF-8 B）**；**sunny enabled=0 保留**；**script_values 427**；requires 6 行（1/3/2）；user_version 2。
- 把 sunny 重新 enable 后：`boot scripts=6`，6 脚本全部 `start`+`ok`（combat-bridge 1.2.20 / mwitools 26.4.25 / ranged 8.22 / sunny 2.0.19 / edible 0.515 / labyrinth 1.6.8）。
- 全新数据（pm clear + 飞行模式）同样正常（见 A）：seed 6 个 → 恢复网络 → `boot scripts=6` + `mwitools ok v26.4.25`。
- CDP（未登录页）：`window.MWITools` object、`MWIToolsAPI` object、`__MWI_DPS` object 且 `enabled=true`；`#kikimeter-tab-btn` 不存在（旧 fixed DPS 按钮已移除）；`#kikimeter-panel` display none（`06/07`）。
  - 未登录首页 `https://www.milkywayidle.com/` 无 `.GamePage_*` DOM（`gameDOM:false`），`#mwitools-procurement-host` 未挂载——`procurementAssistant` 是 character-scope feature（源码 initialize 仅在角色作用域运行），属预期；空购物车 handle 隐藏 / DPS tab 等在 jsdom harness 验证（下 C）。

## A. 内置 seed / 离线 / 升级 — PASS

| 项 | 结果 |
|---|---|
| 全新数据 + 飞行模式冷启动 | PASS：`seed builtins written=[edible,…,sunny] unchanged=[]` 在 loadUrl 前；`boot scripts=6 url=chrome-error://chromewebdata/`；屏幕“页面加载失败 / net::ERR_NAME_NOT_RESOLVED（错误码 -2）/ 请检查网络后重试。[重试]”，**无首次下载脚本层**（`26/27`）。 |
| 离线种子 DB | PASS：6 脚本 installed=1 enabled=1、requires 6 行（1/3/2）、user_version 2、bundle_hash 全非空、mwitools code==asset；script_values 1→页面加载后 383（`28_121_offline_fresh_seed.db`）。 |
| 恢复网络 → 重试 | PASS：页面加载成功；`boot scripts=6`；6 脚本 start/ok；0 scriptError。 |
| seed 幂等 | PASS：重启后无 `seed builtins` 日志（仅写非空才打印，written 空即 no-op）；scripts+requires 快照哈希重启前后完全一致 `a5ebce1c…`，script_values 383 不变。 |
| 1.1.6→1.2.1 升级 | PASS：见上（sunny enabled=0、script_values 427 保留、内置覆盖）。 |
| 首次 pm clear 后系统通知权限对话框 | 出现 `Allow 银河奶牛放置 to send you notifications?`，本轮点 Don't allow；FGS 仍 isForeground=true（通知记录因无权限不显示）。之后 `pm grant POST_NOTIFICATIONS` 后 1001 正常。 |

## B. 版本检查“仅提醒” — PASS

在线 MWITools metadata 在本轮测试中由 26.4.27 变为 **26.4.28**（真实线上数据会变）；以下流程两种版本都走过，文案/逻辑一致：

| 项 | 结果 |
|---|---|
| 自动检查发现更新 | `update-available AvailableUpdate{id='mwitools', currentVersion='26.4.25', latestVersion='26.4.27'}` → `Script update reminder shown for MWITools 26.4.25 → 26.4.27`；prefs `update_notified_signature=mwitools@26.4.27`。 |
| 通知 1002 结构 | id=1002，channel **mwi_updates**，importance 3，AUTO_CANCEL；android.title=**发现脚本新版本**；text=“MWITools 26.4.25 → 26.4.27 有新版本。仅提醒，未自动下载或更新脚本；当前已安装脚本保持可用。”；contentIntent=PendingIntent `startActivity`（无 extra）；**actions 无**（`NotificationHelper.java` 无 addAction，`dumpsys notification` 记录无 action 字段；通知栏 UI dump 只有标题/正文，无任何按钮，`08/09`）。 |
| 点击通知 | 通知栏内点“发现脚本新版本”→ `topResumedActivity=com.lgz.mwishell/.MainActivity`；清 logcat 后 `pageBoot` 计数 **0**；点击前 CDP 设的 `window.__qa121Marker` 仍在，href 未变 → **没有 reload / 没有 EXTRA_RELOAD**。 |
| 同批重复检查不重复弹 | 再手动点“检查脚本更新”：log `Script update reminder already shown for this batch; skipping`；1002 无新增；Snackbar“发现 1 个脚本有新版本（仅提醒，不会自动更新）”（`10`）。 |
| 无更新 → 已是最新 | 把 DB mwitools version 临时改 26.4.27（=线上）→ 手动检查：log `No available script updates; cleared reminder state`；prefs signature 置空；1002 被取消（只剩 1001）；Snackbar **所有脚本均为最新版本**（ui dump 文本 `13_121_all_latest_text.txt`；`12` 为 Snackbar 消失后的补拍）。 |
| 版本改回 26.4.25 → 再提醒 | 手动检查 → update-available → reminder shown → 1002 再次出现、signature 重新写入（重新 arm 正常）。 |
| 再改回 26.4.27 → 取消旧通知 | `cleared reminder state`；prefs signature 空；dumpsys 通知只剩 1001（旧 1002 确实 cancel）。 |
| errors 安全 | 飞行模式下手动检查：Snackbar **有 6 个脚本检查失败**（ui dump 19:37:33，`21_121_errors_text.txt`；含“查看脚本” action，`20` 为消失后补拍）；DB 未变（mwitools 26.4.25 / script_values 427）；无 FATAL/scriptError。首次等待约 3 分钟（6 个 meta 串行 + connect/read 超时），无异常。恢复网络后正常。 |
| 脚本管理弹窗 | 点“检查版本”后：状态行 `发现 1 个脚本有新版本（仅提醒，不会自动更新）`；MWITools 行 `发现新版本：26.4.25 → 26.4.27（仅提醒，不会自动更新）`（在 版本/来源 之间）；底部按钮只有 **重新载入 / 关闭 / 检查版本**（等宽）；无下载/应用按钮（`16/17/18/19` 截图+UI XML）。 |
| DB code 不变 | 检查只写 lastCheckedAt/availableUpdates，未改 code/version（版本仅为我为测试而手动 SQL 改的值；code 仍 == asset，无 saveInstalled）。 |
| 静态“只查 meta” | `MetaUpdateChecker.check()` 只 `fetcher.fetch(metaUrl)`；`downloadUrl` 只作为 `recordCheck` 的 bookkeeping 传入、不 fetch；`saveInstalled` 在 main 源码只被 `BuiltinSeeder` 调用（grep）。JUnit MetaUpdateCheckerTest 亦断言不会请求 downloadURL。 |
| 权限竞态（授权后） | pm clear 后点 Don't allow（未授权）→ 之后 `pm grant POST_NOTIFICATIONS` → 手动检查 → `update-available 26.4.25→26.4.28` → reminder shown → 1002 出现、signature=mwitools@26.4.28。 |

## C. MWITools 合成 harness（独立重跑，1.2.1 APK 解压 asset）— PASS

`MWI_TOOLS_PATH=/private/tmp/mwi-121-assets/assets/scripts/mwitools.user.js`（sha 98520cf0…，即 1.2.1 APK 内字节）：

- `/private/tmp/mwi-ui/harness.cjs`（`22`）：DPS 入口是战斗 tabs 中出警/分赃后的 `Button_dps__custom`（`dpsTab exists: true`, `aria-expanded:false` → 打开后 true），无 `titleEl` / 语言切换 / 复制按钮；DPS 模式显式 `Total DPS` + 总伤害/用时 + 技能分项（auto、maim 直伤、dot:/abilities/maim、unattributed），历史视图同样有；graph 与 DPS 互斥（graph 时 players/summary display:none，切回 DPS 恢复，aria-pressed 一致）。
- `harness_cart.cjs`（`23`）：初始 `handle.hidden=true` inline display:none；加购后显示；清空（0 项）后 hidden 且 drawer 关闭 aria-expanded=false；再加购恢复显示；`has hidden css rule: true`。
- `/private/tmp/mwi-dps-attrib/harness.cjs`（`24`）：S1–S15 与预期一致（maim DoT 归 `dot:/abilities/maim`；late tick / monster action 同帧 / 两 maim staggered 正确；唯一 parry 候选及 weapon fallback → parry 归因；两候选/未知等反例 → orphan；S15 歧义 dot+parry → orphan）。
- `/private/tmp/mwi-dps-attrib/guild-tests.cjs`（`25`）：G1–G6 与预期一致。

**限制**：这些是 jsdom + 合成战斗消息向量，**未登录真实游戏、未在真实 React 游戏 DOM / 真实 WebSocket 战斗消息**中验证；app 未登录页无 `.GamePage_*` DOM，无法在真实页面观察到 DPS tab / 购物车 host（同上）。

## D. 回归 — PASS

| 项 | 结果 |
|---|---|
| 长按 guard | CDP：`#mwi-shell-no-select-style` 存在、`__mwiShellLongPressGuardInstalled=true`；h1/body `userSelect:none`，input `text`；长按首页标题后 `getSelection()==''`（`30/31`）；dispatch selectstart / contextmenu 均返回 false 且 `defaultPrevented=true`。 |
| 暗色 / 系统 light | `cmd uimode night` = no；冷启动截图页面/主题暗（`29/35/37/40`）。 |
| 状态栏/导航栏 | `statusBars visible=false`、`navigationBars visible=true`（`41`）；下拉通知栏后状态栏短暂显示，稍后自动隐藏（BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE，非回归）。 |
| 顶部/底部安全区 | 顶部页面 y=126（48dp）；手势：页面 bottom=2339，nav top=2337。切三键：nav frame [0,2274][1080,2400]（48dp），页面 bottom≈2276 → auto 48 生效；恢复手势后回 2339。 |
| 下拉触发区 | 带外 y=546 下拉不展开（top 仍 126）；带内 (540,178) 下拉展开 top=431（`32`）；BACK 先收起更多菜单、再收起下拉回 126。 |
| 更多菜单 | 8 项：检查脚本更新 / 脚本菜单 / 保活状态与电池优化 / 顶部安全区 / 底部安全区 / 下拉触发区 / 退出游戏 / 关于（`33/34`）。 |
| 脚本弹窗 | 等宽按钮 重新载入 / 关闭 / 检查版本；开关/滚到底可见（`16/18`）。 |
| 静默通知 / FGS / WakeLock | 授权后：1001 `mwi_keepalive_silent` importance 2；`isForeground=true foregroundId=1001 types=0x40000000`；`PARTIAL_WAKE_LOCK 'mwi:keepalive'` 持有。未授权冷启动（pm clear 后 Don't allow）：FGS 仍 isForeground=true（通知被系统抑制，无 1001 记录，符合 Android 13+ 行为）。 |
| 6 脚本 + 无错误 | release 冷启动：`boot scripts=6`、mwitools start/ok v26.4.25、0 scriptError / 0 FATAL。 |
| onNewIntent reload | `am start --ez com.lgz.mwishell.RELOAD true`（Activity already top → onNewIntent）→ `pageBoot` 计数 1 → boot scripts=6 → mwitools ok。 |
| 双 BACK 退出 | 两次 BACK（间隔 1s）→ topResumedActivity=NexusLauncher，pid 空，Service 无 isForeground（已退出），无 FATAL。 |
| release 冷启动 | 安装 `dist/mwi-shell-1.2.1.apk`（vc13）→ 冷启动：`boot scripts=6`、mwitools start/ok、guard/MWITools/__MWI_DPS 仍在（`36/37`，截图 37 加载完成后）。 |

## 未验证 / 残余风险（如实）

- **未登录真实游戏 / 真实战斗**：无游戏账号，未验证登录后 MWITools 真实 UI 挂载（procurement host、DPS tab）、真实 WebSocket 战斗消息下的归因与 DPS 汇总；C 的 harness 是合成向量。
- 30 分钟后台定时检查 / 跨进程去重未实测（同 finishRefresh 路径，runtime 也未测）。
- seed 失败路径（坏 asset / sha 校验失败）只在 JUnit 覆盖，未在 app 内破坏性实测。
- 通知点击实测一次（26.4.27 批次，从通知栏点击）；点通知后回到 MainActivity 无 pageBoot、CDP marker 保留。
- 网络恢复后首次重试曾短暂出现系统 “Webpage not available”，随后加载成功；未判定为回归。
- 三键导航切换时页面被重新加载（配置变化）并正常 load；仅短时验证边界（nav 2274/页面 bottom≈2276），未重复全套三键流程。

## 测试后状态

- **release 1.2.1（versionCode 13）已安装并运行**（`versionName=1.2.1`）；emulator-5554。
- 系统 light（night=no）、gesture mode2、font_scale 1.0、wm 1080×2400、airplane off；statusBars 隐藏 / navigationBars 可见；三键 overlay 已 disable、gestural enabled。
- 当前数据为 pm clear 后全新 seed（6 脚本 enabled、script_values 383），并已做一次手动检查→通知 1002 + signature `mwitools@26.4.28`（测试后留）。
- 证据 43 个文件在 `docs/qa/evidence/addendum121/`；1.2.0 FAIL 证据在 `addendum120/`；1.1.6 长按验收在 `ADDENDUM-1.1.6.md`。
