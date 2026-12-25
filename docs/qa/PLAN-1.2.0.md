# 1.2.0 验收准备 — 脚本内置 + 版本检查只提醒 + MWITools mwi-ui 改动

日期：2026-12-24 晚。task-30 engine + task-33 runtime + mwi-ui/dps-analyst。**不改产品代码。**

## QA 工具更新（已做）

- `docs/qa/apk_static_check.mjs`：1.2.0 builtin 模式识别——assets 预期 `mwi-bootstrap.js` + `assets/scripts/{edible,labyrinth,combat-bridge,mwitools,ranged,sunny}.user.js` + `assets/scripts/requires/**`（≥5 JS）+ `require-map.txt`；正文指纹在 `assets/scripts/` 下为预期（不再一律 FAIL），在其它位置则 FAIL；旧 1.1.x 无 builtin 资产仍按“无正文”检查。versionCode/versionName 仍从 `app/build.gradle.kts` 读取。
- `docs/qa/wrapper_compile_check.mjs`：优先用 `app/src/main/assets/scripts/*.user.js` + `require-map.txt` 解析到的 @require 资产做 Function 包装编译（1.1.x 时退回 /private/tmp 源）。

## 验收清单

### A. 内置 seed / 离线 / 升级
| # | 检查 | 方法 |
|---|---|---|
| A1 | 全新安装/清数据后 scripts 表 6 行 installed=1、enabled=1；requires 5 行正文；来自 assets（版本 0.515/1.6.8/1.2.20/内置 mwitools/8.22/2.0.19）| clear data → start → pull DB |
| A2 | 离线冷启动：飞行模式后 clear data → start → 不出现“首次下载”加载层/不联网下正文；DB 已 seeded；显示页面错误（重试可重载）| `cmd connectivity airplane-mode enable` → 验证 → 关闭 → 重试 |
| A3 | 离线 seed 后恢复网络 → 重载 → `boot scripts=6` + 6 start/ok；无 scriptError | logcat |
| A4 | 1.1.6→1.2.0 覆盖安装：enabled 保持（预置一个 disabled）；GM 值/购物车等 script_values 数不变；内置 MWITools 覆盖线上装过的 code（旧 26.4.26→内置）；code 与 assets byte/哈希一致 | 升级前 pull DB 记录；升级后对比 |
| A5 | seed 幂等（重启不再重复写）；`seed builtins written=… unchanged=…` 日志 | logcat |

### B. 版本检查仅提醒
| # | 检查 | 方法 |
|---|---|---|
| B1 | 无更新：手动检查 → 状态“已是最新”（无更新提醒）| UI/日志 |
| B2 | 把 DB 当前 version 改旧（如 edible 0.500）→ 手动检查 → availableUpdates 1；状态“发现 1 个脚本有新版本（仅提醒，不会自动更新）”；无下载行为、code 不变 | DB 改 → 检查 → UI/log/DB 对比 |
| B3 | 通知 1002：channel mwi_updates；**无 action（无重新载入）**；文案含“仅提醒/未自动更新”；`dumpsys notification` actions=0 | dumpsys |
| B4 | 点通知 → 打开 app/脚本管理，**无 pageBoot/reload**；无 EXTRA_RELOAD | logcat |
| B5 | 重复检查同一批 → 不再重复弹通知（prefs 签名去重）；无可用更新时旧通知取消 | logcat/dumpsys/prefs |
| B6 | 无网/检查失败 → errors 显示，已装脚本不变、不崩 | 飞行模式 check |
| B7 | refresh 不再下载正文/不 saveInstalled：网络/日志无正文 fetch；`updated` 恒空；`availableUpdates` 有元素 | 源码/单测 |
| B8 | 恢复 DB version 后 check → 无更新，旧通知消失 | DB 改回 |
| B9 | 脚本管理每行显示可用新版本（如有）；检查按钮语义=检查版本，不加下载/应用按钮 | UI dump |

### C. MWITools mwi-ui（用 mwi-ui/dps-analyst 的 DOM/战斗消息合成向量）
- 便签卡（入口移到出警/分赃旁）、顶栏精简（去左侧标题/语言切换/复制按钮）、走势图与其它标签互斥、空购物车隐藏、DPS 面板显式总 DPS + 技能分项、血刃斩 DoT / 君王剑格挡反击归因。
- 方法：在 debug 页面用 CDP 注入合成 DOM / 战斗消息，查看渲染结果与截图；无法真实登录战斗，**注明未登录真实战斗未验证**。
- 向量来自 lead/mwi-ui/dps-analyst；收到先读其说明。

### D. 回归（快速）
- 长按 guard 仍生效（CDP selection 空 / style 存在）；
- 固定暗色（系统 light 冷启动暗）、状态栏隐藏+导航栏可见、顶部/底部安全区 auto（48/24）、触发区 96 带内可展开/带外不展开、菜单 8 项、下拉收起、脚本弹窗等宽按钮、静默通知/FGS、6 脚本、onNewIntent RELOAD、双 back。
- 静态：release 哈希/大小/versionCode 12/1.2.0、v2 同证书、assets 预期、apk_static_check 0 fail；release 冷启动实测。

### E. 结束恢复
gesture mode2、system light、font_scale 1.0、wm 1080x2400；airplane off；安装 release 1.2.0。

## 证据目录
`docs/qa/evidence/addendum120/`；报告 `docs/qa/ADDENDUM-1.2.0.md`。
