# 1.1.3 回归验收 addendum（下拉操作区 / 顶部安全区 / 静默保活 / 脚本管理弹窗修复）

日期：2026-12-24 14:44–16:05 · QA：qa · 证据：`docs/qa/evidence/addendum110`（1.1.0）、`addendum111`（1.1.1）、`addendum112`（1.1.2）、`addendum113`（1.1.3）。
**最终验收版本 = 1.1.3（versionCode 8）。** 1.1.0/1.1.1/1.1.2 是被替换的中间构建（每次都在 QA 找出的 FAIL 上迭代修复）。

## 0. 结论

**1.1.3 PASS**（含本轮 4 个新需求：极简静默保活通知、顶部安全区 0–120 可调、页面顶部下拉操作区、脚本管理弹窗修复）。过程中发现并已修复 3 个 FAIL（1.1.0 手势不触发 → 1.1.1 修；1.1.1 未到顶误触 → 1.1.2 修；1.1.2 脚本弹窗两问题 → 1.1.3 修），最终 1.1.3 全部复验 PASS。

- 最终 release：`dist/mwi-shell-1.1.3.apk`，5,195,200 B，sha256 `67dbc4c330c42878d1629e1e3826e07d34fb3755aa9385aee8d3d606cc913b10`；v2 签名，证书 SHA-256 `a6058156696a48487e89be30ae0e6a6a69d7a6312a91beceb29bbcab0bb541a8`（同 1.0.x）；aapt2 versionCode 8 / versionName 1.1.3；非 debuggable；assets 仅 `mwi-bootstrap.js`；`docs/qa/apk_static_check.mjs` 0 failures。
- debug：`dist/mwi-shell-1.1.3-debug.apk`，6,391,952 B，sha256 `b1efd10986cb792db9456e2187e0c436447a1075c1823078ebf31b9f2bb7cf7b`。
- 环境：emulator-5554，AVD mwi_api35，Android 15 / API 35 arm64，WebView 124.0.6367.219，1080×2400（2.625 px/dp）。
- 自动化：22 JUnit + 16 Node（builder/engine 报全过）；QA 的 `docs/qa/apk_static_check.mjs` 对 1.1.3 0 fail。
- 未改产品代码；只写 docs/qa/**。

## 1. 静默保活通知（含 IMPORTANCE_MIN 实测）

| 验收点 | 结果 | 证据 |
|---|---|---|
| 新渠道 `mwi_keepalive_silent`，名「后台运行」（不叫“后台保活”）| PASS | `dumpsys notification`: mId='mwi_keepalive_silent', mName=后台运行 |
| **请求 IMPORTANCE_MIN** | **PASS（请求），系统把 FGS 的有效 importance 提升为 2(LOW)** | channel：`mOriginalImp=1`，`mImportance=2`；record `importance=2`。**这一步是系统对 FGS 通知的调整**（不是 app fallback）；logcat 无 fallback；无 `mwi_keepalive_low` 渠道。FGS 本身正常，见下。|
| 旧渠道删除 | PASS | `mwi_keepalive` mDeleted=true；`dumpsys notification` 有 deleted 记录 |
| 通知极简：无“后台保活”文字、无 action 按钮 | PASS | 1001 record：channel=mwi_keepalive_silent，无 actions 字段（=0 actions），sound=null, vibrate=null, flags 含 ONGOING/NO_CLEAR/FOREGROUND_SERVICE；title=银河奶牛放置，text=点击返回游戏 |
| 静默（无声音/震动/badge/灯）| PASS | mSound=null、mVibrate=false、mShowBadge=false、mLights=false、importance=2(LOW) |
| **FGS 仍成功** | **PASS** | `dumpsys activity services`: `isForeground=true foregroundId=1001 types=0x40000000`（specialUse）；无 fallback 日志；进程持续 |
| WakeLock / WifiLock | PASS | `dumpsys power`: `PARTIAL_WAKE_LOCK 'mwi:keepalive' ACQ…`；`dumpsys wifi`: WifiLock mwi:keepalive-wifi |
| 通知点击回游戏 | PASS | 展开通知栏（Silent 区）点击「点击返回游戏」→ `topResumedActivity=com.lgz.mwishell/.MainActivity`，之后 system bars 仍 visible=false |
| 更新/脚本通知渠道仍在 | PASS | mwi_updates importance=3、mwi_scripts importance=3 都在（应用不删除）|
| 切后台 + 息屏仍不冻结/不重载 | PASS | CDP 1s setInterval：Home 70s → count=70 @70.6s、visibilityState=visible、hidden=false；息屏 30s → count=101 @101.2s、visible；同一 probe（无 reload）；`mWakefulness=Asleep` 时 wake lock 仍 ACQ；PID 不变。`addendum111/cdp_home70.json`、`cdp_screenoff30.json` |
| 通知栏可见（MIN）| PASS | 通知栏 Silent 区显示 银河奶牛放置 / 点击返回游戏（`addendum111/ui_notification_shade.xml`）|

## 2. 顶部安全区（0–120 / auto / 持久化）

- 默认 auto → 推荐 **48dp**：首启（新 prefs 不存在）WebView top=**126px**（48dp），截图见 1.1.0 `01_after_install_default.png`；`top=126` 与 1.0.3 top=0 对比明显。
- 入口：下拉操作区 → 更多 → **顶部安全区**（6 项菜单中的第 4 项，位于 保活状态与电池优化 之后、退出游戏 之前）→ bottom sheet。
- sheet 控件（uiautomator）：标题「顶部安全区」、副标题、实时预览卡（安全区 48 dp / ✓ UI 完整）、「顶部留白高度」、「48 dp」大数值、slider `top_safe_slider`（0dp…120dp 标签）、「示例 48dp」、`top_safe_auto_switch`「自动适配圆角 / 挖孔」、「推荐 48 dp」、「自动 = 圆角 / 挖孔所需最大高度」、「恢复自动」、「完成」。默认值 48。
- slider 拖动/点击：48→46→49→48 实时更新（`top_safe_value` 显示），**无需要按完成**；点击 0dp → top_safe_value 0 dp，点「完成」→ WebView top=[0,0]（`ui_0dp.xml`）；再设 48 → top=[0,126]（截图 06 + prefs）。
- 持久化：SharedPreferences `mwi_top_safe_area`：设 0 → `auto=false, manual_dp=0`；设 48 → `manual_dp=48`；切 auto 开关 → `auto=true, manual_dp=48`；force-stop + 重启 → top 仍 126，页面高度正确（uiautomator 第一个节点 [0,126][1080,2400]）。
- 与下拉共存：S=48 时展开 page top=431（=126 + 304.5px）；S=0 时展开 page top=431 同样 → 总空隙保持 164dp = max(164, S+116)。（S=48→translate 116dp；S=0→164dp）代码里 `updatePulldownOpenGap()` 同公式。
- 「恢复自动」按钮存在并配置点击（代码 `top_safe_restore_auto`）；本轮 QA 直接测的是 auto 开关切换（auto→true，值=推荐 48）——恢复自动按钮的点击未单独执行（同 auto=true 状态）；120dp 端未实际拖到（只拖到 0–49 区间），120 标签/滑块上界在 UI 中存在。
- 观察：0dp 那次「完成」后 1s 截图（`addendum111/05_after_done_0dp.png`）显示状态栏/导航条一度可见；之后 3 次 sheet→完成→+1s 均为 hidden（visible=false）；`dumpsys window` 在 sheet 打开时 bars visible=true、关闭后回到 false。可能是 sheet dismiss 后重新隐藏的瞬时竞态；不能稳定复现，列为残余观察（非日常可见问题）。

## 3. 下拉操作区

- **无底栏**：1.1.x 布局无 MaterialToolbar（无 48dp 常驻底栏）；1.1.0 默认截图底部是游戏内容。
- atTop 自动探针（1.1.1 修复后）：首载/重载 onPageFinished 后写 `runtime atTop=true`（logcat），无需 CDP 手动 setAtTop；swipe 直接展开。
- 手势：在页面顶部向下拖 → 页面下移；拖过约 72dp（平移）松手 → 吸附展开；最终 page top=**431**（=164dp），三枚 56dp 圆钮 + 标签 `重新载入` / `脚本管理` / `更多`（uiautomator desc），页面保持不刷新（无 pageBoot）。rag → 不到阈值回弹（代码 + 交互）；`继续下拉` hint 拖动时显示。
- 收起（全部实测）：BACK、点击面板空白、上滑、点击页面区域 → 均回到 top=126。
- 未到顶不误触（1.1.2 修复后复验 PASS）：MWI 首页滚动在内层 container `div.App_app__3vFLV`（overflow-y auto；scrollHeight 2045 / clientHeight 867；window.scrollY 恒 0）。
  - CDP `.App_app__3vFLV`.scrollTop=600 → logcat `runtime atTop=false`；此时向下 swipe **不展开**（top 仍 126），真实触摸可正常滚动（600→472→55）。
  - 滚回顶部后探针再次 `runtime atTop=true`，再 swipe → 展开（top 431）。
  - 注：MWITools 的 Welcome 引导模态自身拦截滚动（关闭后正常），非 app 问题。
- 三按钮：重新载入（pageBoot，见 1.1.2 `重新载入 → pageBoot`、1.1.3 也验）、脚本管理（打开脚本弹窗 6/6）、更多（6 项菜单，含顶部安全区）均验证。
- 更多菜单项顺序：检查脚本更新 / 脚本菜单 / 保活状态与电池优化 / 顶部安全区 / 退出游戏 / 关于（6 项）。
- 阈值/回弹：代码 `THRESHOLD_DP=72`, `DRAG_DAMPING=0.8`, `OVER_OPEN_DAMPING=0.25`；QA 实测"越过阈值展开/未过回弹"的行为（没逐一量阈值边界）。

## 4. 脚本管理弹窗修复（1.1.3，回应用户反馈）

用户反馈：①“无法关闭插件” ②“最后一个插件的信息有一部分在可视窗口外，窗口已滚到底无法继续滚动”。**在模拟器默认字体下这两点均未能复现**（见下）；按用户真机反馈做了防御性修复（自定义 Dialog + 整行可点 + 高度/滚动布局 + 等宽按钮）并复验。

- 1.1.2 上（旧 AlertDialog）不能复现：tap 第一行 Switch 中心 → `setEnabled edible=false`、summary 5/6、switch checked=false、status 文字；force-stop/重启后仍 5/6（持久化）。默认字体滚到底：Sunny 的 last_checked [102,1788][978,1836] 在 scroll 视口 [102,790][978,1870] 内，完整；font_scale 1.3 同样能滚到底完整显示。
- 1.1.2 确认存在“三按钮不等宽等距”（旧 AlertDialog 默认 ButtonBar）：重新载入 [154..367] 宽 213、关闭 [524..692] 宽 168、检查更新 [713..926] 宽 213；间隙 157/21。
- **1.1.3 修复后**（自定义 Dialog，86% 屏高，list weight）：
  - 三按钮 `scripts_btn_reload` [89,2074][382,2200]（宽 293）、`scripts_btn_close` [392,2074][686,2200]（宽 294）、`scripts_btn_check_update` [696,2074][990,2200]（宽 294）；**间隙 10 / 10 px** → 等宽等距 PASS。
  - 三个按钮功能：关闭 → dialog 关闭；重新载入 → dismiss + pageBoot + `boot scripts=6`；检查更新 → checkUpdatesFromScriptDialog。
  - 开关：tap switch → `setEnabled labyrinth=false`（切 5/6）；**tap 行文字**（迷宫胜率计算器）→ `setEnabled labyrinth=false`、summary 4/6；tap 第三行 switch → 5/6；再 tap 第一行 Switch → 6/6；重开 dialog 仍 6/6（持久化）。关掉→重开→持久化确认。
  - 滚动：scroll 视口 [84,629][995,1999]，滚到底 Sunny 的 last_checked [84,1859][995,1907] 完整在视口内（<1999）。
  - 小屏 + 大字复测（`wm size 1080x1800` + `font_scale 1.3`）：scroll [84,720][995,1428]，Sunny name [84,989][717,1067]、last_checked [84,1281][995,1341] 均在视口内；status [84,1439][995,1495]、按钮 [89,1516][382,1642]/[392..686]/[696..990] 未裁切；按钮仍等宽（293/294/294，gap 10/10）。测试后已 `wm size reset`、font_scale=1.0。
  - 默认字体：`docs/qa/evidence/addendum113/01_dialog_default.png`、`02_dialog_bottom.png`；1.3 小屏：`03_small_dialog_top.png`、`04_small_dialog_bottom.png`。
- 1.1.3 release 冷启动：`versionCode=8/1.1.3`、`pageBoot`/`boot scripts=6`、WebView top=126、`apk_static_check` 0 failure（`addendum113/apk_static_113.txt`、`ui_release_launch.xml`、`05_release_launch.png`）。

## 5. 回归（本轮测过的）

| 项目 | 结果 | 证据 |
|---|---|---|
| 6 个脚本注入 | PASS | logcat `boot scripts=6` + 6×start/ok（1.1.0/1.1.1/1.1.3）；无 scriptError |
| 脚本管理 / 脚本菜单 / 更多菜单 | PASS | 脚本管理 6/6；更多 6 项；脚本菜单入口存在（1.1.1 之前 1.0.x 验证过 combat-bridge 2 条命令 invoke JS alert）|
| onNewIntent RELOAD | PASS | `am start --ez com.lgz.mwishell.RELOAD true` → pageBoot（1.1.1）|
| 双 back 退出 | PASS | 1s 间隔两次 BACK → logcat Explicit exit → pid 无 / service 0 |
| 最近任务划掉 | 1.1.3 本轮未再次成功（inputs flake：`KEYCODE_APP_SWITCH` 在 wm size reset 后未打开 recents，无法 swipe）；onTaskRemoved 代码未改；1.0.x 已验证 PASS | 1.0.x `onTaskRemoved` 实测；本轮 1.1.1 尝试时 adb 短暂断连无结论；1.1.3 代码 `onTaskRemoved` 仍在（grep） |
| 沉浸式状态栏/导航栏 | PASS | 1.1.2 dumpsys `visible=false`（statusBars、navigationBars）；通知点击返回后仍 false |
| 边缘滑动唤出系统栏 | PASS | 1.1.2 top swipe → `statusBars visible=true` → ~4s 后 `false`；截图 `07_edge_swipe_bars.png` |
| 顶部安全区持久化/重启 | PASS | 见 §2 |
| 旋转 | 未运行时测（静态：configChanges 未变）|
| renderer 崩溃 / 30 分钟周期检查 | 未本轮测（1.0.x 静态+代码未变） |
| top-safe 0dn 后系统栏瞬态 | 观察（见 §2）|

## 6. 迭代历史（本轮所有 FAIL 与修复）

| 版本 | 发现 | 状态 |
|---|---|---|
| 1.1.0 (code5, 96e87374…) | 下拉不触发：AT_TOP_PROBE_JS 初始不报（`last` 门控/初始 true 没上报） | 1.1.1 修复（每次 report 都 setAtTop；手势代码复回 1.1.0 的 onIntercept 版本）|
| 1.1.1 (code6, f20bc963…) | **未到顶误触**：页面实际滚 `div.App_app__3vFLV`（overflow auto），window.scrollY 恒 0 → atTop 永远 true；inner scrollTop=600 时 swipe 仍展开（top 431），正常滚动被拦截 | 1.1.2 修复（capture scroll 记录 activeScroller + elementFromPoint 祖先链 + deep scan）|
| 1.1.2 (code7, 59332e40…) | 脚本管理弹窗三按钮不等宽等距（213/168/213, gap 157/21）；用户反馈的“开关关不掉/最后一项裁切”未复现 | 1.1.3 修复（自定义 Dialog、整行可点、list weight=1+Padding）→ 等宽 293/294/294 gap 10/10；小屏+1.3 无裁切 |
| 1.1.3 (code8, 67dbc4c3…) | 本轮最终验收 | PASS |

## 7. 未测 / 残余风险

- 未重新验证：最近任务划掉（本轮输入 flake，1.0.x 已过，代码未改）；renderer 崩溃；30 分钟周期；旋转（静态）；恢复自动按钮单独点击；120dp 端；S=120 时展开总空隙（只有代码公式，实测 S=0/48 均为 164dp）。
- `font_scale 1.3 + wm size 1080x1800` 复测后已恢复 `wm size reset`、font_scale=1.0。
- 真实账号登录/游戏内全功能未测（只到未登录官网首页；6 脚本注入 + MWITools UI + 菜单 + 383+ 条 GM 存储值）。
- IMPORTANCE_MIN 被系统在 FGS 场景调到有效 LOW（`mOriginalImp=1`→`mImportance=2`）；仍然静默无声音/无振动/badge 关；如果以后系统版本允许 MIN 原值，通知会进一步弱化（例如不出现在状态栏），保活靠 FGS+wake lock 不依赖其可见性。
- 每次加载仍有一条页面 console `Uncaught (in promise) SyntaxError: Unexpected end of JSON input`（非 MWIEngine scriptError；6 脚本全 ok，页面正常），1.0.x 起既有观察。
- 顶部安全区 0dp 时 game logo 会被屏幕圆角遮住（设计已知；自动推荐 48dp 可避免）。
- 所有模拟器验证为 Android 15/API35 + WebView124；其他 ROM/版本未验证。

## 8. 证据索引

- `docs/qa/evidence/addendum110/` — 1.1.0：安装/默认 48dp/通知/FGS 证据、notification_min_evidence.txt
- `docs/qa/evidence/addendum111/` — 1.1.1：自动 atTop、pulldown、更多菜单、顶部安全区 sheet、0dp/48dp、prefs、cdp_home70.json/cdp_screenoff30.json、notification shade、05 截图（0dp 后伴随栏）
- `docs/qa/evidence/addendum112/` — 1.1.2：inner scroll 600（atTop=false）、non_top、script dialog 默认/font1.3、开关、edge swipe
- `docs/qa/evidence/addendum113/` — 1.1.3：dialog 默认/小屏、按钮等宽 bounds、release launch、apk_static_113.txt、package_version.txt
- 1.0.x 基线：`docs/qa/REPORT.md`、`docs/qa/ADDENDUM-1.0.1.md`、`docs/qa/ADDENDUM-1.0.3.md`
