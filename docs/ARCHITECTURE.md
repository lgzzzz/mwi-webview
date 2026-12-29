# 银河奶牛放置 · Android WebView 壳

## 目标

为 Android 手机做一个可安装的 WebView 壳：

- 启动后直接打开固定地址
  `https://www.milkywayidle.com/game?characterId=681769`。
- 应用切到后台后，页面与 WebView 保持运行，直到用户明确退出。
- 6 个油猴脚本正文、`@require` 依赖和 `@resource` 资源内置在 APK 的 `assets/scripts/` 中，
  首次启动离线写入 SQLite；版本检查只比较远端 metadata 并提醒，不下载正文、不写脚本、不自动升级。
- 提供开启/停用脚本、检查脚本版本、重新加载、脚本菜单、保活状态、顶部/底部安全区、下拉触发区等入口。
- 应用自身更新：**更多 → 检查应用更新** 手动检查远端清单，用户确认后下载并校验 APK，再交给
  系统安装器安装；不自动检查、不自动安装。

## 固定参数

- 源码根目录：仓库根（GitHub 仓库 `lgzzzz/mwi-webview`，克隆目录 `mwi-webview/`；原始开发机为
  `/Users/lz/Documents/deepseek-harness/default-workspace/mwi-shell`）
- applicationId / namespace：`com.lgz.mwishell`
- 应用名：`银河奶牛放置`
- minSdk 26，compileSdk 35，targetSdk 35
- versionCode 17，versionName `1.5.0`（启动日志实时上传与 `lgz` 日志托管；远程 `update.json`
  仍为 1.4.1 / versionCode 16，1.5.0 未发布）
- Java 17 源码级别；Java/Kotlin 均可但请保持 Java 为主，避免额外插件。
- 依赖：appcompat 1.7.0、material 1.12.0、webkit 1.12.1、okhttp 4.12.0
- 主 Activity：`com.lgz.mwishell.MainActivity`
- 主包放 runtime；油猴引擎放 `com.lgz.mwishell.engine`；应用更新放 `com.lgz.mwishell.update`；
  启动日志上传放 `com.lgz.mwishell.startuplog`
- 1.5.0 最终验收构建（本地构建产物，`dist/` 已 gitignore、不入库）：
  `dist/mwi-shell-1.5.0-debug.apk`（10,079,021 B；SHA-256
  `a15247b70d4ef56d3aecd818f2cda9718cfa32f59804a1a4758ee893a849fb2f`；v2 调试签名）。
  1.5.0 release 未构建（工作树缺少 release 签名材料）。
- 当前已发布版本仍为 1.4.1（versionCode 16，本地构建产物，不入库）：
  `dist/mwi-shell-1.4.1.apk`（7,419,622 B；SHA-256
  `b0a5a1c4bc84d09f20c3da833e3ec5e7f583ddb809a318d47ce5d2034f7521e3`）
- 上一版 1.4.0（versionCode 15，首个包含应用自更新能力的版本）的本机产物保留为
  `dist/mwi-shell-1.4.0.apk`（7,419,618 B；SHA-256
  `f1f302ec1a683ae79e7f82cb0067813bc596c645db5c35aee171f4ecdf822c95`），未改动。

## 工作分工与写作用域

| 角色 | 负责 | 不要改 |
|---|---|---|
| builder | Gradle/SDK/模拟器/签名/构建脚本/dist | app/src 下业务代码 |
| engine | `app/src/main/java/com/lgz/mwishell/engine/**`、`app/src/main/assets/**`、`app/src/test/**` | runtime/res/manifest/build |
| runtime | `com.lgz.mwishell` 根包 Java、`AndroidManifest.xml`、`app/src/main/res/**` | engine/assets/build |
| qa | `docs/qa/**` | 产品代码（除非 lead 另行明确） |
| lead | 接口约定、集成评审、最终说明 | — |

接口如需变更，改动方先消息通知 runtime 和 lead。所有构建/验证在共享目录内进行。
源码之外的工具链不随仓库分发（原始开发机放在 `/Users/lz/Desktop/lgz/`）；新电脑的环境准备见
[CONTINUE.md](CONTINUE.md)。临时文件/日志放系统临时目录（原始开发机为 `/private/tmp/`）。
签名材料只保存在私有备份中，不提交；见 [SIGNING.md](SIGNING.md)。

## 内置脚本资产与来源目录

`app/src/main/assets/scripts/` 是脚本正文的唯一来源：

- `<id>.user.js`：6 个脚本，id 顺序为 `edible`、`labyrinth`、`combat-bridge`、`mwitools`、
  `ranged`、`sunny`，也是启用/注入顺序；
- `requires/`：5 份 `@require` 正文，目录为 `chartjs-4.3.3`、`chartjs-plugin-zoom-2.0.1`、
  `expr-eval-2.0.2`、`hammer-2.0.8`、`lz-string-1.5.0`；
- `require-map.txt`：每行 `@require URL<TAB>asset 相对路径`，`#` 开头为注释。6 条 URL 映射到
  5 份正文：两处 lz-string URL 共用 `requires/lz-string-1.5.0/lz-string.min.js`。
- `resources/`：`@resource` 正文；当前 1 份 `resources/mwiCombat.json`（387,249 B，SHA-256
  `d789231ed3fcb567d9551ddcad66151e8585c8154be5c4cb0161a49051096326`，Base64
  `14kjHtP8tWfZVR3crWYVHoWFyBVL5cTLAWGkkFEJYyY=`，与 MWITools 头部的 `@resource` 声明一致）；
- `resource-map.txt`：与 `require-map.txt` 同格式，每行 `@resource URL<TAB>asset 相对路径`，`#`
  开头为注释；URL 键是 `@resource` URL 去掉末尾 `#sha256-...` 片段后的值（解析器已剥离）。当前
  1 条映射：
  `https://raw.githubusercontent.com/YangLeda/Userscripts-For-MilkyWayIdle/60e0b844c41ce6a03a589d00d62bfbf00db55ab7/src/features/combat-power/snapshot.json`
  → `scripts/resources/mwiCombat.json`。

内置版本：食用工具 0.516、迷宫 1.6.10、新战斗 1.2.20、MWITools 26.4.28（内置修改版）、
Ranged Way Idle 8.23、Sunny's MWI 增强 2.0.21。`combat-bridge` 本次未升级（mwisim.org 源站
当前不可达，保留 1.2.20）。MWITools 26.4.28 头部声明 `@grant GM_getResourceText` 与
`@resource mwiCombat`。

`ScriptCatalog.SOURCES` 保留 6 个来源的展示信息与 URL，供 `MetaUpdateChecker` 查 metadata；
`downloadUrl` 只做字段兼容，从不请求。`updateUrl` 用于版本检查（metadata .meta.js，或
`combat-bridge` 的完整脚本 URL，只解析其文件头）；若 metadata 里给出新的 `@updateURL`，
`recordCheck` 会记录供下次检查使用。

| id | 名称 | 内置版本 | updateUrl（仅 metadata） |
|---|---|---:|---|
| `edible` | [银河奶牛]食用工具 | 0.516 | https://js.nainai.eu.org/proxy/https://update.greasyfork.org/scripts/499963/%5B%E9%93%B6%E6%B2%B3%E5%A5%B6%E7%89%9B%5D%E9%A3%9F%E7%94%A8%E5%B7%A5%E5%85%B7.meta.js |
| `labyrinth` | 迷宫胜率计算器 | 1.6.10 | https://js.nainai.eu.org/proxy/update/https://update.greasyfork.org/scripts/566829/%E8%BF%B7%E5%AE%AB%E8%83%9C%E7%8E%87%E8%AE%A1%E7%AE%97%E5%99%A8.meta.js |
| `combat-bridge` | 新战斗模拟数据助手 | 1.2.20 | https://mwisim.org/scripts/combat-data-bridge.user.js |
| `mwitools` | MWITools | 26.4.28（内置修改版） | https://js.nainai.eu.org/proxy/https://update.greasyfork.org/scripts/494467/MWITools.meta.js |
| `ranged` | Ranged Way Idle | 8.23 | https://js.nainai.eu.org/proxy/update/https://update.greasyfork.org/scripts/535671/Ranged%20Way%20Idle.meta.js |
| `sunny` | Sunny's MWI 增强 | 2.0.21 | https://js.nainai.eu.org/proxy/update/https://update.greasyfork.org/scripts/577171/Sunny%27s%20MWI%20%E5%A2%9E%E5%BC%BA.meta.js |

Ranged Way Idle 头部声明与 MWITools >= 26.4 存在已知兼容问题。UI 必须展示这条提示，
但**不要擅自替用户关闭**任何一个脚本，默认 6 个都启用。

## 内置 seed、升级与版本检查

- **seed**：`BuiltinSeeder.seed(ScriptCatalog.SOURCES, assets, store)` 由 `UserscriptEngine`
  在构造时同步调用（`seedBuiltins()`），发生在 `install()` / `loadUrl` 之前。逐个读取 asset、
  `MetaParser.parse` 文件头、按 `require-map.txt` 取每个 `@require` 正文、按 `resource-map.txt`
  取每个 `@resource` 正文；`@require` / `@resource` 带 `#sha256-...` 时先用
  `HashUtil.verifySha256Base64` 校验。读取 `require-map.txt` / `resource-map.txt` 失败分别记
  `require-map: ...` / `resource-map: ...` 并终止（不 seed 任何脚本）。单个脚本的问题记入
  `errors` 并跳过该脚本：缺映射或 asset（`未内置 @require: <url>` /
  `未内置 @resource: <name> <url>`）、哈希不符（`@require SHA-256 校验失败: <url>` /
  `@resource SHA-256 校验失败: <name>`）；该脚本不调用 `saveInstalled`，旧脚本行与旧
  `requires`/`resources` 保持不变，其余脚本照常 seed。全程离线。
- **bundle 指纹**：`BuiltinSeeder.bundleHash(code, requires, resources)` 对固定前缀
  `mwi-builtin-bundle-v1\n`、脚本 code 和每个 require 的 url/code 做 SHA-256（Base64）；当
  `resources` 非空时追加段前缀 `mwi-builtin-resources-v1\n`，每个 resource 按 `0x04` + name +
  `0x05` + url + `0x06` + code + `0x07` 写入（require 段为 `0x01` + url + `0x02` + code +
  `0x03`）。无 `@resource` 的脚本输出与旧两参算法逐字节一致，因此不会因本次资源支持而重写。
  结果写入 `scripts.bundle_hash`。该 id 已 `installed` 且指纹相同 → 不写；首次安装或指纹变化 →
  写 `code`/meta/`requires`/`resources`，并沿用原有的 `enabled` 与 `ord`。`saveInstalled(row,
  requires, resources)` 在同一事务内更新 `scripts` 行，删除并重写该脚本的 `requires` 与
  `resources`（按列表顺序写 `position` 0..n-1）；`script_values` 表从不删除，GM 存储、购物车、
  战斗历史因此保留；新装脚本 `enabled` 默认 1。
- **数据库**：`ScriptStore.DB_VERSION = 3`。`onCreate` 与 `onUpgrade` 共用 `RESOURCES_TABLE_SQL`：
  `CREATE TABLE IF NOT EXISTS resources (script_id TEXT NOT NULL, position INTEGER NOT NULL,
  name TEXT NOT NULL, url TEXT NOT NULL, code TEXT NOT NULL, PRIMARY KEY (script_id, position))`。
  迁移纯增量：v1→v2 只执行 `ALTER TABLE scripts ADD COLUMN bundle_hash TEXT`；v2→v3 只执行
  `CREATE TABLE IF NOT EXISTS resources ...`；不 DROP、不删行、不重建 `scripts` / `requires` /
  `script_values`，已有数据（启用状态、顺序和 GM 存储）全部保留。
- **大文本读取**：`ScriptStore.loadCode(id)` / `loadRequires(id)` / `loadResources(id)` 先用
  `length()` 取长度，再以 `substr()` 每次读 256K 字符拼接，避免 `SELECT code` 整行超过 Android
  CursorWindow（约 2MB）触发 `SQLiteBlobTooBigException`。内置 MWITools 为 2,079,868 B，必须走
  分块读取；`loadResources` 先按 `position ASC` 读 `length(code)`，再分块读每个资源正文。
- **失败**：`seedBuiltins()` 返回是否六个都装好，错误摘要由 `getSeedError()` 提供（按
  `id: reason` 记录）；`hasInstalledScripts()` 看是否已有安装成功的脚本。单个脚本的
  `@require`/`@resource` 失败不会删除它已安装的旧行。runtime 用这两个接口显示初始化失败并
  提供“重试 / 仍然进入游戏”；不会改成联网下载。
- **bundle 缓存与预热**：`GmBridge.getScriptBundle` 按 `scriptId` 缓存最终 JSON
  （`ConcurrentHashMap`）；每次失效递增 generation（`AtomicLong`）并清空缓存，构建期间若 generation
  已变化或 bridge 已关闭则跳过回写，避免旧值覆盖新状态；只缓存非 `"{}"` 的结果，`close()` 清缓存。
  `warmScriptBundle(scriptId)` 不经 WebView/JS bridge，只读 SQLite 并填缓存。`UserscriptEngine`
  在 `seedBuiltins()` 成功后清缓存并异步预热全部 enabled+installed 脚本：按 document-start →
  document-body → document-end → document-idle 稳定排序（同组保持目录顺序），单线程 daemon
  `mwi-bundle-prefetch` 逐个预热，每个脚本前检查 `closed`，异常只记日志；seed 失败/异常、`setEnabled`
  （清缓存后重新预热）、`shutdown`/`close` 都会使缓存失效。`getScriptBundle` 的
  `@JavascriptInterface` 签名和 bootstrap 的 prepare→getScriptBundle→start→ok 顺序不变；返回的
  bundle JSON（`GmBridge.buildScriptBundle` 读取 `store.loadResources(scriptId)`）新增
  `"resources":[{"name","url","code"}]`（无资源脚本为 `[]`，所有字符串经 `JSONObject.quote`
  转义），缓存、generation 失效与预热逻辑不变。
- **版本检查（并行 + deadline）**：`UserscriptEngine.refresh(true)` 调用
  `MetaUpdateChecker.check(checkUpdates, store, fetcher, executor, deadlineMs)`。每个已安装脚本的
  fetch + parse + 版本比较 + follow update/download URL 计算各自作为 `FutureTask` 提交到共享的
  6 线程 daemon `mwi-meta-fetch`（最多 6 路并行），整轮 deadline 10 秒，按 `ScriptCatalog.SOURCES`
  顺序回收。worker 绝不访问 Store；所有 `recordCheck` 都在 refresh 线程按目录顺序写一次：成功写
  follow update/download URL，失败或超时写错误并把两个 URL 传 `null` 以保留旧值；超时文案
  `检查超时`，未完成任务 `cancel(true)` 后晚到结果被丢弃，不会晚写；`ready` 最后统计。原有
  `check(boolean, Store, Fetcher)` 仍为直接执行器同步串行，保持旧测试语义。
  HTTP 请求走独立的 `metaHttp`：从共享 `http` 以 `newBuilder()` 派生并使用独立 `Dispatcher`，
  connect 4s / read 6s / write 4s / callTimeout 8s，保留重定向与 `retryOnConnectionFailure`；
  共享 `http`（供 `GmBridge`/`GM_xmlhttpRequest` 使用）的超时不变。每个请求记录 host、耗时和
  ok/失败原因（不打印完整 URL/query）。刷新仍由静态单线程 `REFRESH_EXECUTOR` 串行、回调仍经
  `mainHandler` 回主线程，`App` 的合并、节流与通知去重语义不变。

## Engine 对外 API（`com.lgz.mwishell.engine`）

由 engine 提供，runtime 直接调用。名字/字段可按实现微调，但必须保持等价并通知 runtime。

```java
public final class ScriptRecord {
    public String id, name, version, description, author, runAt, notice, error;
    public String updateUrl, downloadUrl;
    public boolean enabled, installed;
    public long lastCheckedAt;
}

public final class AvailableUpdate {
    public final String id, name, currentVersion, latestVersion;
}

public final class RefreshResult {
    public List<String> updated;          // 1.2.0 起恒为空（保留兼容）
    public List<String> installed;        // 1.2.0 起恒为空（保留兼容）
    public List<String> errors;           // 失败摘要
    public List<AvailableUpdate> availableUpdates; // 远端版本更高的脚本；不自动升级
    public int ready;                     // 当前 enabled && installed 的数量
}

public final class UserscriptEngine {
    public UserscriptEngine(Context context, WebView webView); // 构造时已同步 seed
    public boolean seedBuiltins();     // 幂等；初始化失败后的本地重试
    public String getSeedError();      // 最近一次 seed 错误摘要；成功为 null
    public boolean install();          // 主线程，loadUrl 前调用；装桥 + addDocumentStartJavaScript
    public boolean isDocumentStartSupported();
    public void injectFallback();      // runtime 在 onPageStarted 调，作为旧 WebView 的降级
    public boolean hasInstalledScripts(); // 是否至少有一个脚本已写入（不论是否启用）
    public boolean hasReadyScripts();     // 是否至少有一个 enabled && installed
    public void refresh(boolean checkUpdates, Consumer<RefreshResult> cb);
    public List<ScriptRecord> getRecords(); // 新列表快照；含 6 条，可被 UI 线程调用
    public void setEnabled(String id, boolean enabled); // 持久化
    public List<MenuCommand> getMenuCommands();
    public void invokeMenuCommand(String commandId);
}
```

- `install()` 负责 `webView.addJavascriptInterface(bridge, "__mwiShellHost")`；
  runtime 不要重复注册。`install()` 必须在 WebView 首次 `loadUrl` 之前调用。
- 构造函数在 `store.ensureCatalog(...)` 后同步 `seedBuiltins()`，所以在 `install()` /
  `loadUrl` 前 `hasInstalledScripts()` 已反映 seed 结果；seed 成功无需等待网络。seed 成功后
  清空 bundle 缓存并在后台预热 enabled+installed 脚本；`setEnabled` 后清缓存并重新预热。
- `refresh(true)` 调用 `MetaUpdateChecker.check`：只取 6 个来源的 metadata（或脚本头）并比较
  `@version`，比当前高就放进 `availableUpdates`；6 个请求在共享 worker 池并行，单请求受
  `metaHttp` 的 callTimeout 8s 约束，整轮 deadline 10s，超时/失败的脚本只记入 `errors`，不影响其他
  脚本；所有 `recordCheck` 在 refresh 线程按目录顺序执行。只记录检查时间/错误/后续 URL，**不下载
  `@downloadURL` 或 `@require`，不写脚本，也没有 save-install 入口**。`updated`、`installed`
  恒为空。`refresh(false)` 不联网，只返回 `ready` 计数（必要时报未安装错误）。
- `refresh` 在后台线程执行、回调切回主线程；并发调用会合并到同一个进行中的 job；异常收进
  `errors`，不抛给调用方。刷新后**不要自动 reload WebView**。
- `getMenuCommands()` 返回 `MenuCommand{ id, scriptId, label }`；命令回调经
  `invokeMenuCommand(id)` 在页面执行。菜单命令、脚本错误等由页面运行时注册；页面 reload
  后旧命令自然作废。
- 不要求 engine 直接发系统通知；版本提醒由 runtime 用 `availableUpdates` 构造；
  GM_notification 的实现可调用 runtime 的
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
  - `mwi_updates`（脚本版本提醒）、`mwi_scripts`（`GM_notification`）：默认重要性。
- 常驻通知 ID：`1001`，无 actions；内容只有应用名与“点击返回游戏”，点击回游戏。版本提醒
  （ID `1002`）和脚本通知使用其他 ID，避免覆盖常驻通知。
- MainActivity Intent extra（保留兼容）：`com.lgz.mwishell.RELOAD`、`OPEN_SCRIPTS`、`EXIT`；
  单例/`singleTop` + `onNewIntent` 处理。保活通知没有动作按钮；**版本提醒通知没有任何
  action，`contentIntent` 只是 `openAppIntent`（不带 `EXTRA_RELOAD`）**，点击只打开应用，
  不会 reload。
- `NotificationHelper` 至少提供：
  - `showScriptNotification(Context, String scriptId, String title, String text)`
  - `boolean showUpdateNotification(Context, String text)`：`mwi_updates` 渠道、通知 ID `1002`、
    无 action、`openAppIntent`、`autoCancel` + BigText；标题 `update_notification_title`
    “发现脚本新版本”，正文 `update_notification_content`。没有通知权限时返回 `false`，不记已提醒。
  - `cancelUpdateNotification()` 取消这条通知；`buildKeepAliveLowNotification` 兜底。
- 版本检查（`App` / `MainActivity`）：启动/回到前台做 10 分钟节流，保活服务每 30 分钟检查，
  也可以手动点 **更多 → 检查脚本更新** 或脚本管理里的 **检查版本**。`App.finishRefresh(result)`
  从 `availableUpdates` 生成按 `id@latestVersion` 排序的签名，pref `update_notified_signature`
  去重：新签名且 `showUpdateNotification` 返回 true 才记下；同一个签名只提醒一次；没有更新且
  之前提醒过时清空 pref 并 `cancelUpdateNotification()`。`lastCheckStartedAt` 在检查完成时更新。
  自动检查错峰：`maybeCheckUpdatesOnForeground()` 在 `FIRST_FETCH_LOADING`、`FIRST_FETCH_FAILED`
  或 `PAGE_LOADING` 时直接跳过；冷启动自动检查由 `completeStartupTrace()` 在切到 `PAGE_READY` 之后、
  `trace.complete()` 之前触发（保留本轮灰显的后台版本检查行）；回到前台时只有页面不处于
  `PAGE_LOADING`/`FIRST_FETCH_*` 才按 10 分钟节流检查；手动检查与保活服务 30 分钟周期检查不受
  错峰影响。
- 脚本管理（`MainActivity`）：`availableUpdateVersions` 按脚本 id 记录远端最新版本，行里显示
  “发现新版本：当前 → 最新（仅提醒，不会自动更新）”；顶部状态用 `scripts_status_updates_found`
  （发现 N 个脚本有新版本（仅提醒，不会自动更新））、`scripts_status_up_to_date`
  （所有脚本均为最新版本）、`scripts_status_mixed` / `scripts_check_errors` /
  `scripts_check_incomplete` 等；检查按钮文案 `scripts_check_update` =“检查版本”。检查失败
  只显示错误，不改变已安装脚本。
- 首次启动：`createWebViewAndEngine()` 之后，若 `engine == null` 显示 `engine_init_failed`；
  否则若 `!engine.hasInstalledScripts()` 就 `showBuiltinSeedFailure(engine.getSeedError())`
  （`UiMode.FIRST_FETCH_FAILED`，加载层“内置脚本初始化失败”，按钮“重试 / 仍然进入游戏”），
  否则直接 `loadGameUrl()`。重试走 `retryBuiltinSeed()` → `engine.seedBuiltins()`，成功
  `loadGameUrl()`，失败仍停在该层；“仍然进入游戏”走 `enterAnyway()`。加载文案
  `first_run_loading` =“正在准备内置脚本…”。**没有 `startFirstRunFetch`，seed 失败也不联网
  下载脚本正文**。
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
  JS bridge 只暴露所需方法；除应用更新主机 `101.133.156.172` 外不使用明文（见「应用自更新」）；
  启动日志上传复用同一主机的明文放行，使用独立 Bearer 令牌鉴权（见「启动日志实时上传」）；
  FileProvider `com.lgz.mwishell.fileprovider` 不导出，仅通过临时 URI 授权把 `cacheDir/updates/`
  下的安装包交给系统安装器。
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
  圆钮（重新载入 / 脚本管理 / 更多）；更多菜单 9 项按序为 检查脚本更新 / 检查应用更新 /
  脚本菜单 / 保活状态与电池优化 / 顶部安全区 / 底部安全区 / 下拉触发区 / 退出游戏 / 关于；
  返回优先收起。底部常驻工具栏已移除。
- 下拉触发区（`PulldownTriggerSettings`，prefs `mwi_pulldown_trigger` / `height_dp`：默认 96、范围
  24–240）：`PulldownContainer.triggerZoneHeightPx` 从容器 y=0 即游戏页面顶部（顶部安全区下方）
  起算、全宽；仅 state CLOSED + atTop + ACTION_DOWN 的 y ≤ triggerZoneHeightPx 才可开始 PULLING，
  带外不拦截；展开状态的上滑/点空白/点页面/返回收起路径不变。`PulldownTriggerSheet`
  （`sheet_pulldown_trigger.xml`：预览带 / 滑块 / 恢复默认 / 完成）即时 apply/persist。
- atTop 探针：运行时自有 `__mwiShellRuntime.setAtTop(boolean)` bridge（与 engine 的
  `__mwiShellHost` 分离），在 `onPageCommitVisible` 与 `onPageFinished` 幂等注入（启动面板可能在
  `onPageFinished` 之前收起），每次 report 都上报；必须同时识别
  window/document 滚动与内部 `overflow-y:auto|scroll` 滚动容器（游戏首页主滚动是内部 div，
  不是 window）。
- 长按 guard（1.1.6）：`NoTextSelectionGuard.INJECTION_JS` 向**主 WebView** 注入 CSS
  `*:not(input):not(textarea):not([contenteditable]){user-select:none!important;
  -webkit-user-select:none!important;-webkit-touch-callout:none!important;}`（input/textarea/
  `[contenteditable]` 恢复 `text`）以及 document capture 阶段的 `selectstart` / `contextmenu` /
  `dragstart` 拦截（只对非可编辑 target preventDefault）。注入点在 `MwiWebViewClient` 的
  `onPageCommitVisible` 与 `onPageFinished`；style id 为 `mwi-shell-no-select-style`，
  安装标记 `window.__mwiShellLongPressGuardInstalled`。不覆盖 popup、iframe 和 native 对话框；
  JS prompt/输入框等正常。
- 脚本管理弹窗（1.1.3）：自定义 Dialog（`Theme.MwiShell.Dialog`；window 宽 `min(屏宽-24dp, 600dp)`、
  高 `min(屏高-64dp, 86%屏高)`）；根 `LinearLayout` + `NestedScrollView`（`height=0dp, weight=1`）
  占中间剩余高度 + 底部自建 3 个等宽等距 `MaterialButton`（重新载入 / 关闭 / 检查版本）；
  整行可点 toggle 并保留 switch；出现可用新版本时行内显示当前 → 最新版本及“仅提醒”文案。
- 设计依据：`docs/designs/README.md`（下拉操作区）、`docs/designs/TOP-SAFE-AREA.md`（顶部安全区）；设计图
  为 v1；1.1.4 增加底部安全区与下拉触发区，1.1.5 固定暗色主题，1.1.6 长按 guard，1.2.x 内置脚本、
  版本只提醒、MWITools DPS 便签卡与归因；以本文件与 README 为准。

## 页面生命周期与启动日志（1.4.x）

`StartupTrace` 的步骤 ID 与顺序保持不变：`app.init`、`ui.init`、`webview.create`、
`scripts.seed`、`scripts.install`、`page.load`、`page.inject`、各启用脚本（按 `@run-at` 稳定排序）、
`page.domready`、`page.resources`；脚本版本检查另加后台步骤 `bg.version_check`。后台步骤
（`page.resources`、`bg.version_check`）灰显“后台·不阻塞”，不计入当前项与总耗时。

- **页面步骤**：`preparePageStartupSteps()` 定义页面步骤；`page.load` 在 `startPageLoadStep()` 开始；
  `page.resources`（“游戏页面加载”，`background=true`）在 `onPageStarted` 开始、`onPageFinished`
  结束并记录实际耗时。trace 已完成后晚到的 `onPageFinished` 仍可补记该后台步骤（logcat 带
  `(late, background)`，面板仍处于 2 秒保持期时刷新该行），但不会关闭面板或清掉 2 秒保持。
- **可交互完成边界**：bootstrap 的 `dom-ready` 事件（DOMContentLoaded；文档已就绪时立即触发）先完成
  `page.domready`，再进入可交互流程。`onPageFinished` 兜底：trace 未完成且 `page.domready` 尚未终态时
  把它标记完成并进入同一流程。可交互流程在 `PAGE_LOADING` 时置 `startupPanelHoldActive=true` 并切到
  `PAGE_READY`，幂等安装 at-top 探针；等待本轮全部启用脚本步骤终态——全部终态立即
  `completeStartupTrace()`，否则 2 秒 fallback 后收尾（未上报的脚本标记为跳过）。这取代了旧流程
  “`onPageFinished` 才切 `PAGE_READY` / 等待脚本”。
- **15 秒兜底**：`STARTUP_INTERACTIVE_TIMEOUT_MS = 15000` 在 `startPageLoadStep()` 调度、在
  `handleStartupPageStarted()` 重置；`cancelStartupCompletionCallbacks()`、完成、错误层与 trace 重启
  都会取消。超时且页面不处于 `PAGE_ERROR`/`FIRST_FETCH_*` 时记录日志、输出 `PagePerf` 并调用
  `completeStartupTrace()`；不显示错误层，未完成的 `page.domready` 用
  `startup_detail_page_timeout` 跳过、脚本沿用脚本超时文案，后台 `page.resources` 留待晚到的
  `onPageFinished`。真实主 frame 错误 / HTTP / SSL / 渲染崩溃仍优先，错误层接管后不会被超时覆盖。
- **二次导航**：同一 trace 内再次触发顶层 `onPageStarted`（`handleStartupPageStarted`）时，取消旧的
  脚本等待与 fallback/超时/hide 回调，`resetStep` 重置 `page.inject`、全部脚本步骤、`page.domready`、
  `page.resources`，清空 `scriptPrepareAtMs`/`scriptStartAtMs`/`scriptCompileMs`，重新开始
  domready/resources 并重排 15 秒超时，避免上一文档的终态让新一轮提前完成；`page.inject` 的终态也会被
  重置，等待新的 `pageBoot`。`PAGE_ERROR`/`FIRST_FETCH_FAILED` 之后的导航不会复活失败步骤。
- **完成收尾**：`completeStartupTrace()` 取消 fallback、15 秒超时与 hide 回调，必要时先切
  `PAGE_READY`；`finalizeLingeringStartupSteps()` 跳过后台 `page.resources`，把未完成的非后台步骤标
  `SKIPPED`（`page.domready` 用页面超时文案、脚本用脚本超时文案）；然后在 `trace.complete()` 之前调用
  `maybeCheckUpdatesOnForeground()`，因此本轮仍能看到灰显的后台版本检查行且检查在页面可交互后才开始。
  `trace.complete()` 后面板保持约 2 秒自动收起，也可点击收起。
- **页面回调**：`onPageCommitVisible` 记录相对页面开始的耗时，并幂等安装 at-top 探针和长按 guard；
  `onPageFinished` 记录 `afterPageStart`、输出 `PagePerf`、再次幂等安装探针/guard；错误页
  （`PAGE_ERROR`/`FIRST_FETCH_*`）不得完成后台资源步骤或覆盖错误层。
- **`StartupTrace.resetStep(id)`**：未完成 trace 中把已有步骤恢复为 `PENDING`、起止时间清零、
  `detail=""`，不影响其他步骤、定义顺序与总耗时；trace 已完成或 id 为空/不存在时安全 no-op。
  用于二次导航以及脚本步骤重跑。
- **性能诊断**：`PagePerf.log(webView, phase, tag)` 在 `dom-ready`、`onPageFinished` 和交互超时通过
  `evaluateJavascript` 读取 Navigation Timing / Resource Timing，异步回主线程后以
  `[perf] <phase> <json>` 写入 `MwiMain` logcat：`readyState`、`now`、`responseStart`/`responseEnd`/
  `domInteractive`/`dcl`/`loadStart`/`loadEnd`/`transferSize`、资源数与最慢 5 个资源（URL 去掉 query
  并截断，含 `startTime`/`duration`/`initiatorType`）。不可用、空 WebView 或异常时安全返回，不阻塞
  主线程，不修改 bootstrap。

## 应用自更新（1.4.0）

手动检查、用户确认后下载、强校验后交给系统安装器；脚本更新（仅提醒）逻辑不变。实现位于
`app/src/main/java/com/lgz/mwishell/update/`，UI 接入在 `MainActivity`（菜单 id
`action_check_app_update`，对话框由 `AppUpdateController.Phase` 驱动）。1.4.1（versionCode 16）
仅提升应用版本号，作为远程 `update.json` 的更新目标以验证应用内自更新，不改变本节的约定。
1.5.0（versionCode 17）同样不改变本节的约定；远程 `update.json` 仍为 1.4.1，未发布 1.5.0。

- 入口与清单地址：**更多 → 检查应用更新**；清单 URL 固定为
  `http://101.133.156.172:18080/mwi/update.json`（`AppUpdateController.MANIFEST_URL`）。
  每次点击重新请求清单；不后台自动检查。
- 清单 schema（`UpdateManifest` + `StrictJson`）：JSON 对象，字段必须恰好是
  `versionCode`（JSON 整数，1..2147483647）、`versionName`（1–40 字符，无首尾空白与控制字符）、
  `apkUrl`（http/https 绝对 URL，≤2048 字符，无 userinfo / 空白 / `#` 片段）、`sha256`
  （64 位十六进制，接受大小写并规范为小写）、`sizeBytes`（整数，1..157,286,400，即 150 MiB）、
  `changelog`（字符串或 `null`，≤4000 字符，允许 `\n \r \t`）。缺失、未知、重复字段，小数 /
  指数，非对象根，超出 64 KiB 的响应与无效 UTF-8 均拒绝。
- 同源（`UpdateUrls`）：`apkUrl` 必须与清单 URL 的 scheme / host / 有效端口相同（默认端口
  80/443 参与归一，host / scheme 不区分大小写，带 userinfo 的 URL 无效）。清单与 APK 的重定向
  均手动处理（OkHttp `followRedirects(false)`），最多 3 次，目标必须是同源 http(s) URL；
  非 200、空响应、超时与 IO 错误均转为中文失败原因。
- 版本判定（`UpdatePolicy`）：仅当清单 `versionCode > BuildConfig.VERSION_CODE` 进入
  `UPDATE_AVAILABLE`（弹窗显示当前版本、新版本名称与 `versionCode`、安装包大小、更新说明；
  按钮“立即更新 / 稍后”）。等于或更低都显示“已是最新版本”，不提供降级。
- 下载（`UpdateDownloader` + `UpdateApkStore`）：OkHttp 连接 15 秒 / 读取 30 秒 / 写入 30 秒，
  清单调用总时长 30 秒；请求带 `Accept-Encoding: identity`。流式写入
  `cacheDir/updates/mwi-shell-<versionCode>.apk.part`，按已下载字节上报进度（约 100ms 节流）；
  超过 `sizeBytes` 立即中止；结束后校验字节数与 SHA-256 均一致，再改名为同名 `.apk`。失败或
  取消删除 `.part` 与该版本 `.apk`；开始下载时清理其他 `mwi-shell-*` 版本的 `.apk` / `.apk.part`，
  不触碰 `updates/` 下其他文件。
- 安装前校验（`ApkInstallVerifier` + 纯 JVM `ApkVerification`）：下载完成后以及每次安装前都在
  IO 线程重新核对文件存在、大小与 SHA-256，并用 PackageManager 读取下载的 APK 与已安装应用：
  - 包名必须为 `com.lgz.mwishell`；
  - APK 的 `versionCode` 必须等于清单且严格大于当前 `BuildConfig.VERSION_CODE`；
  - 签名证书 SHA-256 集合必须一致：API 28+ 用 `PackageInfo.signingInfo.getApkContentsSigners()`
    （为空时回退单签名证书历史），API 26/27 用 `signatures`；
  - 任一失败：删除待安装包、清 pending、进入 `INSTALL_FAILED`（可重试重新下载）。
- 系统安装（`MainActivity`）：Manifest 增加 `REQUEST_INSTALL_PACKAGES`；
  `androidx.core.content.FileProvider` 的 authority 为 `${applicationId}.fileprovider`
  = `com.lgz.mwishell.fileprovider`，`exported=false`、`grantUriPermissions=true`；
  `res/xml/file_paths.xml` 仅暴露 `<cache-path name="updates" path="updates/" />`。以
  `Intent.ACTION_VIEW` + `content://` URI + `FLAG_GRANT_READ_URI_PERMISSION` + ClipData +
  MIME `application/vnd.android.package-archive` 调起系统安装器。
- 状态机（`AppUpdateController`，进程级单例）：状态只在主线程读写；网络 / 文件 IO 在单线程
  `mwi-app-update` executor，结果经主线程 Handler 回传；监听器为弱引用，Activity `onDestroy`
  解除监听并关闭对话框。流转：`IDLE → CHECKING → UPDATE_AVAILABLE | UP_TO_DATE | CHECK_FAILED`；
  `UPDATE_AVAILABLE → DOWNLOADING → READY_TO_INSTALL | DOWNLOAD_FAILED | INSTALL_FAILED`；
  `CHECK_FAILED / DOWNLOAD_FAILED / INSTALL_FAILED` 可重试，终态经“稍后 / 知道了 / 关闭”回
  `IDLE`。`READY_TO_INSTALL` 时点“稍后”只关闭对话框，保留待安装包；再次点击菜单会重新显示
  “更新已下载”。
- 未知来源与持久化（SharedPreferences `mwi_app_update`，键 `pending_manifest_json`、
  `pending_awaiting_permission`、`pending_installer_launched`）：`READY_TO_INSTALL` 时保存已校验
  清单与两个标记。点击“立即安装”后：
  - `PackageManager.canRequestPackageInstalls()` 为 true：重新校验通过后直接调起系统安装器，并记
    `pending_installer_launched=true`；从安装器返回（包括取消安装）不再自动调起。
  - 为 false：先记 `pending_awaiting_permission=true`，再启动
    `Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES`（`package:<applicationId>`）。`onResume` 若仍为
    `READY_TO_INSTALL` 且等待授权标记为 true：已授权 → 清标记并自动重新校验、调起安装器；未授权
    → 清标记并用 Snackbar 提示，不自动重开设置。
  - Activity / 进程重建：`restorePendingIfNeeded()` 读取清单与标记；APK 仍存在且大小匹配则恢复
    `READY_TO_INSTALL`（等待授权或已调起安装器时不自动弹“更新已下载”对话框，否则显示一次）。
    待安装 `versionCode ≤ BuildConfig.VERSION_CODE` 或缓存丢失时清理旧状态与缓存。
- 网络安全：`res/xml/network_security_config.xml` 保持
  `<base-config cleartextTrafficPermitted="false">`，只增加 `<domain-config
  cleartextTrafficPermitted="true"><domain includeSubdomains="false">101.133.156.172</domain>
  </domain-config>`；Manifest 保持 `usesCleartextTraffic="false"`。
- 测试：`app/src/test/java/com/lgz/mwishell/update/`（纯 JVM，不依赖设备或外部网络）覆盖清单
  解析与校验、同源 URL、版本判定、SHA-256、缓存文件、APK 校验规则，并以回环 `ServerSocket`
  驱动的本地 HTTP 服务器验证清单拉取 / 下载的重定向、超限、截断、哈希与清理；见
  [TESTING.md](TESTING.md)。

## 启动日志实时上传与 lgz 托管（1.5.0）

每次启动/重载在「启动日志」面板显示的 `StartupTrace` 同时是上传模型：步骤新增、开始、完成、
失败、跳过、`resetStep` 重置、完成汇总，以及后台步骤（`page.resources`、`bg.version_check`）的
创建与结束，都会触发快照上报；不等待启动完成，不影响面板与启动耗时。1.5.0 同时合入
「页面生命周期与启动日志（1.4.x）」中的 DOM-ready 完成边界、15 秒兜底、后台 `page.resources`、
错峰/并行版本检查与 bundle 预热；上传直接观察合并后的 trace 状态。

- 观察者：`StartupTrace` 提供不可变 `Snapshot`（步骤列表、起止时间、`completed`、`totalMs`、
  `revision`）和 `Listener`。只有真实状态变化才递增 revision 并通知（重复 define/start/finish、
  无变化的 skip、二次 complete、已为 PENDING 的空步骤或已完成/空/未知 id 的 `resetStep` 不通知）；
  `resetStep` 的真实变化同样在锁外回调、不影响其它步骤与总耗时；回调在释放对象锁后执行并隔离
  `RuntimeException`，单个监听器失败不影响启动或其它监听器。完成后 `totalMs` 冻结，后台步骤
  （晚到的 `page.resources`、启动收尾前创建但完成后才结束的 `bg.version_check`）仍可更新并通知。
- 接入：`App.onCreate` 在定义 `app.init` 前创建 `StartupLogUploader` 并 track 初始 trace
  （reason `cold_start`）；`App.restartStartupTrace(reason)` 在 Activity 重建、手动重载、
  渲染进程重建或其它重启时创建新 trace/session，`MainActivity` 传入 `activity_recreated` /
  `reload` / `renderer_rebuild` / `restart`。启动日志完成后到达的后台步骤更新（如晚到的
  `page.resources`、版本检查结束）仍发到原会话；二次导航中的 `resetStep` 与随后步骤也作为同一
  会话的快照上报。
- 事件：每个会话使用 UUID v4，`seq` 递增，`kind` 首条为 `session`、运行中为 `snapshot`、
  首次完成为 `complete`。**每个请求都是自包含 JSON**（`schemaVersion=1`，完整字段见
  [server/README.md](../server/README.md)），包含 `reason`、`app`、`device` 与完整 `trace`
  快照，因此丢失前一条事件仍可由后续快照还原。`StartupLogJson` 为纯 JVM 序列化：限长、替换
  控制字符、非法 step id 替换为 `_`、空元数据回退 `unknown`，并确保请求体不超过服务端
  64 KiB 上限（极端步骤数/详情时降级裁剪步骤与字段）。不上传游戏 URL/角色 ID、账号、页面
  内容、Android ID 或 logcat。
- 发送：`StartupLogUploader`（`com.lgz.mwishell.startuplog`）只有一条 daemon 发送线程；
  每会话最多保留一份最新待发快照，每进程最多跟踪 64 个会话（空闲旧会话可被淘汰）；同一请求
  失败时按 0.5 / 1 / 2 / 4 秒退避共尝试 5 次，退避期间出现更新快照则改发最新；连接/超时/
  408/429/5xx 可重试，其余非 2xx 永久放弃；禁用重定向与缓存。没有磁盘离线补传，失败仅写
  logcat（不记录令牌）。令牌只在 `Authorization: Bearer` 头，不进入请求体或日志。
- 构建配置：仓库根 `log.properties`（gitignore，示例 `log.properties.example`）的 `uploadUrl` /
  `uploadToken` 在构建时写入 `BuildConfig.STARTUP_LOG_UPLOAD_URL` /
  `STARTUP_LOG_UPLOAD_TOKEN`；缺失、空值、`CHANGE_ME` 或令牌格式不符（服务端要求 16–256 位
  `[A-Za-z0-9._~-]`）时上传静默禁用，修改后需重新构建。1.5.0 验收 debug APK 编译进了真实配置，
  因此 ingest token 存在于测试 APK 中（按设计只授予受限追加权限）。
- 服务端：源码在仓库 `server/`，部署在 `lgz` 的 `/home/lgz/mwi-update/`，与更新通道共用
  `0.0.0.0:18080`（不新开端口）。`server/mwi_http.py` 在保留原 `/mwi/` 路由、白名单、405/403
  契约的同时新增：
  - `POST /logs/api/sessions/<uuid>/events`（ingest token）：严格 schema 校验后追加；
  - `GET /logs/api/sessions`、`GET /logs/api/sessions/<uuid>`（view token）：摘要列表 / 最新快照；
  - `GET /logs/` 及静态资源：公开查看页（不含日志数据），每 2 秒轮询 API，令牌仅存
    `sessionStorage`。
- 存储与鉴权：两个随机令牌保存在 `/home/lgz/mwi-update/mwi-log-config.json`（0600，首次部署
  生成、常量时间比较）；配置缺失不会影响更新通道，日志 API 返回 503。`server/log_store.py`
  将会话写入 `logs/sessions/<uuid>.ndjson`（目录 0700、文件 0600，逐条 fsync，重启时加载并
  截断损坏尾行）；`seq` 去重且允许跳号。限额：单请求 64 KiB、每会话 200 条、最多 200 会话、
  合计 64 MiB、保留 14 天；另有每 IP 上报限流（240 次/分钟、突发 60）。错误码、schema 与查看
  API 见 `server/README.md`。
- 托管：用户级 systemd 单元 `~/.config/systemd/user/mwi-update.service`（`Restart=always`、
  `RestartSec=2`、`StartLimitIntervalSec=0`、`WantedBy=default.target`），配合
  `loginctl enable-linger lgz` 随开机启动；标准输出/错误追加 `server.log`，systemd 事件在
  `journalctl --user -u mwi-update`。旧 PID 文件/nohup 管理已移除，`ctl.sh` / `start.sh` /
  `stop.sh` / `restart.sh` 委托 `systemctl --user`，`healthcheck.sh` 校验 active / enabled /
  linger、监听、原更新契约与日志路由。`server/deploy.sh` 幂等部署，保留 `mwi/`、`server.log`
  与令牌配置；不需要 root。详见 [server/README.md](../server/README.md)。
- 明文 HTTP 为既有架构限制：令牌用于阻止未授权访问，不能防止链路窃听。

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
- `@resource <name> <url>[#sha256-<base64>]` 由 `MetaParser.parseResource` 解析为
  `ScriptMeta.resources`（`ResourceSpec{name, url, sha256Base64, raw}`，URL 已剥离 hash 片段；
  同名只保留第一次声明）；缺 name 或 URL 视为文件头解析失败。
- 脚本 bundle 的 `resources` 由 bootstrap 的 `createGm(sid, info, resources)` 构建为 per-script
  `name -> text` 映射（`Object.create(null)`）：legacy `GM_getResourceText(name)` 同步返回字符串，
  未声明/缺失/空参数返回 `null`；`GM.getResourceText(name)` 是 resolve 字符串或 `null` 的 Promise。
  `GRANT_PARAMS` 含 `GM_getResourceText`（位于 `GM_setClipboard` 与 `unsafeWindow` 之间），
  direct `eval("GM_getResourceText")` 可取到；`globalThis` 代理按 `Object.keys(gmApi)` 暴露，
  真实 `window` 不被污染，`unsafeWindow.GM_getResourceText` 为 `undefined`。资源正文随脚本
  bundle 从本地 SQLite 读取，不联网；无资源脚本取到 `null` 但函数存在；多个脚本只看到各自
  bundle 的资源。
- `@require` / `@resource` 的 `#sha256-...` 是 SHA-256 的 Base64；seed 校验不通过不得安装脚本。

## 内置 MWITools 修改与 DPS 归因

`app/src/main/assets/scripts/mwitools.user.js` 是上游 MWITools 26.4.28 加本应用的内置修改，
版本号声明 26.4.28；文件 2,079,868 B，SHA-256
`360dc8e68672f8cf9a5b771402886e8fc865b94a7fb8d4bff3a03e6c731c7b7a`（上游 26.4.28 原始文件
2,072,167 B，内置修改净增约 7,701 B）。本次从内置 26.4.25 移植：57 个内置补丁 hunk 逐项重放；
上游 26.4.25→26.4.28 对 DoT / parry 归因核心（`scheduledDot*`、`consumeScheduledDotHits`、
`processGuildBattleUpdated`、`processBattleUpdated` 的归因段、`learn*ReflectionState` 与各 reset）
没有语义变化，新增的 damage-credit / party 接线与“增伤归因”UI 与内置修改合并保留。上游发布新版后
要把这些修改重放到新版并替换 asset；修改集中在 UI 与 DPS 归因，不新增源码文件。头部保留上游
26.4.28 的 `@downloadURL` / `@updateURL`、`@grant GM_getResourceText` 与 `@resource mwiCombat`。

主要修改点：

- DPS 入口：移除 fixed 的 `#kikimeter-tab-btn`，增加战斗 tab 栏 `Button_dps__custom` 便签卡
  “DPS”，点击开关 DPS 浮窗（随战斗页重注入）。
- 浮窗：移除 titleEl、langTab、copyTab；走势图 mainMode 与 DPS / HPS / 承伤 / 命中率 / 调试
  互斥；`.handle[hidden]` 与 renderShell 购物车在没有 `quantity > 0` 物品时隐藏并关闭 drawer，
  有物品时恢复。
- DPS 总计与技能分项：`ViewData.teamSources`（由 `teamBreakdown` 按 source 汇总）；DPS 模式
  显示 总 DPS / 总伤害 / 用时与按 damage 降序、可滚动的技能分项，保留玩家排行；HPS / 承伤 /
  命中率 / 走势图不显示。
- 归因：`DOT_MATCH_TOLERANCE_MS = 1500` 对称窗口；`looseDotTickCandidate`；scheduledDot
  不再要求没有 monsterActors；guild 新增 `guildDotCasts` timeline；`DamageSources.labels.parry`；
  `playerParryChance` / `guildParryChance` / `guildDotCasts` 在 reset 点清空；DoT 命中
  `dot:/abilities/maim`，parry 命中 `parry`。完整规则见
  [DPS-ATTRIBUTION.md](DPS-ATTRIBUTION.md)。
- 上游 26.4.28 新增内容保留：`damageCredit` 设置与“增伤归因”开关、`creditRanking` 与 credit
  行/过滤、`30-history` 的 `combatId` 字段、`destroy` 的 `resetCredit()`，以及 combat-power 的
  `mwiCombat` 快照（通过 `@resource` + `GM_getResourceText` 读取，正文不内联进脚本）。

测试与限制：合成 harness（S1–S15、G1–G6）验证过归因规则；本轮 26.4.28 移植做了 `node --check`
语法检查、模块 token 级差异核对（相对上游 26.4.28 仅 6 个预期模块不同）与关键字符串/函数存在性
核对，并用 stub 验证 `teamBreakdown`；当前环境未找到合成 harness 脚本，未针对 26.4.28 重跑
S1–S15 / G1–G6（归因核心与内置 26.4.25 为同一套实现，仅叠加 26.4.28 的 credit/party 接线），
建议后续用最终 asset 重跑 harness。**未登录真实游戏战斗验证**。
pMap 完整性、parry 是否增加 `attackAttemptCounter`、parry 属性可得性、同帧 DoT + parry 不能
精确拆分等边界详见 docs。保留的老行为：同帧直接动作/反射优先，可能过归因。合成 harness
不随 APK 发布。

## 构建与验证

- builder 负责 SDK/Gradle/AVD 路径与 `tools/build.sh`，最终写清如何复现。
- QA 的验收报告在 `docs/releases/1.0.0.md`。1.5.0 验收 **PASS**（启动日志实时上传与 `lgz` 托管；
  合并后最终回归 + 合并前完整验收，debug 构建 + Android 15 / API 35 模拟器，2026-12-29）见
  `docs/releases/1.5.0.md`；
  1.4.1 验收 **PASS**（应用内自更新端到端，Android 15 /
  API 35 模拟器，2026-12-28）见 `docs/releases/1.4.1.md`；1.4.0 基线验收 **PASS** 见
  `docs/releases/1.4.0.md`；1.3.0 验收 **PASS**（历史）见 `docs/releases/1.3.0.md`（启动日志）；
  1.2.1 最终验收 **PASS**（历史）见 `docs/releases/1.2.1.md`；1.2.0 为
  **FAIL** 历史（`docs/releases/1.2.0.md`：MWITools 2.1MB 整行读取超 CursorWindow，1.2.1 的
  `loadCode`/`loadRequires` 分块读取修复）。1.1.6、1.1.5、1.1.3 的 PASS 与 1.1.4 的 FAIL 见
  各自 `docs/releases/<版本>.md`。报告必须包含实测证据和残余风险。
- 自动测试：JUnit 165 项（1.4.1 的 119 项 + 主分支启动边界/并行版本检查 9 项 + 1.5.0 启动日志
  上传 26 项 + 合并整合新增 `resetStep` 监听测试 3 项 + 内置脚本 `@resource` 支持新增 8 项：
  `BuiltinSeederTest` 8→11、`MetaParserTest` 8→11、`ScriptStoreMigrationGuardTest` 2→3、
  `CursorWindowChunkingGuardTest` 4→5；其中 `StartupTraceTest` 21 项、`StartupTraceListenerTest`
  10 项、`MetaUpdateCheckerTest` 16 项、`StartupLogJsonTest` 9 项、`StartupLogUploaderTest` 10 项；
  `/private/tmp/mwi-source` 存在时 0 跳过，缺失时 1 项可选在线源检查跳过；`tools/build.sh test`）
  + Node bootstrap 21 项（含 2 项可选在线源用例；`/private/tmp/mwi-source` 缺失时 19 项通过、
  2 项跳过）+ server Python 39 项（`server/tests`，有 python3 时由 `tools/build.sh test` 运行）。
  1.5.0 未构建 release（工作树缺少 release 签名材料），验收使用 `tools/build.sh debug` 产出的
  最终 `dist/mwi-shell-1.5.0-debug.apk`（versionCode 17，10,079,021 B，SHA-256
  `a15247b70d4ef56d3aecd818f2cda9718cfa32f59804a1a4758ee893a849fb2f`，v2 调试签名）；
  合并后同签名 `adb install -r` 覆盖合并前 debug 包成功并保留数据。
  1.4.1 已通过 `tools/build.sh release` 产出并签名
  `dist/mwi-shell-1.4.1.apk`（versionCode 16，7,419,622 B，SHA-256
  `b0a5a1c4bc84d09f20c3da833e3ec5e7f583ddb809a318d47ce5d2034f7521e3`），1.4.0 产物保留未改动。
  1.4.0 / 1.4.1 已在 Android 15 / API 35 模拟器完成基线与应用内自更新端到端验收（见上）；未在
  真机、API 26–28 真机或其它 ROM 验证，取消下载 / 断网 / 校验失败 / 拒绝授权 / 进程回收等异常
  分支未端到端实测。独立审查（task-7）无阻断 / 高 / 中问题，低优先级后续项见 `docs/releases/1.4.1.md`。
  1.5.0 合并后最终回归（最终 debug 包）在模拟器实测冷启动约 7.18 s 完成、后台
  `page.resources` / `bg.version_check` 在完成后继续补发、查看页 / API 与 healthcheck；
  未在合并后重测停机 / 恢复、systemd `kill -9` 自动重启、`reload` / `renderer_rebuild` reason，
  也未重启主机或验证 release、真机 / 移动浏览器。其中停机不阻塞、systemd 自动重启与原更新
  通道完整回归仅由合并前完整验收（历史 debug 包）覆盖；`reload` / `renderer_rebuild` 仅有
  单测覆盖；明文 HTTP 为既有架构限制，详见 `docs/releases/1.5.0.md`。
  1.3.0 历史 QA 未登录真实游戏：未登录首页没有 `.GamePage_*` DOM，
  `#mwitools-procurement-host` 不挂载（character-scope），真实游戏 DOM / 真实战斗消息下的
  归因与 DPS 汇总未验证（harness 是 jsdom + 合成向量）；30 分钟后台检查、seed 失败路径等
  残余风险见报告。
- 不夸大保活：前台服务 + wakelock + WebView renderer 优先级可大幅降低后台重载/挂起，
  但系统 WebView 的后台计时器节流、厂商省电策略不是应用能绝对保证的。README 要说明，
  并告诉用户在系统设置里允许后台运行/关闭电池优化。
- 脚本正文只能作为 `app/src/main/assets/scripts/` 的内置资产存在；不要把测试源文件、分析
  harness 或其它脚本正文复制到 `app/src/main` 或 APK。
