# 1.1.4 验收 addendum — 底部安全区 / 保留导航栏 / 下拉触发区

日期：2026-12-24 16:36–16:55 · QA：qa · 证据：`docs/qa/evidence/addendum114/`
**结论：FAIL（已被 1.1.5 取代）** — 核心功能大多 PASS，但浅色系统主题下三键导航图标深灰低对比（1.87:1）→ 用户要求修复（1.1.5 加夜间主题默认并修图标）。

- release `dist/mwi-shell-1.1.4.apk` 5,223,180 B sha256 `5a1d7d73c57d675ab5f86dd6a0d8f22442a26a8acb53b67b319cade546578eb6`；debug 6,421,522 B `92fdccb4dc469b3e484e615c4bec3fde6d5f0ff2f002a459c792c1ed05642852`；versionCode 9 / versionName 1.1.4；`docs/qa/apk_static_check.mjs` 0 fail；v2 同证书。
- 环境：emulator-5554 / API35 / WebView124 / 1080×2400 / font_scale 1.0。测前 reset `mwi_top_safe_area`、`mwi_bottom_safe_area`、`mwi_pulldown_trigger` prefs（用 debug run-as 删除，脚本数据保留）。

## PASS（1.1.4 实测）

| 项 | 结果 | 证据 |
|---|---|---|
| 默认（prefs 清空，手势 mode2）：top auto 48dp → 126px；bottom auto 24dp；nav 可见 | PASS：`pulldown_container`/`web_container` = **[0,126][1080,2337]**（= nav top 2337）；`navigationBars visible=true`、`statusBars visible=false`；截图 01 | ui_default_gesture.xml, 01_default_gesture_defaults.png |
| 默认导航栏为手势条，24dp | PASS | nav frame [0,2337][1080,2400] (63px) visible=true |
| 三键 auto = 48dp | PASS：启 threebutton → nav_mode=0、nav frame [0,2274][1080,2400] visible=true；container = [0,126][1080,2274]；sheet 推荐 48 dp、range 48–120dp、预览显示 ◁○□ | ui_threebutton_auto48.xml, 06_threebutton_bottom_sheet.png |
| 手动 80（手势） | PASS：slider 拖到 80 dp → 完成 → container 底 2190（2400−210）；prefs `auto=false, manual_dp=80`；截图 04 | ui_bottom80_gesture.xml, 04_gesture_bottom80.png |
| 手动 ~80（三键）| PASS：三键 sheet 滑块选中 79dp → 完成 → container [0,126][1080,2193]（=2400−207）；sheet 的「完成」底 2237 < nav top 2274，未被导航栏遮 | 07_threebutton_bottom80.png, ui_threebutton_sheet_auto48.xml |
| auto 开关切回 | PASS：底部 sheet 开 auto switch → value 24 → prefs auto=true（manual 保留 80）| 见下; texts 截图 |
| 切回手势 manual 保留 | PASS：从三键切回 gesture（nav frame 2337）后 manual 79 仍生效 → container 底 2193（min 24 不覆盖 79）| uiautomator 查询 |
| 更多菜单 8 项 | PASS：检查脚本更新/脚本菜单/保活状态与电池优化/顶部安全区/底部安全区/下拉触发区/退出游戏/关于 | 02_more_menu_8items.png |
| 底部安全区 sheet 控件 | PASS：标题、说明、实时预览（安全区 24 dp、系统导航栏（手势条）/三键 ◁○□）、底部留白高度、24 dp 大数值、24–120dp、24dp/120dp 端点、含系统导航栏、自动适配导航栏 / 圆角 / 挖孔、推荐 24 dp、自动说明、恢复自动、完成 | 03_bottom_sheet_gesture_auto24.png, ui_bottom_sheet_auto24.xml |
| 脚本 6 注入 | PASS | logcat boot scripts=6 |
| 顶部安全区默认 auto 48dp | PASS：top=126（预置 prefs 已清）| ui_default_gesture.xml |

## FAIL — 浅色系统主题三键导航图标深灰 (contrast 1.87:1)

- 1.1.4 debug，threebutton overlay（navigation_mode=0），浅色系统主题（`cmd uimode night` = no）：
  - 热切三键后：`05_threebutton_auto48.png`、`07_threebutton_bottom80.png` nav 区主色 (18,25,42)=#12192A，图标最多色 **(68,70,79)=#44464F**；W3C 对比度 **1.87:1**。
  - **force-stop 冷启动后**（16:45）：`08_threebutton_coldstart.png` 同样 1.87:1（icon #44464F）→ 不是 hot switch 的一次性问题。
  - 像素量化脚本：`docs/qa/png_sample.py`（PNG 解码采样/相对亮度对比）。
  - 深色系统主题（`cmd uimode night yes`）：图标 (197,198,208) on (18,25,42) → **10.32:1** 正常（`09_threebutton_night_yes.png`）。即浅色主题时 `setAppearanceLightNavigationBars(false)` 没生效/被主题覆盖。
- 用户可见影响：浅色主题下底部三键暗到几乎看不清。**FAIL**。runtime/lead 确认，1.1.5 修（+新增夜间主题默认）。

## 本轮未及做（转入 1.1.5 验收）

- 下拉触发区 96/160/24 边界测试、触发区 sheet 控件/恢复默认/持久化（1.1.4 已实现，但本轮把时间用于底部安全区/三键图标，尚未测 → 1.1.5 必测）。
- IME / Snackbar 插入；浅色主题下的其它表面；主题切换（1.1.5 新功能）。
- 回归：双 back 退出、onNewIntent reload、边缘状态栏唤出等在 1.1.3 已测（1.1.4 代码未改那部分）；1.1.5 将再确认。

## 当前状态（交接）

- 模拟器曾处于：three-button（mode0）、`cmd uimode night yes`、1.1.4 debug 运行。等待 runtime 修 1.1.5 时暂停；1.1.5 验收结束需恢复：night mode **no**（原始状态）、navigation_mode=2 手势、font_scale 1.0、wm 1080x2400、关闭 threebutton overlay。
