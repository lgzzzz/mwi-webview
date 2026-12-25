# 1.1.5 最终验收 addendum — 始终暗色 + 三键图标平台限制 + 1.1.4 未测项回归

日期：2026-12-24 16:55–17:40 · QA：qa · 证据：`docs/qa/evidence/addendum115/`
**结论：PASS**（1.1.5，versionCode 10，release 冷启动实测）。1.1.4 因“浅色系统+三键 nav 图标深灰 1.87:1”判 FAIL；最终用户/lead 裁定：不做系统判断，**App 始终暗色**，三键图标恢复系统默认处理，该浅色组合按**平台限制**记录、不判 FAIL。1.1.5 按最新口径（无主题三档、无主题入口、菜单 8 项）验收通过。

## 0. 构建与静态

- release `dist/mwi-shell-1.1.5.apk`：5,223,572 B，sha256 `5ec3026a35525c5ce8364ff01b7a26452aaf73d124243425f65727bb1db9e04f`。
- debug `dist/mwi-shell-1.1.5-debug.apk`：6,422,050 B，sha256 `f4979bd4393f5e00ec46f2eecd9196b05f8e681fe582d20f178478b307ab26e5`。
- aapt2：versionCode **10** / versionName **1.1.5**；minSdk 26 / targetSdk 35；同证书 `a60581…41a8`（v2 OK）；release 非 debuggable；assets 仅 `mwi-bootstrap.js`；`docs/qa/apk_static_check.mjs --apk dist/mwi-shell-1.1.5.apk` → **0 failures**（`docs/qa/evidence/addendum115/apk_static_115.txt`、`package_version.txt`）。
- release 安装 + 浅色系统冷启动：`boot scripts=6`、UI 首节点 [0,126][1080,2339]（top auto 48dp / bottom auto 24dp），loading 与主界面均暗色（`15_release_coldstart_light_loading.png`、`16_release_coldstart_light_main.png`；顶部 #0B1730 采样 (11,23,48)）。

## 1. 1.1.4 FAIL 与 1.1.5 口径

- 1.1.4：浅色系统主题 + 三键导航（`navigation_mode=0`，nav frame [0,2274][1080,2400]）→ nav 底 #12192A，图标最多色 #44464F，对比 **1.87:1**；**force-stop 冷启动同样**（`addendum114/08_threebutton_coldstart.png`）；深色系统主题下 #C5C6D0 on #12192A，**10.32:1** 正常（`addendum114/09_threebutton_night_yes.png`）。→ 判 FAIL。
- 1.1.5：runtime 恢复系统默认对比度处理（去掉 `setNavigationBarContrastEnforced(false)` / 自定义 setNavigationBarColor，无系统判断/无 fallback）；`App.onCreate` 无条件 `AppCompatDelegate.setDefaultNightMode(MODE_NIGHT_YES)`。用户最终要求“始终暗色、简化”；**系统 light + 三键仍 #44464F on #12192A（1.87:1）→ 平台限制，不判 FAIL**；系统 dark + 三键 #C5C6D0 (197,198,208) on #12192A → **10.32:1** 正常；手势 pill 白色正常。runtime 还以系统 Camera 同组合为对照（其报告；QA 未复测）。
- 1.1.5 实测复验（浅色系统，3 键）：`08_threebutton_light_system.png` 采样 nav 区主色 (18,25,42)、图标 (68,70,79) 1.87（同 1.1.4，符合“平台限制”口径）；`09_threebutton_dark_system.png` = (197,198,208) 10.32；`10_dark_system_loading.png`、`11_dark_system_main.png`（系统 dark 冷启动仍暗）。（1.1.5 的 3 键模式下导航栏可见、页面底 2274 在 nav 上方也复验过）。

## 2. 始终暗色（1.1.5 新）

| 项 | 结果 | 证据 |
|---|---|---|
| 系统 light 冷启动 → 默认暗色 | PASS：loading 暗 surface；主界面暗；UI top safe 仍 #0B1730 深蓝垫 | 01/02（1.1.5 debug）、15/16（release） |
| 系统 dark 冷启动 → 暗色 | PASS（仍暗）| 10/11 |
| 无主题入口/三档 | PASS：menu_main 只有 8 个 item（无 action_theme）；无 theme 设置入口/对话框；`ThemeSettings.java` 已删 | 静态 + `02`/菜单 UI |
| 暗色下各表面可读 | PASS（截图）：pulldown 托盘暗紫+浅字；底部安全区 sheet 深色（06）；顶部安全区 sheet（07）；下拉触发区 sheet（05）；脚本 Dialog（12，深色 surface、红底提示白字、开关/按钮浅紫）；更多菜单（1.1.5 暗色，07? `05` 前；实测 8 项在暗色菜单）| 05/06/07/12 截图 |
| 菜单 8 项 | PASS：检查脚本更新 / 脚本菜单 / 保活状态与电池优化 / 顶部安全区 / 底部安全区 / 下拉触发区 / 退出游戏 / 关于 | 1.1.5 UI dump |

## 3. 下拉触发区（1.1.4 未测 → 1.1.5 完整实测）

prefs `mwi_pulldown_trigger` / `height_dp`（默认 96，24–240，独立）。

- 默认 96dp 带（S=48dp → 页面 top 126px，带 y=126..378）：y=178 下拉 → 展开（top 431，`03_pulldown_96band_inside.png`）；y=546（带外）→ **不展开**（top 仍 126，`04_trigger_outside_96_no_open.png`）。
- 改 ~159dp：带 y=126..543 → y=536 展开；y=704 不展开（实测）。
- 改 24dp：带 y=126..189 → y=336 **不**展开；y=178 展开（实测）。
- `恢复默认` → 96（UI + prefs 文件 `height_dp=96` 实测）；**force-stop + 重启**后 159 仍生效（y=400 展开、y=704 不展开）→ 持久化 PASS。
- Sheet：触发区 96 dp 预览、说明、从游戏页面顶部（顶部安全区下方）起算覆盖屏幕全宽、触发区高度、24–240dp、96 dp 数值、24dp/240dp 端点、恢复默认、完成；深色可读（05、ui_trigger_sheet_96.xml）。
- 带外不误触；atTop 未到顶不触发沿用 1.1.2 修复（本轮 1.1.5 未重复 inner-scroll 测试，1.1.2/1.1.3 已 PASS，代码未变）。

## 4. 底部安全区 / 导航栏（1.1.5 回归）

- 手势 mode2 默认：root 清 prefs 后 top auto 48dp、bottom auto **24dp** → web_container [0,126][1080,2339]（= nav top 2337，页面底在 nav 上方）；`statusBars visible=false`、`navigationBars visible=true`（frame 2337..2400）。
- 手动 80dp：slider → 完成 → container [0,126][1080,2190]；prefs `auto=false, manual_dp=80`（1.1.4 已测）；1.1.5 再次「80 dp → 2190」通过（17:24 实测）。
- 恢复自动 → 24dp → container 2337（1.1.5 实测）。
- 顶部安全区 0dp → container top 0；force-stop 重启后 top 仍 0（持久化，1.1.5 实测）；再「恢复自动」→ 48dp → top 126。
- 三键 mode0：auto = **48dp** → container [0,126][1080,2274]（nav top 2274）；切 mode 后自动重算；切回手势 24dp。三键下 sheet `完成` 底 2237 < nav top 2274（不遮）。
- 顶部/底部独立 prefs：`mwi_top_safe_area`、`mwi_bottom_safe_area`、`mwi_pulldown_trigger` 三文件；互不影响。
- 手势 nav pill 白色正常；状态栏隐藏；系统 back 键可用（双 back 退出实测）。

## 5. 其他回归（1.1.5）

| 项 | 结果 | 证据 |
|---|---|---|
| 6 脚本注入 | PASS：`boot scripts=6`（release cold start 及 debug）| logcat |
| 脚本管理 Dialog | PASS：三按钮 `scripts_btn_reload` [89,2015][382,2141] 293px、close [392..686] 294、check_update [696..990] 294（gap 10/10）；6/6；滚到底 Sunny `last_checked` [84,1805][995,1853] 在 scroll [84,625][995,1940] 内；tap 行文字 6/6→5/6→6/6 | 12 截图、ui_script_dialog_115.xml |
| Snackbar 不遮 | PASS：关闭弹窗后 snackbar「脚本开关已保存，重新载入后生效」[63,2146][804,2274]，action「重新载入」[825,2147][1038,2273]；底 2274 < nav top 2337 | 13_snackbar_after_toggle.png / dump |
| IME 时页面在键盘上方 | PASS：CDP `prompt('QA IME test')` → 系统输入框+键盘 mInputShown=true，IME frame top=1517 → `dumpsys activity top` pulldown_container 0,126-1080,1517（底=IME top）；web 内容随之上移；之后 Cancel | 14_js_prompt_ime.png、ui_js_prompt_ime.xml |
| onNewIntent RELOAD | PASS：`am start --ez com.lgz.mwishell.RELOAD true` → pageBoot / boot scripts=6 | logcat 17:33:21 |
| 双 back 退出 | PASS：两次 BACK（1s）→ `Explicit exit…`，pid 消失、service 停止 | logcat 17:32:43 |
| 静默通知 / FGS / 锁 | PASS：`mwi_keepalive_silent` mOriginalImp=1 / 有效 2（系统 FGS 调整）、1001 无 actions、title 银河奶牛放置 / text 点击返回游戏、sound=null；`isForeground=true foregroundId=1001 types=0x40000000`；PARTIAL_WAKE_LOCK + WifiLock 持有 | notification_115.txt |
| 状态栏隐藏/导航栏可见 | PASS：`statusBars visible=false`、`navigationBars visible=true`（手势/三键）| dumpsys |
| 顶部安全区自动 48 / 0 可设 / 与下拉共存 | PASS：top 48→126；0→0；展开 top 431（S=48）和 0 时均 431（总 gap 164）| 1.1.4 数据 + 1.1.5 top 0 实测 |
| 下拉展开/收起 | PASS（1.1.5）：展开 top 431；BACK 收起；点空白/上滑/点页面在 1.1.3/1.1.4 已过（代码未变） | 1.1.5 展开/收起的 top 值 |

## 6. 未测 / 残余风险

- **浅色系统 + 三键**：图标 #44464F on #12192A 1.87:1（平台限制；按 lead/用户最新口径不判 FAIL）。系统 dark + 三键、手势 pill 正常。
- 未重测（代码未变，1.0.x/1.1.3 有过 PASS）：最近任务划掉、renderer 崩溃、30 分钟周期检查、旋转运行时、脚本菜单命令 invoke、GM 值语义等。
- 底部安全区 120dp 端、恢复自动后的导航模式重算细节（已验 auto 24/48 与切换）、`bottom 80` 的 1.1.5（1.1.4 测过 80 → 2190；1.1.5 重测了一次 80 → 2190 通过）。
- 页面 console 每次加载仍有一条 `Unexpected end of JSON input`（非 MWIEngine scriptError；6 脚本 ok；1.0.x 起既有）。
- 屏幕顶部 content 进入状态栏/cutout（用户要求“尽可能全屏”的取舍）。
- 模拟器 Android 15/API35 + WebView124；其他版本未测。

## 7. 测试后模拟器状态（已恢复）

- navigation_mode=**2**（gesture；threebutton overlay 已 disable）、`cmd uimode night` = **no**（原始 light）、wm size 1080x2400、font_scale 1.0。
- 安装的最终包：release 1.1.5（versionCode 10）；prefs（来自 debug 测试，release 覆盖后保留）：top `auto=true→48`、bottom `auto=true→24`、trigger `height_dp=96`。
- 1.1.4 证据保留在 `docs/qa/evidence/addendum114/`，1.1.5 最终证据在 `docs/qa/evidence/addendum115/`。
