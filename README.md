# 银河奶牛放置 · Android WebView 壳

**源码仓库：** <https://github.com/lgzzzz/mwi-webview>

这是一个个人使用的非官方安卓壳：打开应用就会加载
`https://www.milkywayidle.com/game?characterId=681769`，切到其他应用或息屏后页面继续运行，
直到你在应用里明确退出。6 个油猴脚本及其 `@require` 依赖已内置在 APK 中，离线首次启动也能使用。
版本检查只提醒有新版本，不下载正文、不写脚本、不自动升级。脚本管理里可以逐个开关，也可以执行
脚本注册的菜单命令。

**当前版本：1.3.0（versionCode 14）**<br>
**安装包：** APK 是本地构建产物，不入库；按「验证与开发」的从源码构建步骤在本地生成 `dist/mwi-shell-1.3.0.apk` · Android 8.0+ · 约 7.0 MB（7,382,154 字节）<br>
**SHA-256：** `19ef8f492c1ee6c84224ef935442e7307a766b604b6c42552953a585789ec523`

校验：`cd dist && shasum -a 256 -c SHA256SUMS`。同目录的调试包
`dist/mwi-shell-1.3.0-debug.apk`（8,878,470 字节，SHA-256
`b1e558facbdda49ef3330143003c13d2f149e5987c37dbbaa3121a816b93058f`，允许 WebView DevTools）
和 `SHA256SUMS` 同样是本地产物。旧版本地构建产物保留在本机 `dist/`，不入库；升级请使用 1.3.0。
1.2.1 是上一版（versionCode 13）；1.2.0 是已被取代的 FAIL 中间版，不要安装；1.1.6 仅包含长按不复制的热修复。

## 安装与首次使用

1. 先在本地按「验证与开发」的从源码构建步骤生成 `dist/mwi-shell-1.3.0.apk`。把该 APK 传到手机，
   用文件管理器打开，允许“安装未知应用”后安装。也可以用 `adb install -r dist/mwi-shell-1.3.0.apk`。
   已安装旧版时可以直接覆盖安装，数据和登录状态保留。
2. 首次启动会请求通知权限（Android 13+）。6 个脚本和依赖已经内置在 APK 中，加载层显示
   “启动日志”（见下一节），把脚本写入本地 SQLite，**首次启动不需要联网下载脚本**。若内置脚本
   初始化失败，可以点“重试”再次初始化，或“仍然进入游戏”（脚本可能不可用）。
3. 页面会进入 Milky Way Idle。未登录时游戏会先回到官网首页，用页面上的 **Login** 登录一次；
   登录会话保存在 WebView 中。每次启动都会重新加载上面的固定链接。
4. 应用固定使用**暗色主题**（不随系统浅色/深色变化，也没有主题切换入口）。默认只隐藏**状态栏**
   （从屏幕顶部边缘滑动可临时唤出，随后自动隐藏）。**系统底部导航栏（手势条或三键）始终可见**；
   主界面导航栏为深蓝 `#0B1730` 底、浅色图标（设置 sheet / 对话框打开时由它们自己的窗口绘制导航栏）。
   系统返回 / Home / 最近任务 / 手势可用。应用本身没有顶部标题、常驻底栏或自己的常驻按钮。
   要操作时，在页面顶部的下拉触发区向下拉（见下一节）。
5. 建议从下拉操作区打开 **更多 → 保活状态与电池优化 → 关闭电池优化**，并在厂商系统设置里允许
   本应用自启动/后台运行（如果有这一项）。这能减少系统在后台杀掉页面的机会。

要**停止应用**：在下拉操作区打开 **更多 → 退出游戏**（会有确认），或连续按两次返回键，或从最近
任务里划掉应用。按 Home、切换应用、息屏不会停止保活。不要用系统“强行停止”，它会直接结束进程。

## 启动日志

每次启动（冷启动、下拉操作区或更新通知触发的重新载入，以及渲染进程重建后）加载层显示
「启动日志」面板：顶部是实时总耗时和当前进行中的项，下面按顺序列出各处理项与耗时——应用初始化、
界面初始化、创建 WebView、准备内置脚本、安装脚本注入、发起页面加载、页面脚本引导、各已启用脚本
（按 `@run-at` 顺序，显示名称与版本）、页面 DOM 就绪、游戏页面加载。状态符号：○ 等待、▶ 进行中
（加粗）、✓ 完成、– 跳过、✗ 失败。后台的脚本版本检查显示为灰显的“后台·不阻塞”，不计入总耗时，
也不阻塞启动。页面加载完成后若仍有脚本未上报结果，最多再等 2 秒，超时的脚本标记为跳过。

全部处理项完成后，面板显示“启动完成 · 总耗时 …（点击收起）”，保持约 2 秒后自动收起，也可以点击
面板任意处立即收起，露出游戏页面。启动失败时：页面加载失败、HTTP/SSL 错误或渲染进程崩溃会进入
原有错误层（可重试），未完成的处理项标记为 ✗；内置脚本初始化失败时仍显示“重试 / 仍然进入游戏”
入口，对应处理项标记为 ✗，启动总耗时包含你停在失败层的时间。面板行内只显示状态、名称与耗时，
失败原因不在此处展开（`adb logcat -s MwiMain:I MWIEngine:I` 的 `[startup]` 日志里有详情；脚本错误
仍可在脚本管理中查看）。

## 操作区：从页面顶部触发区继续下拉

- 平时游戏全屏；应用没有自己的常驻按钮栏（系统导航栏始终可见，见上一节）。
- 页面到最顶部，并且**手势起点在“下拉触发区”内**时，向下拖才会拉出操作区：网页跟手下移，顶部
  露出浅薰衣草色操作区；拖动中会显示“继续下拉”提示，按钮渐显。**未到顶部不触发**；判断也识别
  游戏内部的滚动容器，而不只看窗口滚动。
- 触发区全宽，从**游戏页面顶部（顶部安全区下方）**起算，不是从整个屏幕的绝对顶边；高度可在
  **更多 → 下拉触发区** 设置，**24–240dp，默认 96dp**。带外（页面中下部）向下拖不会展开，也不拦截
  网页交互；已展开后的上滑/点空白/点页面/返回收起不受此限制。设置面板有实时预览（触发带随高度
  变化）、滑块、当前 dp、恢复默认与完成，改动即时应用并独立保存。
- 下拉超过约 **72dp** 阈值后松手，操作区吸附停住，**不会自动刷新**；未过阈值会回弹。
- 三枚 56dp 圆形按钮：**重新载入 / 脚本管理 / 更多**。点按钮执行后收起；点网页空白处或向上滑收起；
  返回键会先收起已展开的操作区。展开时网页被拦截，不会误点或滚动。
- 展开的总空隙为 `max(164dp, 顶部安全区 S + 116dp)`：安全区为 48dp 时是 164dp；手动设成更大的
  安全区时随 S 增长，安全区已计入、不会再叠加一次。底部安全区不参与这个空隙。
- **更多**菜单八项：检查脚本更新 / 脚本菜单 / 保活状态与电池优化 / 顶部安全区 / 底部安全区 /
  下拉触发区 / 退出游戏 / 关于。
- 设计稿：[下拉操作区设计板](docs/designs/pulldown-actions-v1-board.png)、[docs/designs/README.md](docs/designs/README.md)。

## 顶部安全区

- 入口：**更多 → 顶部安全区**。
- “顶部留白高度”可在 **0–120dp** 间调整。默认是 **自动适配**：取屏幕挖孔与顶部圆角所需的最大高度
  （本机模拟器推荐 48dp）。
- 手动拖动滑块即切到手动模式：即时预览/应用并保存，重启后保持；点“恢复自动”回到自动模式。
- 生效后是顶部的深蓝 **`#0B1730`** 安全垫，没有文字或按钮；游戏画面整体从安全垫下方开始。
  0dp 时画面回到屏幕最上沿，可能被屏幕圆角或挖孔遮挡。
- 顶部与底部安全区互相独立；顶部 S 计入下拉展开空隙 `max(164dp, S + 116dp)`，不会与它叠加；
  底部安全区不参与这个空隙。
- 设计稿：[顶部安全区设计板](docs/designs/top-safe-area-v1-board.png)、[设置面板单图](docs/designs/top-safe-area-v1-sheet.png)、
  [docs/designs/TOP-SAFE-AREA.md](docs/designs/TOP-SAFE-AREA.md)。

## 底部安全区与系统导航栏

- 入口：**更多 → 底部安全区**。**系统底部导航栏（手势条或三键）始终可见**（主界面为深蓝 `#0B1730`
  底色、浅色图标；设置 sheet / 对话框打开时由它们自己的窗口绘制导航栏；系统浅色 + 三键的
  SystemUI 限制见“已知限制”），系统返回 / Home / 最近任务 / 手势始终可用。
- “底部留白高度”是**屏幕底边到游戏页面底边的总距离**（**含系统导航栏**）。游戏页面始终在导航栏
  上方，不会伸到它下面。
- 默认 **自动** = max(系统导航栏高度, 底部圆角半径, 底部挖孔)，向上取整到 dp，上限 120dp。
  本机模拟器：**手势模式约 24dp、三键模式约 48dp**。
- 滑块下限 = 当前导航栏高度（手势 24dp / 三键 48dp；没有导航栏则为 0），上限 120dp：手势时
  **24–120dp**，三键时 **48–120dp**。可拖动滑块、切换“自动适配”开关、点“恢复自动”或“完成”；
  改动即时应用并独立保存（与顶部安全区设置互相独立），重启保持。
- 导航模式（手势 ↔ 三键）切换后自动值会重算；底部区域仍是 `#0B1730` 深色安全垫。键盘打开时
  页面仍在键盘上方（底部 padding 取 IME、底部安全区与底部挖孔的最大值）。
- 自动底部安全区依赖系统提供的导航栏高度 / 底部圆角 / 底部挖孔信息；不同导航模式的推荐值不同，
  如系统不提供这些信息，可手动调高。

## 暗色主题

1.1.5 起应用固定使用**暗色（夜间）主题**：不随系统浅色/深色变化，也没有主题选择入口。加载页、
下拉操作区（深紫托盘 + 浅色图标/标签）、顶部/底部/下拉触发区三个安全区设置面板、脚本管理弹窗、
更多菜单，以及关于/退出/保活等对话框，都使用深色表面、浅色文字和紫色强调。

## 长按不选中文本

主 WebView 页面的非输入区域长按不选中文本，也不会出现选择手柄、复制工具栏或上下文菜单。
输入框、`textarea`、`contenteditable` 元素仍保留系统自带的选择、复制和粘贴；JS prompt /
alert / confirm 对话框以及 native 对话框不受影响。

实现是向主 WebView 注入一段 CSS 和 capture 阶段的 `selectstart` / `contextmenu` / `dragstart`
拦截，只作用于主 WebView 的文档，不覆盖弹窗和 iframe。未登录首页本身已有 `user-select:none`，
模拟器上无法直接复现“长按会复制”的原问题；1.1.6 QA 用注入 `user-select:text` 的加强对照
验证了 guard 确实能覆盖页面的可选择样式。**登录后真实游戏内的文本未验证。**

## 内置脚本

APK 内置 6 个脚本正文和它们的 `@require` 依赖：6 条 `@require` URL 对应 5 份依赖库
（lz-string 被两个 URL 共用；另外是 Chart.js 4.3.3、chartjs-plugin-zoom 2.0.1、
hammer 2.0.8、expr-eval 2.0.2）。首次启动时引擎把内置脚本同步写入本地 SQLite，
**不联网也能用**，不再在首次启动时从来源站下载。

脚本默认全部启用，内置版本和更新来源如下：

| 脚本 | 内置版本 | 更新来源 |
|---|---:|---|
| [银河奶牛]食用工具 | 0.515 | `js.nainai.eu.org`（Greasy Fork 499963） |
| 迷宫胜率计算器 | 1.6.8 | `js.nainai.eu.org`（Greasy Fork 566829） |
| 新战斗模拟数据助手 | 1.2.20 | `mwisim.org` |
| MWITools | 26.4.25（内置修改版） | `js.nainai.eu.org`（Greasy Fork 494467） |
| Ranged Way Idle | 8.22 | `js.nainai.eu.org`（Greasy Fork 535671） |
| Sunny's MWI 增强 | 2.0.19 | `js.nainai.eu.org`（Greasy Fork 577171） |

从旧版升级时，如果内置脚本及其依赖的内容指纹（`bundle_hash`）变了，新内置的正文会覆盖已安装
的脚本；未变化的脚本不重写。**启用开关、脚本顺序，以及 GM 存储、购物车、战斗历史等本地数据
都会保留**。因此脚本要更新，只能安装带新版内置脚本的新 APK；应用内不会下载或替换脚本。
完整的 `@updateURL` 目录和实现见 [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)。

Ranged Way Idle 的脚本头声明与 MWITools ≥ 26.4 有已知兼容问题。应用不会替用户停用它，脚本管理顶部
会显示这条提示；需要时可以自行关掉其中一个。所有脚本共用页面、会 hook 游戏网络请求，并可能访问
游戏账号能访问的数据，行为与你此前在 Tampermonkey 中使用时相同。请只使用自己信任的来源。

## 版本检查只提醒

检查时机：启动/回到前台时检查，10 分钟节流；保活服务运行期间每 30 分钟一次；也可以手动点
**更多 → 检查脚本更新**，或脚本管理里的 **检查版本** 按钮。

检查只向 6 个来源请求 metadata 并比较版本号，**不下载脚本正文或 `@require`，不写脚本，
不自动升级**。如果远端有更新：

- 发系统通知（渠道 `mwi_updates`，ID 1002）：标题“发现脚本新版本”，正文列出有新版本的
  脚本；通知没有“重新载入”之类的 action，点击只打开应用，不会 reload 页面。
- 脚本管理顶部显示“发现 N 个脚本有新版本（仅提醒，不会自动更新）”，每行可显示可用新版本。
- 同一批更新（按脚本 id + 最新版本组成签名）只提醒一次；没有更新时会清除旧通知，并显示
  “所有脚本均为最新版本”。检查失败时显示失败数量或原因。

旧脚本继续可用。检查失败不会改动已安装的脚本。

## MWITools 内置优化

内置的 MWITools 仍声明 26.4.25，但包含针对本应用的界面和归因修改：

- **DPS 入口**：从固定在页面角落的悬浮按钮改为战斗 tab 栏“出警 / 分赃”旁边的便签卡 **DPS**；
  点它开关 DPS 浮窗，切回战斗页时浮窗会自动重新注入。旧的 `#kikimeter-tab-btn` 已移除。
- **DPS 浮窗**：去掉最左侧标题文字、右侧中英文切换和复制统计按钮。
- **模式互斥**：走势图是独立主模式，与 DPS / HPS / 承伤 / 命中率 / 调试标签一次只显示一个。
- **购物车**：没有 `quantity > 0` 的物品时隐藏购物车入口，清空后自动收起，有物品时恢复。
- **DPS 统计**：显式显示 **总 DPS / 总伤害 / 用时**，以及按 source 汇总的 **技能分项 DPS**
  （普通攻击、血刃斩直伤、血刃斩持续伤害、君王剑·格挡反击等），按伤害降序、可滚动；
  当前战斗与历史战斗都能看，同时保留玩家排行。HPS、承伤、命中率和走势图不显示这组信息。

## 无法归属伤害（DPS 归因）

“无法归属伤害”是 MWITools DPS 统计里的残差：**总伤害 − 已归到各玩家的伤害**。它已经计入
总伤害，但没有对应的玩家和技能来源。以前主要来自两类漏因：血刃斩的持续伤害（DoT）因为时间窗、
同帧怪物出手、目标绑定丢失、公会战斗没有 timeline 等原因没有被归到施放者；君王剑格挡成功后的
自动反击（parry）之前完全没有归因。

内置修改版现在把这两类按证据归到 `dot:/abilities/maim`（持续伤害（血刃斩））和 `parry`
（君王剑·格挡反击），DPS 的技能分项按 source 汇总这两项。归因是保守的：只有唯一可确认的
施放者或唯一 parry 候选，并且没有未知队友、没有玩家掉血、没有歧义 DoT 时才归；证据不足时
仍然记在“无法归属伤害”里。同帧有多种来源时协议只有一个总伤害值，无法精确拆分（例如 maim
DoT 与 parry 同帧时整笔优先归 DoT，可能过归因）。

这些规则用合成战斗消息验证过（S1–S15、G1–G6）；**尚未登录真实游戏战斗验证**。完整定义、
规则、边界和测试见 [docs/DPS-ATTRIBUTION.md](docs/DPS-ATTRIBUTION.md)。

## 脚本管理

从 **下拉操作区 → 脚本管理** 可查看版本、来源、最后检查时间、错误和开关；开关保存后重新载入页面生效。
**脚本菜单** 列出脚本通过 `GM_registerMenuCommand` 注册的命令（例如食用工具和战斗模拟助手的命令）。

脚本管理弹窗的列表可以滚动到底，完整查看每个脚本（含最后一个）；每行整行或右侧开关都能切换
启用/停用，状态立即保存、重新载入页面后生效；底部“重新载入 / 关闭 / 检查版本”三个按钮
等宽等间距。出现新版本时，每行显示“发现新版本：当前版本 → 最新版本（仅提醒，不会自动更新）”。

启用/停用脚本后需要 **下拉操作区 → 重新载入** 才会生效（界面会提示），没有工具栏按钮；
“检查版本”只提醒，不会改变脚本，也不需要重新载入。内置脚本的更新只能通过安装新的 APK。

## 后台保活与静默通知

应用在 Android 8.0–15 上使用前台服务（Android 14+ 为 `specialUse` 类型），持有 `PARTIAL_WAKE_LOCK`
和 WifiLock；WebView 不调用 `onPause()`/`pauseTimers()`。页面运行期间，自定义 WebView 还会在切到
后台或息屏时继续向 Chromium 报告 `VISIBLE`，避免页面被判为 hidden 后在约一分钟后冻结计时器；
屏幕旋转等配置变化不会重建 WebView。保活状态与电池优化入口在 **更多 → 保活状态与电池优化**。
页面可见性保活的实现参考了
[meshbay 的 ShellWebView 补丁](https://git.meshbay.org/meshbay.git/patch/packages/meshbay-android/app/src/main/kotlin/org/meshbay/client/shell?id=57758895bc7b0f7f21497194e81172f43d634852)。

常驻通知已改为极简静默：渠道名是 **“后台运行”**（申请 `IMPORTANCE_MIN`，前台服务运行期间系统会以
LOW 显示），无声音、无振动、无角标、无亮灯；通知只显示“银河奶牛放置 / 点击返回游戏”，没有“后台保活”
字样，也没有通知 action 按钮，点击通知回到游戏。旧的“后台保活”渠道已删除。脚本版本提醒通知和
脚本通知（`GM_notification`）使用独立渠道。Android 要求前台服务运行期间显示通知，这条通知
不能完全隐藏。

要停止应用，只能在下拉操作区打开 **更多 → 退出游戏**（会确认）、连续按两次返回键，或从最近任务里
划掉应用；通知上没有“退出”按钮。按 Home、切换应用、息屏都不会停止保活。

**边界：** 系统 WebView 的节流策略、Android 的 Doze 和厂商省电策略仍可能限制后台运行；不同手机、
系统版本和电池设置下的表现需要真机确认。应用无法保证在所有机型上永不被杀。按上面的建议关闭电池
优化并允许后台运行，可以显著降低风险。屏幕关闭后继续运行会消耗电量。

## 已知限制与出错时

- 首次启动写内置脚本不需要联网。极少数情况下内置脚本初始化失败时，可以点“重试”再次写入，
  或“仍然进入游戏”（此时脚本可能不可用）；应用不会联网下载脚本来替代。
- Android System WebView 需支持 document-start 注入（本机实测 124；旧版会在启动时提示升级，
  并在 `onPageStarted` 使用降级注入，脚本功能可能不完整）。
- 版本提醒通知需要通知权限；Android 13+ 未授权时可在 **更多 → 保活状态与电池优化** 里重新授权。
  没有权限时脚本管理仍能看到“有新版本”，但不会出现系统通知；下次检查时会再尝试提醒。
  保活通知即使被拒绝权限也不影响前台服务启动，但你在通知栏看不到提示。
- 版本检查只提醒，不会下载或更新脚本；脚本要更新只能安装带新版内置脚本的 APK。
  启用/停用脚本后需要 **下拉操作区 → 重新载入** 才会生效。
- 顶部/底部安全区的自动值依赖系统提供的挖孔、圆角与导航栏高度信息；个别厂商可能不提供（自动值
  会偏小），可以手动调高。底部安全区在手势与三键模式下推荐值不同（本机模拟器约 24dp / 48dp），
  切换导航模式后自动值会重算。
- **系统限制（浅色系统主题 + 三键导航）**：这时 Android 的 SystemUI 会把底部三键图标画成深灰
  （约 `#44464F`）；应用固定暗色主题也改不了 SystemUI 的图标 tint（系统 Camera 应用也能看到同样
  现象）。把系统切到深色主题或改用系统手势导航后图标显示正常。应用内 Material sheet / 对话框打开
  时由它们自己的窗口绘制导航栏，图标可读。
- 应用不提供应用自身的自动更新。以后拿到新 APK 时，用同一签名覆盖安装即可；签名材料
  （`keystore/mwi-shell-release.jks` 与仓库根 `keystore.properties`）不在公开仓库中，必须保存在
  私有备份里，否则无法覆盖升级（只能卸载重装，游戏登录和本地脚本数据会丢）。见
  [docs/SIGNING.md](docs/SIGNING.md)。
- 本应用与 Milky Way Idle 官方无关。游戏自身更新可能导致脚本失效或样式异常；这类问题先看
  脚本管理里的错误信息，或暂时关闭对应脚本；脚本本身更新需等包含新版内置脚本的 APK。

## 验证与开发

`docs/qa/REPORT.md` 记录最初的逐项验收与实测证据。`docs/qa/` 下的报告与脚本保留在仓库中；
`docs/qa/evidence/` 仅本机保留、不入库（详见 [docs/qa/README.md](docs/qa/README.md)）。
**1.3.0 的 QA 验收结论为 PASS**，详见
[docs/qa/ADDENDUM-1.3.0.md](docs/qa/ADDENDUM-1.3.0.md)（新增启动日志；JUnit 64 项 / Node 19 项，
Android 15 / API 35 模拟器冷启动、自动/点击收起、重新载入与 M1 边界修复复验）。
**1.2.1 的 QA 验收结论为 PASS**（历史），详见
[docs/qa/ADDENDUM-1.2.1.md](docs/qa/ADDENDUM-1.2.1.md)（Android 15 / API 35 模拟器、WebView 124、
release 冷启动实测）。1.2.0 的验收为 **FAIL**：内置 MWITools 的 2,104,117 B 正文整行读取超过
Android CursorWindow 的约 2MB 上限，`SQLiteBlobTooBigException` 导致 MWITools 没有运行；
1.2.1 改为分块读取后通过（[docs/qa/ADDENDUM-1.2.0.md](docs/qa/ADDENDUM-1.2.0.md)，仅作 FAIL 历史）。
更早的历史：[docs/qa/ADDENDUM-1.1.6.md](docs/qa/ADDENDUM-1.1.6.md)（长按 guard，PASS）、
[docs/qa/ADDENDUM-1.1.5.md](docs/qa/ADDENDUM-1.1.5.md)（PASS）、
[docs/qa/ADDENDUM-1.1.4.md](docs/qa/ADDENDUM-1.1.4.md)（FAIL）、
[docs/qa/ADDENDUM-1.1.3.md](docs/qa/ADDENDUM-1.1.3.md)（PASS），更早见
[docs/qa/ADDENDUM-1.0.3.md](docs/qa/ADDENDUM-1.0.3.md)。

1.3.0 的本轮验证覆盖：启动日志面板（处理项清单 / 当前项 / 每项耗时 / 实时总耗时 / 后台检查灰显）、
2 秒自动收起与点击收起、`EXTRA_RELOAD` 重新载入新一轮、M1 边界（`onPageFinished` 等待脚本期间
顶层跳转）动态复现与修复复验。1.2.1 的历史验证覆盖：全新数据 + 飞行模式离线 seed（seed 6 个，恢复网络后 6 脚本全
start/ok）、seed 幂等；1.1.6→1.2.1 升级 seed 写入 6 个脚本，sunny 的停用状态保留，
`script_values` 427 项不变，boot scripts=5 → 重新启用 sunny 后 6 个全部 ok，无
`SQLiteBlobTooBigException` / scriptError；版本检查只提醒（26.4.25 → 26.4.27/28 的通知 1002
无 action、点击不 reload、同批去重、无更新取消通知、检查失败不改脚本、脚本管理行内新版本与
“检查版本”按钮）；MWITools 合成 harness（DPS 便签卡 / 汇总 / 购物车 / 互斥 / S1–S15 /
G1–G6）；长按 guard、暗色、状态栏/导航栏、顶部/底部安全区、触发区、8 项菜单、静默通知 / FGS /
WakeLock、`onNewIntent` reload、双 BACK 退出与 release 冷启动等回归。当前构建的自动测试：

```sh
tools/build.sh test   # JUnit 64 项（1 项可选在线源检查跳过）+ Node bootstrap 19 项（2 项可选跳过）
```

1.3.0 未验证 / 残余风险：启动日志行内只展示状态、名称与耗时，失败原因在 `adb logcat` 与脚本管理中查看；
后台版本检查若在启动完成后才结束，完成态面板不会刷新该行；慢网络下 `onPageFinished` 可迟至约 84 秒才触发，
期间面板一直显示“游戏页面加载”（沿用既有加载完成边界）；页面错误层 / 渲染进程崩溃 / seed 失败路径为
静态审查与既有单测覆盖，未在模拟器动态触发。其余限制沿用 [1.2.1 QA 报告](docs/qa/ADDENDUM-1.2.1.md)：
**未登录真实游戏**，
未登录首页没有 `.GamePage_*` DOM，`#mwitools-procurement-host` 不会挂载（character-scope），
真实 React 游戏 DOM、真实 WebSocket 战斗消息下的归因与 DPS 汇总未验证（harness 是 jsdom +
合成向量）；30 分钟后台定时检查 / 跨进程去重未实测；seed 失败路径只在 JUnit 覆盖；三键导航
切换只做了短时边界验证；网络恢复后首次重试曾短暂出现 “Webpage not available”，随后成功，
未判定为回归。更早的后台计时保持（1.1.3）、1.1.5 的安全区端点和 Android 版本/ROM 覆盖等
未测项以对应历史 QA 报告为准。

从源码构建（新电脑的环境准备见 [docs/CONTINUE.md](docs/CONTINUE.md)；原始开发机工具链见
[docs/BUILD.md](docs/BUILD.md)）：

```sh
git clone https://github.com/lgzzzz/mwi-webview.git mwi-webview
cd mwi-webview
source tools/android-env.sh
tools/build.sh test      # JUnit + Node 测试
tools/build.sh debug     # 生成 dist/mwi-shell-1.3.0-debug.apk（无签名材料时用默认 debug key，不能覆盖已装 release）
tools/build.sh release   # 需恢复签名材料；生成并签名 dist/mwi-shell-1.3.0.apk
```

`dist/` 是本地构建输出，已 gitignore、不入库。构建 release 前，先从私有备份恢复
`keystore/mwi-shell-release.jks` 与仓库根 `keystore.properties`，并执行
`chmod 600 keystore/mwi-shell-release.jks keystore.properties`；字段示例见
`keystore.properties.example`，说明见 [docs/SIGNING.md](docs/SIGNING.md)。

主要目录：`app/src/main/java/com/lgz/mwishell/` 是运行时（Activity、前台服务、通知、长按 guard、
顶部/底部安全区、下拉操作区、下拉触发区；`BottomSafeAreaSettings` / `BottomSafeAreaSheet` /
`PulldownTriggerSettings` / `PulldownTriggerSheet` / `NoTextSelectionGuard` 等），`.../engine/`
是内置脚本 seed（`BuiltinSeeder`）、SQLite `ScriptStore`、metadata 版本检查（`MetaUpdateChecker`）、
GM 兼容层和注入；`app/src/main/assets/scripts/` 是 6 个内置脚本、5 份 `@require` 依赖和
`require-map.txt`，`app/src/main/assets/mwi-bootstrap.js` 是 document-start 引导；测试在
`app/src/test/`。

仓库结构：`docs/` 存放架构、构建、签名、模拟器、测试、DPS 归因、设计稿与 QA 文档（索引见
[docs/README.md](docs/README.md)）；`tools/` 是环境（`tools/android-env.sh`）、构建
（`tools/build.sh`）、产物校验（`tools/verify.sh`）和模拟器（`tools/emulator.sh`）脚本；
`gradle/libs.versions.toml` 集中管理依赖版本，`app/build.gradle.kts` 是应用构建脚本。变更记录见
[CHANGELOG.md](CHANGELOG.md)。

设计约定和接口见 [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)，设计稿在
[docs/designs/](docs/designs/README.md)，DPS 归因规则见 [docs/DPS-ATTRIBUTION.md](docs/DPS-ATTRIBUTION.md)。
签名信息见 [docs/SIGNING.md](docs/SIGNING.md)，模拟器用法见 [docs/EMULATOR.md](docs/EMULATOR.md)，
测试说明见 [docs/TESTING.md](docs/TESTING.md)；新电脑从 [docs/CONTINUE.md](docs/CONTINUE.md) 开始。
