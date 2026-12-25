# 1.0.3 快速复验 addendum（顶部 y=0 + 沉浸式全屏 + 底部工具栏）

日期：2026-12-24 14:01–14:05 · QA：qa · 证据：`docs/qa/evidence/addendum103/`
范围：只复验 1.0.2/1.0.3 的 UI 变化（底部 3 图标、沉浸式、去掉顶部 cutout 留白）。1.0.0 全套见 `docs/qa/REPORT.md`。
**1.0.2 的顶部 128px 留白问题在 1.0.3 已修复；1.0.2 证据仅作历史参考（`docs/qa/evidence/addendum102/`，superseded）。**

## 构建

- `dist/mwi-shell-1.0.3.apk`，5,118,400 B，sha256 `709068c3a92cd07c1474b6a297430806924b227e69d1b324af761b95ca77a16b`。
- aapt2：`versionCode='4' versionName='1.0.3'`，minSdk 26 / targetSdk 35，包名 `com.lgz.mwishell`，非 debuggable。
- apksigner v2 通过，证书 SHA-256 `a6058156696a48487e89be30ae0e6a6a69d7a6312a91beceb29bbcab0bb541a8`（与 1.0.0–1.0.2 相同）。
- `node docs/qa/apk_static_check.mjs --apk dist/mwi-shell-1.0.3.apk` → 0 failures / 0 warnings（脚本期望版本已从 `app/build.gradle.kts` 读取，无需再改）。
- 覆盖安装：`adb -s emulator-5554 install -r dist/mwi-shell-1.0.3.apk` → Success；`dumpsys package` versionCode=4 / versionName=1.0.3；旧数据保留（脚本管理 6/6，reload 后 `boot scripts=6`）。

## 实测（emulator-5554，Android 15 / API 35，WebView 124，1080×2400）

| 项 | 结果 | 证据 |
|---|---|---|
| **WebView/container top=0，无 128px 空白** | **PASS**：uiautomator 第一个内容节点 `Milky Way Idle - Free Idle MMO Game…` bounds **[0,0][1080,2276]**（1.0.2 为 [0,128]）；截图 02 顶部从 y=0 就是游戏页头（logo 在 y=31），无白带；加载层也铺到 y=0（截图 01）| `ui_main_loaded.xml`, `02_loaded_top_y0.png`, `01_top_y0_loading_or_loaded.png` |
| 状态栏 + 导航栏隐藏 | PASS：`dumpsys window` `type=statusBars … visible=false`、`type=navigationBars … visible=false`；截图无时间/信号/导航条 | dumpsys（见下）|
| 底部只有 3 个图标 | PASS：`重新载入` [721,2274][848,2400]、`脚本管理` [848,2274][975,2400]、`More options` [975,2274][1080,2400]；toolbar 高 126px（48dp），贴屏幕底边，无标题文字 | `ui_main_loaded.xml`, `02_loaded_top_y0.png` |
| 重新载入可点 | PASS：点击 (784,2337) → logcat `pageBoot` / `boot scripts=6` | logcat 14:03:27 |
| 脚本管理可点 | PASS：点击 (911,2337) → 对话框打开，显示兼容提示、`已启用 6 / 6 · 已安装 6`、脚本列表；未被底部栏遮挡 | `03_scripts_dialog.png` |
| 更多菜单可点 | PASS：点击 (1027,2337) → 5 项（检查脚本更新 / 脚本菜单 / 保活状态与电池优化 / 退出游戏 / 关于），bounds y 1656–2222，位于底部栏（2274 起）上方，不被遮挡 | `04_more_menu.png` |
| 边缘滑动临时唤出系统栏 | PASS：顶部下滑 → `statusBars visible=true`（截图 05 可见时间/信号）→ 约 4s 后 `visible=false`；底部上滑 → `navigationBars visible=true`（截图 06）→ 约 4s 后 `visible=false`；之后内容仍 top=0 | `05_top_swipe_bars.png`, `06_bottom_swipe_nav.png`, dumpsys |
| 顶部无标题/无顶部栏占位 | PASS：layout 无顶部 toolbar（仅底部 MaterialToolbar）；无「银河奶牛放置」/「● 保活运行中…」可见文字（toolbar 的 content-desc 仍含状态文字，供 TalkBack，屏幕不可见）| `ui_main_loaded.xml` |

dumpsys 关键行（1.0.3）：
```
InsetsSource … type=statusBars frame=[0,0][1080,128] visible=false …
InsetsSource … type=navigationBars frame=[0,2337][1080,2400] visible=false …
```

## 观察（不阻断）

- 首次进入沉浸式时系统会弹一次 “Viewing full screen / To exit, swipe down from the top of your screen” 提示（点 Got it 后消失）——Android 系统行为，不是应用弹窗。
- 页面 reload 后立即做 uiautomator dump 偶发 `NOT FOUND`（uiautomator 在页面动画/加载中拿不到 idle）；等 1–2s 重试正常，非产品问题。
- 1.0.3 只改 insets（top padding=0，左右 cutout 保留，底部仅 IME/cutout），未重跑 1.0.0 的后台保活/CDP 可见性、退出、更新通知等全套；这些在 1.0.0 已实测（`docs/qa/REPORT.md`），1.0.1/1.0.2 的快速复验见 `docs/qa/ADDENDUM-1.0.1.md` 与 `docs/qa/evidence/addendum102/`。
- 顶部内容现在进入状态栏/cutout 区域（用户要求“尽可能全屏”），游戏页最上方内容可能被刘海/挖孔遮挡——这是预期取舍。
- 未在真机/其他系统版本验证。
