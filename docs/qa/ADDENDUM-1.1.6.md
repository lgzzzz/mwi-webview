# 1.1.6 验收 addendum — 长按不触发复制/文字选择

日期：2026-12-24 18:32–18:58 · QA：qa · 证据：`docs/qa/evidence/addendum116/`
**结论：PASS**（release `dist/mwi-shell-1.1.6.apk`，versionCode 11）。主 WebView 长按不再产生选择/复制工具栏/上下文菜单；输入框保留可选中可输入；native 对话框未被改动。1.1.5 全部能力（固定暗色、底部安全区、导航栏保留、下拉触发区、菜单 8 项、静默通知）继续成立（本轮快速回归 + 1.1.5 既有证据）。

## 构建 / 静态

- release `dist/mwi-shell-1.1.6.apk`：5,224,704 B，sha256 `d2c0800e8f5690c525af20174bb58533c39574dcd8672a4d0bbe76b07bcd907a`。
- debug：6,422,822 B，sha256 `b753902946365d5eaa7926914dc92e3d0e0bea7635230054f4d79bf060f26561`。
- aapt2：versionCode **11** / versionName **1.1.6**；同证书 `a60581…41a8` v2；release 非 debuggable；assets 仅 `mwi-bootstrap.js`；`docs/qa/apk_static_check.mjs --apk dist/mwi-shell-1.1.6.apk` → **0 failures**（`apk_static_116.txt`, `package_version.txt`）。
- 新增：`NoTextSelectionGuard.INJECTION_JS`；`MainActivity.MwiWebViewClient` 在 `onPageCommitVisible` + `onPageFinished` 注入（仅主 WebView）。
- release 冷启动（系统 light，默认暗色）：`boot scripts=6`、主界面暗；长按标题后截图无选择/无工具栏（`20/21`）。

## 1.1.5 对照基线与复现性

- 1.1.5（未注入 guard）在模拟器未登录首页长按标题/段落/Terms 链接：**没有**看到选择高亮/复制工具栏（`01..05`）；CDP `getSelection()==''`。
- CDP 查 1.1.5 页面 computed style：body / h1 / p 均为 `user-select:none`（页面/脚本自身 CSS）→ 该页面长按原本就难以选中。**因此“用户真机长按会复制”在模拟器未登录首页无法直接复现**。
- 为验证防护真的有效，1.1.6 上做了加强对照：CDP 注入一个 `user-select:text`（inline）文本框 → **computed 仍为 none**（guard `!important` 覆盖），长按后 `getSelection()` 为空、无工具栏（`11_116_selectable_div_blocked.png`）→ 证明 guard 能覆盖页面/脚本的 `user-select:text`。

## 1.1.6 实测（debug，guard 注入后）

| 项 | 结果 | 证据 |
|---|---|---|
| guard 注入 | PASS：`document.getElementById('mwi-shell-no-select-style')` 存在、`window.__mwiShellLongPressGuardInstalled=true`、h1/body computed `user-select:none` | CDP |
| 事件被阻止 | PASS：CDP 在 h1 上 dispatch `selectstart` / `contextmenu`（bubbles, cancelable）→ 返回 false 且 `defaultPrevented:true` | CDP eval |
| 长按标题 (300,480 1200ms) | PASS：`getSelection()==''`、rangeCount=0，无 Copy/Select all/Share UI（uiautomator 无相关文本），截图正常 | `10_116_longpress_title.png`, `ui_116_after_lp_title.xml` |
| 长按正文段落 (200,650) | PASS：selection 空 | `12_116_longpress_para.png` |
| 长按链接 (Terms 550,1326) | PASS：selection 空、无上下文菜单 | `13_116_longpress_link.png` |
| 长按图片 (logo 95,220) | PASS：selection 空、无菜单 | `14_116_longpress_logo_image.png` |
| 长按后/SPA/重载 | PASS：News→Home 之后 style/installed 仍在；`location.reload()` 后 style/installed 重新为 true；h1 仍 none | CDP |
| 短按 / 导航 | PASS：短按 News → 页面出现 News 标题（SPA，href 仍 `/`）；短按 Home 返回首页 | UI dump |
| 滚动 | PASS：上滑后 inner `.App_app__3vFLV` scrollTop=223 | CDP |
| 下拉触发区 | PASS：页面 atTop → 在 96dp 带内 (540,178) 下拉 → page top 431；更多菜单 8 项顺序正常（无主题）；BACK 可关闭 | UI dump |
| 输入框仍可用 | PASS：LOGIN tab → 两个 EditText；聚焦用户名 → `document.activeElement.value='qauser123'`、computed `user-select:text`；`KEYCODE_DEL` → `qauser12`；密码框输入 `pw123` → value pw123 | CDP |
| JS prompt | PASS：CDP `prompt('QA prompt test','hello')` → native「脚本请求输入」对话框；输入 XYZ → OK → `window.__qaPromptResult='helloXYZ'` | CDP / UI dump |
| native 对话框未动 | 未改（静态：guard 只 evaluateJavascript 在 WebView 文档中；脚本管理/安全区 sheet/JS prompt 为 native）| 源码 |
| 6 脚本注入 | PASS：`boot scripts=6`（reload 后 / release 冷启动）| logcat |
| 静默通知 / FGS / 锁 | PASS：1001 `mwi_keepalive_silent` 无 actions（同 1.1.5）；`isForeground=true foregroundId=1001 types=0x40000000`；PARTIAL_WAKE_LOCK 持有 | dumpsys |
| 状态栏 / 导航栏 | PASS：statusBars visible=false、navigationBars visible=true、gesture 模式 | dumpsys |
| 暗色 | PASS（1.1.5 已验，1.1.6 未改主题；release 冷启动暗） | 20/21 截图 |
| release 冷启动长按 | PASS：`21_release_longpress_title.png` 与正常页一致，无选择/工具栏（release 无 CDP）| 21 截图 |

## 实现要点（runtime 提供，QA 已对源码复核）

- 新增 `NoTextSelectionGuard.INJECTION_JS`：CSS `*:not(input):not(textarea):not([contenteditable]){user-select:none!important; -webkit-user-select:none!important; -webkit-touch-callout:none!important;}` + `input, textarea, [contenteditable]:not([contenteditable=false])` 恢复 `text`；document capture `selectstart`/`contextmenu`/`dragstart` 对非可编辑 target `preventDefault`（祖先链判断 input/textarea/isContentEditable/contenteditable≠false → 放行）。
- 幂等：style id 检查、`window.__mwiShellLongPressGuardInstalled`、`pageshow` 重挂。注入点：主 WebView `onPageCommitVisible` + `onPageFinished`。
- **未覆盖**：popup WebView（不可见 alpha0、仅路由 URL）；iframe；native 对话框（有意保持原样）。
- 无 `setOnLongClickListener`/`startActionMode` 原生 hack；输入框长按选择照旧（runtime 实测，QA 只验 computed + 输入）。

## 未测 / 未复现 / 风险

- **未复现用户原始问题**：1.1.5 模拟器未登录首页长按本来就没有选择（页面自身 user-select:none）。用户真机/登录后游戏内文本可能可选中；本轮用“注入 inline user-select:text 的加强对照”验证 guard 生效。未登录账号，**未测登录后的游戏内文本**。
- popup WebView、iframe 内的长按未处理（已注明）。
- 输入框长按系统选择 ActionMode 本轮未点（runtime 自测过 #k9）；JS prompt 与输入均正常。
- native 对话框文字长按复制本轮未逐一验证（代码未动）。
- 沿用 1.1.5 的未测：最近任务划掉、renderer 崩溃、30min、旋转运行时；页面 console 仍一条 `Unexpected end of JSON input`（非 MWIEngine scriptError，既有）。
- 环境：Android 15 / API 35 / WebView 124 / 1080×2400 / system light / gesture mode2。

## 测试后状态

- release 1.1.6（versionCode 11）已安装；gesture mode2、system night=no、font_scale 1.0、wm 1080×2400；threebutton overlay 未启用。
- 1.1.6 证据在 `docs/qa/evidence/addendum116/`；1.1.5 之前的证据保留在 `addendum115/` 等。
