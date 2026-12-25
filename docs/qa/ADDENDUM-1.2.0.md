# 1.2.0 验收 addendum — **FAIL**（MWITools 2.1MB 超过 CursorWindow，脚本加载失败）

日期：2026-12-24 19:10–19:18 · QA：qa · 证据：`docs/qa/evidence/addendum120/`
**结论：1.2.0 官方包 FAIL，不可交付。** 内置/seed、升级保留已验证 PASS；C 的合成 harness 全 PASS（源码级）；但官方 1.2.0 包上 **MWITools 完全没运行**：`SQLiteBlobTooBigException`（CursorWindow 2MB）→ `scriptError mwitools`。已报 lead/runtime/engine；engine task-37 修 `ScriptStore.loadCode/loadRequires` 分块读取，builder 重打 **1.2.1 / versionCode 13**，待 QA 复验。

## 构建（1.2.0 官方，FAIL 版本）

- release `dist/mwi-shell-1.2.0.apk`：7,328,636 B，sha256 `8b2eecccc4ecf94c091f1db5d39841d6ab0b362bdcc95a348d4088cad758e63e`。
- debug `dist/mwi-shell-1.2.0-debug.apk`：8,837,370 B，sha256 `243c04f72ff3f092ee270bc18aff34a801f53b9d99c917a40c0439d15c2a9335`。
- aapt2：versionCode **12** / versionName **1.2.0**；同证书 v2；release 非 debuggable。
- `docs/qa/apk_static_check.mjs`（已按 1.2.0 builtin 预期更新）：**0 failures**；识别 builtin 模式；assets 13 项：`mwi-bootstrap.js`、6 个 `scripts/*.user.js`、5 个 `requires/**`、`require-map.txt`（release 另有 dexopt baseline 2 项）。MWITools 解压 2,104,117 B，sha256 `98520cf08a1ea603daaab5280630a5ffe85d28edd99a258fc174abf0832aac04`（与源码 asset 一致）。
- `wrapper_compile_check.mjs` 改用 assets 后 6/6 可编译（requires 1/0/0/3/2/0）。

## FAIL — MWITools 加载失败（hard）

复现（官方 1.2.0 debug vc12，emulator-5554，升级后 DB 或已有 DB 均会）：
- 19:14 装官方 1.2.0 debug → `seed builtins written=[mwitools] unchanged=[edible, labyrinth, combat-bridge, ranged, sunny]` → `boot scripts=6`（19:15 重新启用 sunny 后）。
- 随后 logcat：
```
E SQLiteQuery: exception: Row too big to fit into CursorWindow requiredPos=0, totalRows=1;
  query: SELECT code FROM scripts WHERE id = ? AND installed = 1
W System.err: android.database.sqlite.SQLiteBlobTooBigException: Row too big to fit into CursorWindow
    at com.lgz.mwishell.engine.GmBridge.getScriptBundle(GmBridge.java:191)
W MWIEngine: scriptError mwitools: Error: Java exception was raised during method invocation
I MWIEngine: scriptEvent mwitools error …
```
- 证据：`05_fail_mwitools_cursorwindow.txt`、`06_120_state_log.txt`。
- 根因：mwi-ui 修改后的内置 MWITools UTF-8 **2,104,117 B > 2,097,152 B（Android CursorWindow 默认 2MB）**。旧 1.1.6 的 26.4.25 = 2,096,932 B 刚好在限内（26.4.26 = 2,062,266 B），所以此前从未触发。`ScriptStore.loadCode()` 用 `rawQuery("SELECT code …")` + `c.getString(0)` 整行读 → 超窗 → JS bridge 抛 Java 异常 → `runScript` 抛错，**mwitools 没执行**（boot scripts=6 仅表示 index 有 6 个；无 `mwitools start`/`ok`，MWITools UI 不出现）。
- 修复：engine task-37，`loadCode`/`loadRequires` 分块 `substr` 读取（或大 CursorWindow）；builder 重打 1.2.1/vc13。**1.2.1 需先确认 `boot scripts=6` 且 `mwitools start/ok` 无 scriptError。**

## 已通过的部分（1.2.0，可复用于 1.2.1）

### A. 内置 seed / 升级保留 — PASS
- 升级基线：`01_pre_upgrade_116.db` = 1.1.6 状态：mwitools 26.4.26（线上）、**sunny enabled=0**、script_values 427、requires 1/0/0/3/2/0、DB v1。
- 该基线 DB 恢复后 → 装官方 1.2.0 debug → seed：`written=[mwitools]`（bundled MWITools 覆盖 old 26.4.26）、其余 unchanged；DB：mwitools code **与内置 asset 完全一致**（sha256 `98520cf0…aac04`）、**sunny 仍 enabled=0**、其他 5 个 enabled=1、**script_values 427 保留**、requires 6 行（1/3/2）、DB user_version 2，bundle_hash 非空。
- 把 sunny 重新 enabled 后启动：`boot scripts=6`（含 sunny）。
- 证据：`03_after_upgrade_seed.db`、`04_after_official120_seed.db`、`01_pre_upgrade_116.db`。

### C. MWITools 合成 harness（源码/asset 级，独立 QA 运行）— PASS
（在 `app/src/main/assets/scripts/mwitools.user.js` 上运行，与 APK 解压 asset 同一 sha）
- `/private/tmp/mwi-ui/harness.cjs`：tabs `…出警 | 分赃 | DPS[Button_dps__custom]`，count=1，`#kikimeter-tab-btn` 不再存在；`titleEl still in panel: false`、lang switch false；graph 与 DPS 互斥（graph 时 players/summary hidden，dps 时 graph hidden），总 DPS / Total damage / Time / Skill DPS breakdown（auto、dot:/abilities/maim、/abilities/maim、unattributed 等）有；历史记录有；`has 总 DPS` 的 false 只是 harness 在英文下检查中文文案（面板文本为 Total DPS/Skill DPS breakdown，实际有）。→ `07_harness_ui.txt`
- `/private/tmp/mwi-ui/harness_cart.cjs`：初始 handle.hidden=true display:none；加物品→显示；清空→hidden true；再添加→显示；drawer 可开；`has hidden css rule: true`。→ `08_harness_cart.txt`
- `/private/tmp/mwi-dps-attrib/harness.cjs`：S1–S15 逐条符合预期（S1/S2/S3/S12 maim DoT 归 dot:/abilities/maim；S4/S13/S14 parry 归 parry；S5/S6/S7/S9/S15 反例 orphan；S8 auto；S10 staggered 双 maim；S11 unbounded loose tick 等）。→ `09_harness_dps.txt`
- `/private/tmp/mwi-dps-attrib/guild-tests.cjs`：G1–G6 符合预期。→ `10_harness_guild.txt`
- 注：全部为**合成消息/合成 DOM**，未登录真实游戏战斗、未验证真实 DOM；且 1.2.0 包上 mwitools 加载失败，以上 UI 在 App 内实际看不到（等 1.2.1）。

## 未完成（因 FAIL 暂停，1.2.1 必做）

- B：只提醒链路全链（手动检查文字、通知 1002 无 action、点通知不 reload、重复不打扰、无更新取消、DB code 不变、errors 安全、脚本管理行“发现新版本…仅提醒”、按钮=检查版本）。
- A 的全新安装/清数据 + 离线 seed、seed 幂等、恢复网络 boot scripts=6。
- D 回归（长按 guard、暗色、安全区、触发区、菜单 8 项、脚本弹窗、静默通知/FGS、onNewIntent reload、双 back）。
- release 冷启动验收（本 FAIL 版未安装 release 跑）。

## 当前状态

- emulator-5554：1.2.0 debug（vc12）已装并运行；gesture mode2 / system light / font1.0 / 1080x2400 / airplane off；`adb root` 已启用（方便读 DB，重启后需重新 root）。
- 等待 builder 1.2.1（versionCode 13）→ QA 完整复验 A/B/C/D + release → 写 `docs/qa/ADDENDUM-1.2.1.md`（或最终 1.2.x addendum）。
- 1.1.6 之前结论见 `docs/qa/ADDENDUM-1.1.6.md`；1.1.4 FAIL 历史见 `docs/qa/ADDENDUM-1.1.4.md`。
