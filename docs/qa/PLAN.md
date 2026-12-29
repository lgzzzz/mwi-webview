# 独立 QA 计划与验收清单

Owner: qa（写作用域 `docs/qa/**`，不改产品代码）
基线：`docs/ARCHITECTURE.md`（2026-12-24 版）+ task-4 需求描述。
证据类型：**S**=静态源码审查，**U**=engine 单测/JVM 测试，**A**=APK 静态检查，**E**=模拟器实测（adb/logcat/screencap/UI dump），**D**=README/文档审查。

状态：PASS / FAIL / PARTIAL / BLOCKED。最终逐项结果写 `docs/releases/1.0.0.md`。

## 0. 交付物与固定参数（A/S）

| ID | 验收点 | 方法 | 状态 |
|---|---|---|---|
| A1 | `dist/mwi-shell-1.0.0.apk` 存在且可 `aapt dump badging` | `ls`, `aapt2 dump badging`, `apksigner verify` | TODO |
| A2 | applicationId `com.lgz.mwishell`，名称 `银河奶牛放置`，versionCode 1 / versionName 1.0.0 | badging | TODO |
| A3 | minSdk 26 / targetSdk 35 / compileSdk 35，Java 17 | `build.gradle` + `apkanalyzer manifest` | TODO |
| A4 | 依赖版本 appcompat 1.7.0 / material 1.12.0 / webkit 1.12.1 / okhttp 4.12.0 | `gradle.properties`/`app/build.gradle.kts` | TODO |
| A5 | 主 Activity `com.lgz.mwishell.MainActivity`（launcher 且 exported） | manifest/badging | TODO |
| A6 | 构建可复现说明存在于 `tools/build.sh` 与 README | 文件审查 | TODO |

## 1. 固定角色 URL 与 WebView 壳（S/E）

| ID | 验收点 | 方法 | 状态 |
|---|---|---|---|
| B1 | URL 常量精确为 `https://www.milkywayidle.com/game?characterId=681769` | grep | TODO |
| B2 | 启动直接加载该 URL，不用附件文件/本地 html | 源码；APK 内无 `*.user.js` / 附件正文 | TODO |
| B3 | WebView 设置：JS 开、DOM storage 开、file access 关、禁用 cleartext | 源码 + manifest | TODO |
| B4 | WebView renderer 优先级 `RENDERER_PRIORITY_IMPORTANT,false`（API 26+） | 源码 | TODO |
| B5 | WebChromeClient 支持 alert/confirm/prompt | 源码 + 运行验证 | TODO |
| B6 | 外链：milkywayidle.com / milkywayidlecn.com 留在 WebView，其余 http(s) 交系统浏览器 | 源码 | TODO |
| B7 | WebView 调试开关仅 debug 构建开启/关闭有理由 | 源码 | TODO |

## 2. 首次冷启动与脚本来源（S/U/E）

| ID | 验收点 | 方法 | 状态 |
|---|---|---|---|
| C1 | 首次（无已安装脚本）显示加载层文案“正在从来源站点获取脚本（仅首次需要）” | 源码 + E 截图 | TODO |
| C2 | 首次 refresh(true) 拉取 6 个 meta，动态解析 `@name/@version`，来源 URL 与 docs/ARCHITECTURE.md 表一致 | 源码 + 数据文件 | TODO |
| C3 | 下载正文与 `@require`；`@require #sha256-...` Base64 校验，失败不安装 | 源码 + U | TODO |
| C4 | 首次安装不进 `updated`，不弹“升级”通知 | 源码 + U | TODO |
| C5 | 首次失败且 0 脚本：提供“重试 / 仍然进入游戏” | 源码 + E (可断网) | TODO |
| C6 | 部分脚本失败仍可进入，UI 标出失败原因 | 源码 | TODO |
| C7 | 有缓存时立刻 loadUrl，后台 refresh(true) 不自动 reload | 源码 | TODO |
| C8 | 6 个脚本默认 `enabled` 且可独立开关，持久化 | 源码 + UI | TODO |
| C9 | 首次启动 install() 在 loadUrl 之前调用；桥只注册一次 | 源码 | TODO |
| C10 | 脚本正文不写死、不打包进 APK；运行时下载到 app files | A + 运行时文件 | TODO |

## 3. 更新流程（S/U）

| ID | 验收点 | 方法 | 状态 |
|---|---|---|---|
| D1 | 启动成功后有后台检查更新（meta 条件或定时） | 源码 | TODO |
| D2 | 新版判断正确（semver 比较，含 26.4.25 vs 26.4.9 之类） | U | TODO |
| D3 | 更新 `@updateURL/@downloadURL` 变化后跟随新 URL | 源码 | TODO |
| D4 | 升级成功进入 `updated`，发更新通知，点击可打开/重载；有 reload 入口 | 源码 + E | TODO |
| D5 | 更新下载失败保留旧版本（不删旧缓存、不破坏安装） | 源码 + U | TODO |
| D6 | `refresh(true)` 时只下载新版或未安装，不无谓重下 | 源码 | TODO |
| D7 | 并发刷新不破坏状态（重复点击/后台+手动） | 源码 | TODO |
| D8 | 后台 30 分钟周期更新检查（服务存活期间） | 源码 + 运行证据 | TODO |

## 4. 注入引擎与 GM 兼容（S/U/E）

| ID | 验收点 | 方法 | 状态 |
|---|---|---|---|
| E1 | `install()` 装 bridge；`addDocumentStartJavaScript` 仅 bootstrap，不塞全脚本正文 | 源码 + U | TODO |
| E2 | 不支持 DOCUMENT_START_SCRIPT 时 install 返回 false，runtime 提示升级 WebView 并 onPageStarted injectFallback | 源码 | TODO |
| E3 | 仅 top frame 注入；每个脚本独立函数包装；单脚本异常 try/catch 隔离并报告 | 源码 + U | TODO |
| E4 | 页面主世界执行；GM grant/unsafeWindow 参数注入；不污染 window.GM_*；globalThis 代理每脚本隔离；direct eval 能取到 grant | 源码 + U | TODO |
| E5 | `GM_info.script` 字段齐全（name/version/downloadURL/updateURL/namespace/description/author/runAt/grant/match） | 源码 + U | TODO |
| E6 | @run-at：document-start 同步执行，其他等 DOMContentLoaded/body；缺省 document-idle | 源码 + U | TODO |
| E7 | `GM.xmlHttpRequest` 与 `GM_xmlhttpRequest`：callback + then/catch + abort；camel/lower 回调；FormData 文本字段 multipart；带 WebView cookies | 源码 + U | TODO |
| E8 | responseType text/json/arraybuffer/blob | 源码 + U | TODO |
| E9 | GM_getValues/setValues/deleteValues/listValues 批量（≤4096 keys）、addValueChangeListener | 源码 + U | TODO |
| E10 | GM_addStyle 在 document-start 安全；GM_registerMenuCommand/unregister 生效 | 源码 + U | TODO |
| E11 | GM_openInTab 交系统浏览器；GM_notification 走 `NotificationHelper.showScriptNotification` | 源码 | TODO |
| E12 | @require 去重/顺序/版本缓存；脚本可依赖 require 里定义的全局 | 源码 + U | TODO |
| E13 | 菜单命令刷新/重载后旧命令作废；getMenuCommands/invokeMenuCommand 与 UI 对接 | 源码 | TODO |
| E14 | 存储 namespace 按脚本隔离，升级后数据保留（GM 存储升级保留） | 源码 + U | TODO |
| E15 | 6 个真实脚本的 @grant 全覆盖（对照附件头逐项） | 源码对照 | TODO |
| E16 | 真实脚本语法可在注入包装下通过（Node 语法检查/单测） | U | TODO |

## 5. 生命周期、保活与通知（S/E）

| ID | 验收点 | 方法 | 状态 |
|---|---|---|---|
| F1 | 前台服务 `specialUse`（API 34+ 权限 + PROPERTY_SPECIAL_USE_FGS_SUBTYPE），兼容 26–33 | manifest + 源码 | TODO |
| F2 | 持 PARTIAL_WAKE_LOCK（及可选 WifiLock），退出才释放 | 源码 + adb dumpsys | TODO |
| F3 | Home/切换 App 不 onPause/pauseTimers/finish；WebView 不销毁 | 源码 + E（dumpsys/进程/截图） | TODO |
| F4 | `configChanges` 覆盖旋转/分屏，不重建 WebView | manifest + 源码 | TODO |
| F5 | 用户明确退出：通知“退出”、返回键确认、最近任务划掉 → 停服务/释放锁/结束 | 源码 + E | TODO |
| F6 | `onTaskRemoved` 处理划卡片 | 源码 | TODO |
| F7 | `onDestroy` 不因配置变化误杀 | 源码 | TODO |
| F8 | 通知渠道 `mwi_keepalive`（低）、`mwi_updates`（默认）、`mwi_scripts`（高/默认）；常驻通知 id 1001，其余不冲突 | 源码 + dumpsys | TODO |
| F9 | Intent extra 四个：RELOAD / OPEN_SCRIPTS / EXIT；singleTop + onNewIntent 处理 | 源码 + E | TODO |
| F10 | Android 13+ POST_NOTIFICATIONS 运行时请求 | 源码 + E | TODO |
| F11 | 电池优化请求与状态说明 | 源码 + UI | TODO |
| F12 | Renderer 崩溃 `onRenderProcessGone` 返回 true，重建/重载 + 错误层/重试 | 源码 + E（可 kill renderer） | TODO |
| F13 | 保活期间进程 + 页面仍在（≥ 若干分钟实测；非仅切后台瞬间） | E | TODO |
| F14 | 更新检查每 30 分钟一次（后台） | 源码 + E/log | TODO |
| F15 | 重启/系统杀后恢复策略不误报已退出（合理即可） | 源码 | TODO |

## 6. 界面与说明（S/E/D）

| ID | 验收点 | 方法 | 状态 |
|---|---|---|---|
| G1 | 入口：脚本管理、检查更新、重新加载、脚本菜单、保活状态、电池优化 | 源码 + E | TODO |
| G2 | 显示 Ranged Way Idle ↔ MWITools≥26.4 兼容提示；默认 6 个全部启用（不擅自关闭） | 源码 + E | TODO |
| G3 | 保活状态可见（前台服务/唤醒锁/通知/电池优化） | 源码 + E | TODO |
| G4 | README/UI 不夸大保活，说明系统限制与设置路径 | D | TODO |
| G5 | 首次失败/重试/仍进入路径可用；错误文本可读 | 源码 | TODO |
| G6 | 更新后不自动 reload，给用户提示/入口 | 源码 | TODO |

## 7. 安全（A/S）

| ID | 验收点 | 方法 | 状态 |
|---|---|---|---|
| H1 | Manifest 仅 launcher Activity exported；Service/Receiver 均不导出 | aapt + manifest | TODO |
| H2 | `usesCleartextTraffic=false` / network security config | manifest | TODO |
| H3 | WebView 禁 file access；不启用 `setAllowUniversalAccessFromFileURLs` / `setAllowFileAccessFromFileURLs` | 源码 | TODO |
| H4 | JS bridge 仅暴露必要方法（`__mwiShellHost` 白名单），无任意文件/eval/网络代理接口 | 源码 | TODO |
| H5 | APK 中无附件脚本正文（独特字符串/全文 SHA-256 对比） | A（脚本 `docs/qa/apk_static_check.mjs`） | TODO |
| H6 | APK 不内置附件脚本，`assets` 无 `.user.js` | unzip 列表 | TODO |
| H7 | 无多余危险权限（INTERNET/FOREGROUND_SERVICE/…/WAKE_LOCK/POST_NOTIFICATIONS 外） | badging | TODO |
| H8 | 更新下载 URL 来自可信来源，@require sha 校验；非 HTTPS 不下载（或明确允许） | 源码 | TODO |
| H9 | 注入用 JSON 转义/脚本来源编码安全，不把用户输入拼进 JS | 源码 | TODO |

## 8. 模拟器冒烟（E，待 builder 提供 AVD/APK）

1. `adb install -r dist/mwi-shell-1.0.0.apk` 成功。
2. 首次启动（清数据后）：截图加载层 → 6 个脚本下载完成 → 游戏页面。
3. `run-as com.lgz.mwishell`/adb 查看 app files 里 6 个脚本与 require 缓存（或 UI 脚本管理）。
4. logcat：`MWI`/`mwi` 日志中 6 个脚本注入、无 `Uncaught`/语法/致命错误（真实站点/角色未登录时只确认到登录页与注入标记）。
5. Home 切后台 2–5 分钟：进程仍在、`dumpsys activity services` 有 FGS、`dumpsys power` 有 wake lock、通知 1001 在；WebView 页面状态保持。
6. 通知按钮：重载 → 页面重载且脚本再次注入；退出 → 服务/进程结束。
7. 脚本管理开关持久化（关闭后重载不再注入）；脚本菜单命令可用。
8. 旋转/分屏不重建（同一 WebView / 状态保持）。
9. `am kill`/renderer 崩溃后 `onRenderProcessGone` 恢复（如可行）。
10. 更新检查：对比 logcat/文件 mtime/版本；通知渠道出现。
11. 卸载/清数据后无残留脚本（清数据后重新首次拉取）。

## 9. 残余风险与局限（报告必含）

- 真实账号登录、真实游戏交互、脚本全功能、真实付费/敏感操作 **不测**。
- 模拟器可能无 Google WebView 更新/网络受限；不能替代厂商 ROM 长时间真机保活验证。
- 系统 WebView 后台定时器节流、Doze、厂商省电无法绝对保证，文档需如实说明。
- 30 分钟更新检查在模拟器上可短期观察但不宜用真实长钟验证（除非加速/日志证据）。
- 来源站（js.nainai.eu.org 等）当下可用性与版本以实测为准；写报告时记录时间与版本。

## 10. 执行顺序

1. 写本 PLAN（完成）。
2. 源码到位后逐项 S 审查 + 将发现即时消息 lead/owner。
3. 写 `docs/qa/apk_static_check.mjs`（APK 正文扫描/清单/权限）。
4. 等待 builder APK → A 静态检查。
5. engine 单测可用后跑 U；缺测项自行写只读临时验证（不改产品代码）。
6. AVD 可用后 E 步骤 1–11，截图/log 存 `docs/qa/evidence/`。
7. 写 `docs/releases/1.0.0.md`（逐项 PASS/FAIL/PARTIAL/BLOCKED + 证据 + 残余风险），complete task-4。

## 11. 追加：KeepAliveWebView 可见性保活（lead 2026-12-24）

背景：runtime 计划加自定义 KeepAliveWebView，在退后台/息屏时仍向 Chromium 报告 VISIBLE，阻止 page hidden 后约 60s 冻结（参考 meshbay patch）。须实测，不以代码存在代替。

| ID | 验收点 | 方法 | 状态 |
|---|---|---|---|
| K1 | Home/切 App 后 WebView `document.visibilityState` 仍为 `visible`（非 hidden） | debug build + CDP Runtime.evaluate / 只读诊断 | TODO |
| K2 | 后台计时器仍在走：重复 `setTimeout` 计数 60–120s+ 持续增长（不只单次） | CDP 定时探针 | TODO |
| K3 | 后台期间页面未重载（同一 marker / 同一 WebView 实例 / 脚本未重复初始化） | CDP marker + 进程证据 | TODO |
| K4 | 息屏（screen off）后同样保持 visible 且计时 | CDP+`dumpsys` | TODO |
| K5 | logcat 真实证据：FGS 存活、WakeLock held、无 page frozen/WebView crash | logcat/dumpsys | TODO |
| K6 | 如无法实测：明确标注「未验证风险」并给出代码路径审查依据 | REPORT | TODO |
