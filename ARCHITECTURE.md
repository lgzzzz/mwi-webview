# 银河奶牛放置 · Android WebView 壳

## 目标

为 Android 手机做一个可安装的 WebView 壳：

- 启动后直接打开固定地址
  `https://www.milkywayidle.com/game?characterId=681769`。
- 应用切到后台后，页面与 WebView 保持运行，直到用户明确退出。
- 不把附件里的 6 个油猴脚本正文打进 APK。首次启动从脚本头中的来源站拉取，
  之后检查版本、下载新版并通知用户。
- 提供开启/停用脚本、检查更新、重新加载、脚本菜单、保活状态、顶部/底部安全区、下拉触发区等入口。

## 固定参数

- 源码根目录：仓库根 `mwi-shell/`（原始开发机为
  `/Users/lz/Documents/deepseek-harness/default-workspace/mwi-shell`）
- applicationId / namespace：`com.lgz.mwishell`
- 应用名：`银河奶牛放置`
- minSdk 26，compileSdk 35，targetSdk 35
- versionCode 10，versionName `1.1.5`
- Java 17 源码级别；Java/Kotlin 均可但请保持 Java 为主，避免额外插件。
- 依赖：appcompat 1.7.0、material 1.12.0、webkit 1.12.1、okhttp 4.12.0
- 主 Activity：`com.lgz.mwishell.MainActivity`
- 主包放 runtime；油猴引擎放 `com.lgz.mwishell.engine`
- 当前最终 APK：`mwi-shell/dist/mwi-shell-1.1.5.apk`（5,223,572 B；SHA-256
  `5ec3026a35525c5ce8364ff01b7a26452aaf73d124243425f65727bb1db9e04f`）

## 工作分工与写作用域

| 角色 | 负责 | 不要改 |
|---|---|---|
| builder | Gradle/SDK/模拟器/签名/构建脚本/dist | app/src 下业务代码 |
| engine | `app/src/main/java/com/lgz/mwishell/engine/**`、`app/src/main/assets/**`、`app/src/test/**` | runtime/res/manifest/build |
| runtime | `com.lgz.mwishell` 根包 Java、`AndroidManifest.xml`、`app/src/main/res/**` | engine/assets/build |
| qa | `qa/**` | 产品代码（除非 lead 另行明确） |
| lead | 接口约定、集成评审、最终说明 | — |

接口如需变更，改动方先消息通知 runtime 和 lead。所有构建/验证在共享目录内进行。
源码之外的工具链不随仓库分发（原始开发机放在 `/Users/lz/Desktop/lgz/`）；新电脑的环境准备见
[CONTINUE.md](CONTINUE.md)。临时文件/日志放系统临时目录（原始开发机为 `/private/tmp/`）。
签名材料只保存在私有备份中，不提交；见 [tools/SIGNING.md](tools/SIGNING.md)。

## 脚本来源目录（只含 URL，不含脚本正文）

顺序即启用/运行顺序。meta URL 用附件头里的 `@updateURL`；首次拿到的 meta 里若给出更新后的
`@updateURL`/`@downloadURL`，以后用新 URL。`@name`/`@version` 从来源响应动态解析。

| id | 名称 | updateUrl | downloadUrl |
|---|---|---|---|
| `edible` | [银河奶牛]食用工具 | https://js.nainai.eu.org/proxy/https://update.greasyfork.org/scripts/499963/%5B%E9%93%B6%E6%B2%B3%E5%A5%B6%E7%89%9B%5D%E9%A3%9F%E7%94%A8%E5%B7%A5%E5%85%B7.meta.js | https://js.nainai.eu.org/proxy/https://update.greasyfork.org/scripts/499963/%5B%E9%93%B6%E6%B2%B3%E5%A5%B6%E7%89%9B%5D%E9%A3%9F%E7%94%A8%E5%B7%A5%E5%85%B7.user.js |
| `labyrinth` | 迷宫胜率计算器 | https://js.nainai.eu.org/proxy/update/https://update.greasyfork.org/scripts/566829/%E8%BF%B7%E5%AE%AB%E8%83%9C%E7%8E%87%E8%AE%A1%E7%AE%97%E5%99%A8.meta.js | https://js.nainai.eu.org/proxy/update/https://update.greasyfork.org/scripts/566829/%E8%BF%B7%E5%AE%AB%E8%83%9C%E7%8E%87%E8%AE%A1%E7%AE%97%E5%99%A8.user.js |
| `combat-bridge` | 新战斗模拟数据助手 | https://mwisim.org/scripts/combat-data-bridge.user.js | https://mwisim.org/scripts/combat-data-bridge.user.js |
| `mwitools` | MWITools | https://js.nainai.eu.org/proxy/https://update.greasyfork.org/scripts/494467/MWITools.meta.js | https://js.nainai.eu.org/proxy/https://update.greasyfork.org/scripts/494467/MWITools.user.js |
| `ranged` | Ranged Way Idle | https://js.nainai.eu.org/proxy/update/https://update.greasyfork.org/scripts/535671/Ranged%20Way%20Idle.meta.js | https://js.nainai.eu.org/proxy/update/https://update.greasyfork.org/scripts/535671/Ranged%20Way%20Idle.user.js |
| `sunny` | Sunny's MWI 增强 | https://js.nainai.eu.org/proxy/update/https://update.greasyfork.org/scripts/577171/Sunny%27s%20MWI%20%E5%A2%9E%E5%BC%BA.meta.js | https://js.nainai.eu.org/proxy/update/https://update.greasyfork.org/scripts/577171/Sunny%27s%20MWI%20%E5%A2%9E%E5%BC%BA.user.js |

2026-12-24 检查到的线上版本（仅用于验证，不写死为已安装）：
食用工具 0.515、迷宫 1.6.8、新战斗 1.2.20、MWITools 26.4.25、Ranged 8.22、Sunny 2.0.19。

Ranged Way Idle 头部声明与 MWITools >= 26.4 存在已知兼容问题。UI 必须展示这条提示，
但**不要擅自替用户关闭**任何一个脚本，默认 6 个都启用。

## Engine 对外 API（`com.lgz.mwishell.engine`）

由 engine 提供，runtime 直接调用。名字/字段可按实现微调，但必须保持等价并通知 runtime。

```java
public final class ScriptRecord {
    public String id, name, version, description, author, runAt, notice, error;
    public String updateUrl, downloadUrl;
    public boolean enabled, installed;
    public long lastCheckedAt;
}

public final class RefreshResult {
    public List<String> updated;    // 已安装且本次升级：用于通知
    public List<String> installed;  // 首次安装成功
    public List<String> errors;     // 失败摘要
    public int ready;               // 当前 enabled && installed 的数量
}

public final class UserscriptEngine {
    public UserscriptEngine(Context context, WebView webView);
    public boolean install();       // 主线程，loadUrl 前调用；装桥 + addDocumentStartJavaScript
    public boolean isDocumentStartSupported();
    public void injectFallback();   // runtime 在 onPageStarted 调，作为旧 WebView 的降级
    public boolean hasInstalledScripts(); // 是否至少有一个脚本已下好（不论是否启用）
    public boolean hasReadyScripts();     // 是否至少有一个 enabled && installed
    public void refresh(boolean checkUpdates, java.util.function.Consumer<RefreshResult> cb);
    public List<ScriptRecord> getRecords(); // 新列表快照；含 6 条，可被 UI 线程调用
    public void setEnabled(String id, boolean enabled); // 持久化
    public List<MenuCommand> getMenuCommands();
    public void invokeMenuCommand(String commandId);
}
```

- `install()` 负责 `webView.addJavascriptInterface(bridge, "__mwiShellHost")`；
  runtime 不要重复注册。`install()` 必须在 WebView 首次 `loadUrl` 之前调用。
- `refresh` 在后台线程做网络/磁盘工作，回调切回主线程；异常收进 `errors`，不抛给调用方。
  `checkUpdates=true` 时先取 6 个 meta（并发/顺序均可），有新版或未安装才下正文和 require；
  已有较旧版本但新版下载失败时，旧版本必须保留。
- 首次启动由 runtime 判断 `hasInstalledScripts()`；为 false 时先显示加载层并 `refresh(true)`。
  有缓存就立刻 loadUrl，再在后台 `refresh(true)`。刷新后**不要自动 reload WebView**。
- 首次安装成功不进 `updated`（不弹升级通知）；升级才进 `updated`。
- `getMenuCommands()` 返回 `MenuCommand{ id, scriptId, label }`；命令回调经
  `invokeMenuCommand(id)` 在页面执行。
- 菜单命令、脚本错误等由页面运行时注册；页面 reload 后旧命令自然作废。
- 不要求 engine 直接发系统通知；GM_notification 的实现可调用 runtime 的
  `NotificationHelper.showScriptNotification(Context, String scriptId, String title, String text)`。

## 运行时约定

- 固定 URL 常量：`https://www.milkywayidle.com/game?characterId=681769`。
- 主题（1.1.5）：`App.onCreate` 无条件调用 `AppCompatDelegate.setDefaultNightMode(MODE_NIGHT_YES)`；
  应用固定暗色主题，不随系统浅色/深色变化；无 ThemeSettings / 主题选择菜单 / 系统夜间判断。
  night 色板在 `values-night`（13 色：pulldown 托盘 / 图标 / 标签 / hint / chip / 圆形按钮 /
  sheet handle 等；drawable 引用 color 资源，light 值保持原样）；night 下 loading / 3 个 sheet /
  dialog / pulldown 都可读。
- 系统栏（1.1.5）：默认隐藏状态栏（`hide(statusBars())`），系统导航栏始终显示
  （`show(navigationBars())`）；`setAppearanceLightStatusBars(false)` +
  `setAppearanceLightNavigationBars(false)`，主题 `windowLightStatusBar` /
  `windowLightNavigationBar` 在 Light/Dark 都是 false、导航栏透明。不调用
  `setNavigationBarContrastEnforced(false)`、不自定义 `setNavigationBarColor`、不做系统夜间判断 /
  浅色条带 fallback，对比度按系统默认处理。root `#0B1730`；系统返回 / Home / 最近任务 / 手势保持
  可用；从屏幕顶部边缘下滑可临时唤出状态栏，随后自动隐藏。
  已知平台限制：**系统浅色主题 + 三键导航**时 SystemUI 把三键图标画成深灰（约 `#44464F`），
  应用固定暗色也无法改变该图标 tint（系统 Camera 同样；系统切深色或用系统手势时正常）；Material
  sheet / 对话框由各自窗口绘制导航栏。不要用 hack 修改 SystemUI。
- 通知渠道 ID：
  - `mwi_keepalive_silent`：常驻保活通知，申请 `IMPORTANCE_MIN`（渠道名“后台运行”，FGS 运行期
    系统显示为 LOW）；无声音、无振动、无角标、无亮灯、无 action；旧 `mwi_keepalive` 已删除。
  - `mwi_keepalive_low`：`startForeground` 拒绝 `IMPORTANCE_MIN` 时的 `IMPORTANCE_LOW` 静默兜底。
  - `mwi_updates`（脚本更新）、`mwi_scripts`（`GM_notification`）：默认重要性，保持不变。
- 常驻通知 ID：`1001`，无 actions；内容只有应用名与“点击返回游戏”，点击回游戏。更新通知和脚本
  通知使用其他 ID，避免覆盖常驻通知。
- MainActivity Intent extra（保留兼容）：`com.lgz.mwishell.RELOAD`（更新通知点击/动作）、
  `OPEN_SCRIPTS`、`EXIT`；单例/`singleTop` + `onNewIntent` 处理。保活通知本身不再有动作按钮。
- `NotificationHelper` 至少提供：
  - `showScriptNotification(Context, String scriptId, String title, String text)`
  - runtime 自己调用的更新通知/常驻通知辅助方法（含 `buildKeepAliveLowNotification` 兜底）。
- 首次启动加载层显示“正在从来源站点获取脚本（仅首次需要）”。刷新失败且一个脚本都没装好时：
  提供“重试 / 仍然进入游戏”。有部分脚本成功时可进入，并用 UI 标出失败原因。
- “退到后台”= Home/切换 App：不调用 `webView.onPause()`、`pauseTimers()`，
  不 `finish()`，不停止前台服务。旋转/分屏等 configChanges 不重建 WebView。
- 退出：仅 **更多 → 退出游戏**（含确认）/ 连续两次返回键 / 最近任务划掉 /
  `KeepAliveService.ACTION_EXIT` 兼容；不再有通知“退出”按钮。`onTaskRemoved` 要处理划卡片。
  Activity `onDestroy` 不能因配置变化误杀。下拉操作区展开时，返回键只收起，不计入双击退出。
- 前台服务：`specialUse` 类型（API 34+）+ 对应权限，`<property android:name=
  "android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE" .../>`；同时兼容 API 26–33。
  持有 `PARTIAL_WAKE_LOCK`；可加 WifiLock。Android 13+ 请求 POST_NOTIFICATIONS。
  提供电池优化请求与状态说明。
- WebChromeClient 要处理 JS alert/confirm/prompt（脚本会调用 confirm/alert）。
- 外部链接：milkywayidle.com / milkywayidlecn.com 在 WebView 内，其他 http(s) 交系统浏览器。
- 安全：Manifest 不导出除 launcher Activity 之外的组件；WebView 禁止 file access；
  JS bridge 只暴露所需方法；不用 cleartext。
- `WebView.setRendererPriorityPolicy(RENDERER_PRIORITY_IMPORTANT, false)`（API 26+）。
- Renderer 崩溃：`onRenderProcessGone` 返回 true 并重建/重载，显示错误层与重试。
- 顶部安全区（`TopSafeAreaSettings`，prefs `mwi_top_safe_area`）：`auto` 默认 true，`manual_dp`
  0–120；root 顶 padding=S，背景 `#0B1730`，页面从 S 下方开始。自动 = `displayCutout.top` 与
  API 31+ 顶部圆角半径取 max、floor 到 dp、cap 120（本机模拟器推荐 48dp）；手动拖动即切手动，
  改动即时应用并持久化；恢复自动回到 auto。与底部安全区设置互相独立；顶部 S 参与下拉
  open gap，底部安全区不参与。
- 底部安全区（`BottomSafeAreaSettings`，prefs `mwi_bottom_safe_area`：`auto` 默认 true、`manual_dp`
  原始 0–120）：`navMinDp = ceil(navBars.bottom/density)`（手势模拟器 24dp、三键 48dp）；
  `recommended = ceil(max(navPx, 底部 RoundedCorner 半径, displayCutout.bottom)/density)` cap 120；
  `effective = auto ? recommended : max(navMinDp, manual_dp)`；root 底 padding =
  `max(ime.bottom, round(effective*density), cutout.bottom)`，并同步 `bottomInsetPx` 给 Snackbar。
  `BottomSafeAreaSheet`（`sheet_bottom_safe_area.xml`：预览带+导航栏示意、动态 range、
  auto/recommended/restore/done）即时 apply/persist。导航模式切换由 WindowInsets 回调重算，无需
  重建 Activity；示例：手势 24dp / 三键 48dp / 手动 80dp。
- 下拉操作区（`PulldownContainer`）：页面到顶且手势起点在顶部触发区内才可开始下拉；72dp 阈值、
  阻尼 0.8、松手吸附/回弹；展开总空隙 `max(164dp, S_top + 116dp)`（底部安全区不参与）；3 个 56dp
  圆钮（重新载入 / 脚本管理 / 更多）；更多菜单 8 项按序为 检查脚本更新 / 脚本菜单 /
  保活状态与电池优化 / 顶部安全区 / 底部安全区 / 下拉触发区 / 退出游戏 / 关于；返回优先收起。
  底部常驻工具栏已移除。
- 下拉触发区（`PulldownTriggerSettings`，prefs `mwi_pulldown_trigger` / `height_dp`：默认 96、范围
  24–240）：`PulldownContainer.triggerZoneHeightPx` 从容器 y=0 即游戏页面顶部（顶部安全区下方）
  起算、全宽；仅 state CLOSED + atTop + ACTION_DOWN 的 y ≤ triggerZoneHeightPx 才可开始 PULLING，
  带外不拦截；展开状态的上滑/点空白/点页面/返回收起路径不变。`PulldownTriggerSheet`
  （`sheet_pulldown_trigger.xml`：预览带 / 滑块 / 恢复默认 / 完成）即时 apply/persist。
- atTop 探针：运行时自有 `__mwiShellRuntime.setAtTop(boolean)` bridge（与 engine 的
  `__mwiShellHost` 分离），`onPageFinished` 注入，每次 report 都上报；必须同时识别
  window/document 滚动与内部 `overflow-y:auto|scroll` 滚动容器（游戏首页主滚动是内部 div，
  不是 window）。
- 脚本管理弹窗（1.1.3）：自定义 Dialog（`Theme.MwiShell.Dialog`；window 宽 `min(屏宽-24dp, 600dp)`、
  高 `min(屏高-64dp, 86%屏高)`）；根 `LinearLayout` + `NestedScrollView`（`height=0dp, weight=1`）
  占中间剩余高度 + 底部自建 3 个等宽等距 `MaterialButton`（重新载入 / 关闭 / 检查更新）；
  整行可点 toggle 并保留 switch；状态/重载/Snackbar 逻辑不变。
- 设计依据：`designs/README.md`（下拉操作区）、`designs/TOP-SAFE-AREA.md`（顶部安全区）；设计图
  为 v1；1.1.4 增加底部安全区与下拉触发区，1.1.5 固定暗色主题；以本文件与 README 为准。

## 注入与 GM 兼容关键点

- WebView 不支持 `DOCUMENT_START_SCRIPT` 时，`install()` 返回 false；runtime 提示升级
  Android System WebView，并在 `onPageStarted` 调 `injectFallback()`。
- 只在 top frame 注入。bootstrap 很小；脚本正文必须通过同步 `@JavascriptInterface`
  从宿主按脚本取，不能把几 MB 的全部脚本塞进 `addDocumentStartJavaScript` 参数。
- 脚本在页面主世界执行（要 hook 页面 WebSocket）。每个脚本独立函数包装，把 GM grant
  与 `unsafeWindow` 作为参数注入。不要污染真实 `window.GM_*`。
- MWITools 会大量引用 `globalThis.GM_*` 和 `globalThis.unsafeWindow`；Sunny 用
  `eval("GM_getValue")` 等取词法 grant。必须让每个脚本的 `globalThis` 代理、
  `GM_info.script.version`、存储 namespace 各自隔离，且 direct eval 仍能取到 grant。
- `@run-at`：缺省按 document-idle；document-start 的脚本在 bootstrap 里同步运行；
  其他等 DOMContentLoaded/document.body。单脚本异常用 try/catch 隔离并报告。
- `GM_info.script` 至少含：name、version、downloadURL、updateURL、namespace、description、
  author、runAt、grant、match。`GM_info.scriptHandler` 可为 app 名。
- `GM.xmlHttpRequest` 与 legacy `GM_xmlhttpRequest` 都要支持回调和 Promise-like `.then`/`.catch`
  以及 `.abort()`；MWITools 会传 FormData 文本字段（multipart）与 camel/lower 回调。
  请求应带 WebView cookies；支持 responseType text/json/arraybuffer/blob。
- `GM_getValues(keys)`、`GM_setValues(obj)`、`GM_deleteValues(keys)`、`GM_listValues()`、
  `GM_addValueChangeListener` 都需要；批量路径要能处理最多 4096 个 key。
- `GM_addStyle` 要在 document-start 也安全；`GM_registerMenuCommand`/unregister 要工作；
  `GM_openInTab` 交系统浏览器；`GM_notification` 走系统通知。
- @require 的 `#sha256-...` 是 SHA-256 的 Base64；校验不通过不得安装脚本。

## 构建与验证

- builder 负责 SDK/Gradle/AVD 路径与 `tools/build.sh`，最终写清如何复现。
- QA 的验收报告在 `qa/REPORT.md`；1.1.3 验收 PASS 见 `qa/ADDENDUM-1.1.3.md`（历史）；1.1.4 FAIL
  见 `qa/ADDENDUM-1.1.4.md`（历史）；1.1.5 最终验收见 `qa/ADDENDUM-1.1.5.md`（结论 **PASS**）；
  必须包含实测证据和残余风险。
- 不夸大保活：前台服务 + wakelock + WebView renderer 优先级可大幅降低后台重载/挂起，
  但系统 WebView 的后台计时器节流、厂商省电策略不是应用能绝对保证的。README 要说明，
  并告诉用户在系统设置里允许后台运行/关闭电池优化。
- 不要把附件里的脚本正文、测试源文件复制到 `app/src/main` 或 APK。
