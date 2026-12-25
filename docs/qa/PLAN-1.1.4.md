# 1.1.4 验收准备（底部安全区 + 保留系统导航栏）

## 导航模式切换（已实测可用，2026-12-24 16:10）

```sh
source tools/android-env.sh; export HOME=/private/tmp/qa-home
adb -s emulator-5554 shell cmd overlay enable  com.android.internal.systemui.navbar.threebutton
#   → settings get secure navigation_mode = 0; navigationBars frame=[0,2274][1080,2400] (126px = 48dp)
adb -s emulator-5554 shell cmd overlay enable  com.android.internal.systemui.navbar.gestural
adb -s emulator-5554 shell cmd overlay disable com.android.internal.systemui.navbar.threebutton
#   → navigation_mode = 2; navigationBars frame=[0,2337][1080,2400] (63px = 24dp)
```
- 两种 overlay 都 enable 时 navigation_mode 跟随最后启用的那个；测完务必 disable threebutton（否则可能留了两者 enabled）。
- 当前状态：navigation_mode=2（手势），font_scale=1.0，wm size 1080x2400。
- 1.1.3（旧 build）会 hide 所有 system bars（nav visible=false）；1.1.4 应只 hidden statusBars，nav 始终 visible。

## 1.1.4 验收清单

1. 通知/FGS 回归（引用 1.1.3）：渠道 `mwi_keepalive_silent`（后台运行）mOriginalImp=1→有效 2；1001 无 action、title 银河奶牛放置、text 点击返回游戏；FGS isForeground=true foregroundId=1001 types=0x40000000；PARTIAL_WAKE_LOCK/WifiLock；导航栏可见时这些仍成立。
2. 导航栏可见：
   - 手势模式：`dumpsys window` navigationBars visible=true（frame 2337..2400，63px=24dp）；statusBars visible=false（除非边缘唤出后 4s 回 false）。
   - 三键模式（overlay enable threebutton）：navigationBars visible=true、frame 2274..2400（126px=48dp）、back/home/recents 可见可点；截图。
   - 顶部边缘下滑仍可临时唤出状态栏，之后自动隐藏；系统导航手势仍可用（Home 回桌面 / 返回）。
   - 导航栏图标浅色/深色底可见（浅色系统主题截图）。
3. 底部安全区：
   - auto 手势 = max(nav 24dp, 圆角 ~10dp, cutout bottom) = 24dp；三键 = 48dp。
   - web/页面 bounds 底边 = 屏高 − bottom padding ≤ navigationBars top；页面不伸到导航栏下。
   - 更多菜单 7 项：检查脚本更新 / 脚本菜单 / 保活状态与电池优化 / 顶部安全区 / 底部安全区 / 退出游戏 / 关于。
   - 底部安全区 sheet：标题、说明、实时预览（含导航栏示意、安全垫）、底部留白高度 + 数值、滑块（下限=nav 24/48，上限 120）、推荐值、自动适配 switch、恢复自动、完成；及时生效；改 80dp → 页面底边上移/高度减小。
   - 持久化 + 导航模式切换后 auto 重算、手动值不低于 nav 下限；与顶部安全区独立 prefs。
   - 顶部安全区回归：auto 48→top 126；0→top 0；展开 gap=164；S=48/0 共存。
4. 下拉操作区回归：atTop 未到顶不误触（inner scroll），顶部下拉 164 展开、三按钮/更多 7 项、收起路径。
5. 脚本弹窗回归（快速）：三按钮等宽 293/294/294 gap10/10、开关/整行 toggle、滚到底。
6. 6 脚本注入、onNewIntent reload、双 back 退出、状态栏保持隐藏。
7. IME：JS prompt/sheet 输入 → 页面在键盘上方；Snackbar 在导航栏上方（若不可触发则注明未测）。
8. 静态：release 哈希/大小/versionCode 9/1.1.4、v2 同证书、assets 无脚本、apk_static_check 0 fail。
9. 结束恢复：gesture mode 2、font_scale 1.0、wm size 1080x2400、hide threebutton overlay。

## 证据

`docs/qa/evidence/addendum114/`；报告 `docs/qa/ADDENDUM-1.1.4.md`。

## 追加：下拉触发区（task-21 rev3）

- 触发带：全宽、从**游戏页面顶部（顶部安全区下方）**起算，高 24–240dp，默认 96dp，独立持久化；只有页面 atTop 且手势起点在带内才展开；带外不展开也不拦截网页交互；已展开的收起不受限。
- 菜单 8 项顺序：检查脚本更新 / 脚本菜单 / 保活状态与电池优化 / 顶部安全区 / 底部安全区 / 下拉触发区 / 退出游戏 / 关于。
- 坐标（S=48dp=126px，页面 top=126px）：
  - 默认 96dp=252px → 带 y=126..378；带内 20dp≈y=178、80dp≈y=336；带外 160dp≈y=546。
  - 改 160dp → 带 y=126..546（y=400 内可触发，y=650 不可）。
  - 改 24dp → 带 y=126..189（y=178 可触发，y=336 不可）。
- “下拉触发区” sheet：标题/说明/预览带/滑块 24–240 + 数值/说明“从游戏页面顶部（顶部安全区下方）起算，覆盖屏幕全宽”/恢复默认/完成；即时生效+持久化。
- 验证：默认/160/24；重启保持；带外不拦截（页面可正常交互——atTop 时 down 只 no-op）；与 top/bottom safe/nav 共存；菜单 8 项。
