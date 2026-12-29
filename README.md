# 银河奶牛放置 · Android WebView 壳

**源码仓库：** <https://github.com/lgzzzz/mwi-webview>

这是一个个人使用的非官方安卓壳：打开应用就会加载
`https://www.milkywayidle.com/game?characterId=681769`，切到其他应用或息屏后页面继续运行，
直到你在应用里明确退出。6 个油猴脚本及其依赖（`@require` 与 `@resource`）已内置在 APK 中，
离线首次启动也能使用。应用层不再检查脚本更新：没有自动或手动检查，也没有新版本提醒，内置脚本
随 APK 更新。脚本管理里可以逐个开关，也可以执行脚本注册的菜单命令。应用自身更新需要手动检查：
在 **更多 → 检查应用更新** 中确认后下载、校验并交给系统安装器安装，不会自动检查或自动安装。
每次启动/重载的「启动日志」会在步骤变化时实时上传到远程主机 `lgz`（见「启动日志」）。

**当前源码版本：1.5.1（versionCode 18）**<br>
**构建/发布状态：已发布。** 1.5.1 移除了 app 层的脚本更新检查（自动检查、更多菜单「检查脚本更新」、
脚本管理「检查版本」与新版本提示、`mwi_updates` 通知渠道与 1002 通知）；旧版本遗留的
`mwi_updates` 渠道与 1002 通知会在启动时清理，内置脚本自身的页面内更新检查不变。代码已推送到
`origin/main`（`bbba52a`）；远程 `update.json` 已指向 1.5.1：`versionCode` 18、`versionName`
"1.5.1"、`apkUrl` `http://101.133.156.172:18080/mwi/mwi-shell-1.5.1.apk`、`sizeBytes` 7,731,528、
`sha256` `73ae2eab6aa7a1e6a8447fdafffa3f859865cf3bc95dfcdb69193546cbace23d`（manifest 683 字节，
SHA-256 `8c583d2db038ad95ac01a1713f96bd410ea1c77ab99188be5efedf542a0cd6ba`）。本地构建了 release 包
`dist/mwi-shell-1.5.1.apk`（7,731,528 字节，SHA-256 同上，v2 release 签名，证书
SHA-256 `a6058156696a48487e89be30ae0e6a6a69d7a6312a91beceb29bbcab0bb541a8`）与调试包
`dist/mwi-shell-1.5.1-debug.apk`（9,244,657 字节，SHA-256
`892cb104d48157ce33d1e0aae7a6c869a1f598f6ab1b3c532a9aa4e162531df9`，与 release 同证书）。

**已发布版本：1.5.1（versionCode 18）**<br>
**安装包：** APK 是本地构建产物，不入库；按「验证与开发」的从源码构建步骤在本地生成 `dist/mwi-shell-1.5.1.apk` · Android 8.0+ · 约 7.4 MB（7,731,528 字节）<br>
**SHA-256：** `73ae2eab6aa7a1e6a8447fdafffa3f859865cf3bc95dfcdb69193546cbace23d`

校验：`cd dist && shasum -a 256 -c SHA256SUMS`。同目录的调试包
`dist/mwi-shell-1.5.1-debug.apk`（9,244,657 字节，SHA-256
`892cb104d48157ce33d1e0aae7a6c869a1f598f6ab1b3c532a9aa4e162531df9`，与 release 同证书，允许
WebView DevTools）和 `SHA256SUMS` 同样是本地产物。旧版本地构建产物保留在本机 `dist/`，不入库；
已发布版本升级请使用 1.5.1。1.5.0（versionCode 17）曾作为发布版本（发布前 `update.json` 指向
1.5.0，APK 7,434,778 字节，SHA-256
`c8f268efe9164be7e83de6d241dca23a7655a3d0b88f64f86c07b42193fcc2dd`），现已被 1.5.1 取代；
1.5.0 与 1.4.1 的 APK 仍保留在远端服务器，旧版本地构建产物也保留在本机 `dist/`（如
`dist/mwi-shell-1.5.0.apk`、`dist/mwi-shell-1.4.1.apk` 与各自 debug 包）。
**1.5.1 的 QA 验收结论为 PASS**（2026-12-29，debug 构建 + Android 15 / API 35 模拟器；详见
「验证与开发」及 [1.5.1 发布文档](docs/releases/1.5.1.md)）：1.5.0 → 1.5.1 覆盖升级保留数据，
旧 `mwi_updates` 渠道与 1002 通知已清理；启动完成 15 步且无 `bg.version_check`、更多菜单 8 项、
脚本管理仅「重新载入 / 关闭」两按钮、6 个脚本注入正常；发布后 1.5.0 → 1.5.1 应用内更新（检查、
下载校验、系统安装）端到端验收通过。
**1.5.0 的 QA 验收结论为 PASS**（2026-12-29，debug 构建 + Android 15 / API 35 模拟器；详见
「验证与开发」及 [1.5.0 发布文档](docs/releases/1.5.0.md)）：合并后最终构建冷启动约
7.18 s 完成并继续补发后台步骤；服务停机、systemd 自动重启与原更新通道完整回归在合并前验收
覆盖，未在合并后重测。
1.4.1 是用于验证应用内自更新的新版本，包含 1.4.0 全部能力（版本号更高）。**1.4.1 与 1.4.0 的 QA
验收结论均为 PASS**（2026-12-28，Android 15 / API 35 模拟器；详见「验证与开发」及
[1.4.1 发布文档](docs/releases/1.4.1.md)、[1.4.0 发布文档](docs/releases/1.4.0.md)）：
1.4.0 验证同签名覆盖安装、九项菜单与检查更新超时失败 / 重试 / 关闭；1.4.1 在 1.4.0 上经应用内
“检查应用更新”从远程主机下载 7,419,622 字节 APK、校验后经系统安装器覆盖升级成功。
1.4.0 是上一版（versionCode 15，首个包含应用自更新能力的版本，本机产物
`dist/mwi-shell-1.4.0.apk`：7,419,618 字节，SHA-256
`f1f302ec1a683ae79e7f82cb0067813bc596c645db5c35aee171f4ecdf822c95`）。1.3.0（versionCode 14）
是更早的 PASS 版本；1.2.1（versionCode 13）是更早的 PASS 版本；1.2.0 是已被取代的 FAIL 中间版，
不要安装；1.1.6 仅包含长按不复制的热修复。

## 安装与首次使用

1. 先在本地按「验证与开发」的从源码构建步骤生成 APK。发布版需要先恢复签名材料再运行
   `tools/build.sh release` 生成 `dist/mwi-shell-1.5.1.apk`；没有签名材料时可生成
   `dist/mwi-shell-1.5.1-debug.apk`（默认 debug 签名，不能覆盖已安装的 release 包，只能卸载重装）。
   把该 APK 传到手机，用文件管理器打开，允许“安装未知应用”后安装；也可以用
   `adb install -r dist/mwi-shell-1.5.1-debug.apk`（已安装版本与待安装包签名一致时）。已安装旧版
   且签名一致时可以直接覆盖安装，数据和登录状态保留。
2. 首次启动会请求通知权限（Android 13+）。6 个脚本、依赖和资源已经内置在 APK 中，加载层显示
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

每次启动（冷启动、下拉操作区「重新载入」，以及渲染进程重建后）加载层显示
「启动日志」面板：顶部是实时总耗时和当前进行中的项，下面按顺序列出各处理项与耗时——应用初始化、
界面初始化、创建 WebView、准备内置脚本、安装脚本注入、发起页面加载、页面脚本引导、各已启用脚本
（按 `@run-at` 顺序，显示名称与版本）、页面 DOM 就绪、游戏页面加载。状态符号：○ 等待、▶ 进行中
（加粗）、✓ 完成、– 跳过、✗ 失败。「游戏页面加载」（页面资源加载，`page.resources`）是后台步骤：
`onPageStarted` 开始、`onPageFinished` 结束时补记实际耗时并写入 logcat，显示为灰显的“后台·不阻塞”，
不计入总耗时，也不阻塞启动；面板若仍停在完成后的 2 秒保持期会刷新该行，trace 完成后晚到只补记日志/行。

启动完成边界是 **DOM 就绪（bootstrap 的 `dom-ready` 事件，`onPageFinished` 兜底）+ 全部启用脚本完成**：
DOM 就绪后若仍有脚本未上报结果，最多再等 2 秒，超时的脚本标记为跳过；若 15 秒内仍未进入可交互流程
（例如 DOM 就绪事件和 `onPageFinished` 都未到达），兜底收尾并显示页面，未完成的页面/脚本步骤标记为
跳过（`page.domready` 显示“等待超时，页面未就绪”），后台的 `page.resources` 仍留待晚到的
`onPageFinished` 补记。真实的页面加载失败、HTTP/SSL 错误和渲染进程崩溃仍优先进入错误层。

全部处理项完成后，面板显示“启动完成 · 总耗时 …（点击收起）”，保持约 2 秒后自动收起，也可以点击
面板任意处立即收起，露出游戏页面。启动失败时：页面加载失败、HTTP/SSL 错误或渲染进程崩溃会进入
原有错误层（可重试），未完成的处理项标记为 ✗；内置脚本初始化失败时仍显示“重试 / 仍然进入游戏”
入口，对应处理项标记为 ✗，启动总耗时包含你停在失败层的时间。面板行内只显示状态、名称与耗时，
失败原因不在此处展开（`adb logcat -s MwiMain:I MWIEngine:I` 的 `[startup]` 日志里有详情，
`[perf]` 行输出页面 Navigation/Resource Timing 诊断；脚本错误仍可在脚本管理中查看）。

### 启动日志实时上传（1.5.0）

- 每次冷启动、Activity 重建、手动重新载入或渲染进程重建都会开始一个启动会话；每个步骤新增、
  开始、完成、失败、跳过、重置（二次导航时重新开始页面步骤）、完成汇总，以及后台步骤
  （页面资源 `page.resources`）的创建与结束，都会在发生变化时立即异步上传到 `lgz`，不等待
  启动结束，也不阻塞启动面板。启动完成后才结束的后台步骤仍会补发到同一会话。
- 上传内容是与面板对应的结构化快照：步骤 id、名称、后台标记、状态、起止时间、耗时/详情、总耗时，
  以及 App 版本和设备厂商/型号/Android 版本。**不上传**游戏 URL/角色 ID、账号、页面内容、
  Android ID 或完整 logcat。
- 后台单线程发送；网络慢时每个会话只保留最新待发快照，不无限排队。连接错误、超时、429、5xx
  最多尝试 5 次（退避约 0.5/1/2/4 秒），等待期间有更新就改发最新；400/401/403/404/409/413/415
  不重试。**没有磁盘离线补传**：若整个启动期间断网，或服务停机超过重试窗口，停机期间的中间
  快照不会补传；服务恢复后的下一次快照会携带完整最新状态。上传失败只写 logcat（tag
  `MwiStartupLog`），不影响启动或游戏。
- 查看页：<http://101.133.156.172:18080/logs/>，首次打开需输入 viewToken；令牌只保存在当前
  标签页的 `sessionStorage`，页面每 2 秒自动刷新。查看页及其静态资源不含日志数据，日志 API
  需要令牌。
- 上传配置来自仓库根 `log.properties`（示例见
  [log.properties.example](log.properties.example)，文件被 `.gitignore` 忽略）：
  `uploadUrl=http://101.133.156.172:18080/logs/api/sessions`、
  `uploadToken=<ingestToken>`。构建时写入 `BuildConfig`；文件缺失、值为空或令牌为 `CHANGE_ME`
  时上传静默禁用，不影响启动。修改配置后需重新构建 APK。**不要把令牌提交到仓库。**
- 令牌保存在 `lgz` 的 `/home/lgz/mwi-update/mwi-log-config.json`（权限 0600）。按需通过 SSH
  读取，不要写入网址或聊天：

  ```sh
  # 查看页令牌（浏览器中手动输入，不进入 APK）
  ssh lgz 'python3 -c "import json;print(json.load(open(\"/home/lgz/mwi-update/mwi-log-config.json\"))[\"viewToken\"])"'
  # 上报令牌（写入本机被忽略的 log.properties）
  ssh lgz 'python3 -c "import json;print(json.load(open(\"/home/lgz/mwi-update/mwi-log-config.json\"))[\"ingestToken\"])"'
  ```

  `ingestToken` 会编入 APK，只具备受限追加能力；`viewToken` 不进入 APK。
- 服务与运维：日志服务与更新通道共用 `101.133.156.172:18080`，由 `lgz` 的用户级 systemd
  单元 `mwi-update.service` 托管（`Restart=always` / `RestartSec=2`，`enabled` + linger
  随主机启动，无需 root）；原更新 `/mwi/` 接口不变。服务端源码、接口 schema、限额（单请求
  64 KiB、每会话 200 条、200 会话、64 MiB、14 天）与部署/崩溃自启运维见
  [server/README.md](server/README.md)。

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
- **更多**菜单八项：检查应用更新 / 脚本菜单 / 保活状态与电池优化 / 顶部安全区 / 底部安全区 /
  下拉触发区 / 退出游戏 / 关于。没有「检查脚本更新」入口。
- 设计稿：[下拉操作区设计板](docs/designs/pulldown-actions-v1-board.png)、[docs/designs/README.md](docs/designs/README.md)。

## 应用自身更新

- 入口：**更多 → 检查应用更新**。只在手动点击时检查，不在后台自动检查、自动下载或自动安装。
- 当前远程 `update.json` 指向 1.5.1（versionCode 18；`apkUrl`
  `http://101.133.156.172:18080/mwi/mwi-shell-1.5.1.apk`，7,731,528 字节，SHA-256
  `73ae2eab6aa7a1e6a8447fdafffa3f859865cf3bc95dfcdb69193546cbace23d`）。运行 1.5.0 时可在应用内
  检查到 1.5.1，确认后下载、校验并经系统安装器覆盖安装（2026-12-29 模拟器端到端已验证）。
- 更新清单地址固定为 `http://101.133.156.172:18080/mwi/update.json`。应用仅对 `101.133.156.172`
  放行明文 HTTP，其余域名仍强制 HTTPS。
- 状态与操作：
  - **检查中**：对话框显示“正在检查应用更新…”，可点“取消”。
  - **已是最新**：远端 `versionCode` 不大于当前值（包括更低）时显示“已是最新版本”，不提供降级。
  - **发现新版本**：弹窗显示当前版本、新版本名称与 `versionCode`、安装包大小和更新说明，按钮
    “立即更新 / 稍后”。只有远端 `versionCode` 严格大于当前应用时才出现。
  - **下载中**：显示版本、已下载字节 / 总字节与百分比，可点“取消下载”。
  - **下载完成待安装**：安装包已通过完整性与包信息校验，弹窗提供“立即安装 / 稍后”。
  - **下载失败 / 安装失败**：显示中文失败原因；可点“重试”（重新下载）或“关闭”。
  - **检查更新失败**：显示原因，可点“重试”或“关闭”。
- 清单字段固定为 `versionCode`、`versionName`、`apkUrl`、`sha256`（64 位十六进制）、`sizeBytes`、
  `changelog`（字符串或 `null`）。响应体不超过 64 KiB；`apkUrl` 必须与清单同源（scheme / host /
  port），重定向只允许同源且最多 3 次；APK 上限 150 MiB。字段、类型、长度或 URL 不合法时按
  “检查更新失败”处理，不会下载或安装。
- 下载先写入应用私有缓存 `cacheDir/updates/mwi-shell-<versionCode>.apk.part`；只有实际字节数与
  `sizeBytes` 一致且 SHA-256 与清单一致后，才改名为 `mwi-shell-<versionCode>.apk`。任何失败或
  取消都会删除 `.part`。请求超时：连接 15 秒、读取 30 秒，清单请求总时长上限 30 秒。
- 安装前用 PackageManager 校验：包名必须为 `com.lgz.mwishell`；APK 的 `versionCode` 必须等于
  清单且严格大于当前应用；签名证书（SHA-256）必须与当前已安装应用一致；同时再次核对文件大小与
  SHA-256。任一不通过都会删除待安装文件并显示“安装失败”。
- 校验通过后通过非导出的 FileProvider（authority `com.lgz.mwishell.fileprovider`，只暴露
  `cacheDir/updates/`）生成 `content://` URI，带 `FLAG_GRANT_READ_URI_PERMISSION` 与
  `application/vnd.android.package-archive` 调起系统安装器，由你确认安装。
- 未授予“安装未知应用”时：点击“立即安装”会先打开本应用的对应系统设置页；授权后返回应用自动
  继续安装。未授权返回则给出提示，不会反复打开设置。调起系统安装器后，即使你取消安装再返回，
  也不会自动重复弹出安装器；需要时再次点击 **检查应用更新 → 立即安装**。
- 待安装状态（已校验清单以及“等待授权 / 已调起安装器”标记）保存在应用私有 SharedPreferences
  中，设置页或安装器期间进程被回收后，重新打开应用可以继续；待安装版本不高于当前应用版本时，
  旧状态与缓存会被清理。系统清理缓存目录可能导致待安装包丢失，此时需重新检查并下载。
- 清单格式、校验与状态机约定见 [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) 的「应用自更新」。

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

APK 内置 6 个脚本正文、它们的 `@require` 依赖和 1 份 `@resource` 资源：6 条 `@require` URL
对应 5 份依赖库（lz-string 被两个 URL 共用；另外是 Chart.js 4.3.3、chartjs-plugin-zoom 2.0.1、
hammer 2.0.8、expr-eval 2.0.2）；MWITools 的 `@resource mwiCombat` 对应内置的
`scripts/resources/mwiCombat.json`（387,249 字节，SHA-256
`d789231ed3fcb567d9551ddcad66151e8585c8154be5c4cb0161a49051096326`，映射见
`scripts/resource-map.txt`）。首次启动时引擎把内置脚本、依赖与资源同步写入本地 SQLite，
**不联网也能用**，不再在首次启动时从来源站下载。

脚本默认全部启用，内置版本和更新来源如下：

| 脚本 | 内置版本 | 更新来源 |
|---|---:|---|
| [银河奶牛]食用工具 | 0.516 | `js.nainai.eu.org`（Greasy Fork 499963） |
| 迷宫胜率计算器 | 1.6.10 | `js.nainai.eu.org`（Greasy Fork 566829） |
| 新战斗模拟数据助手 | 1.2.20 | `mwisim.org` |
| MWITools | 26.4.28（内置修改版） | `js.nainai.eu.org`（Greasy Fork 494467） |
| Ranged Way Idle | 8.23 | `js.nainai.eu.org`（Greasy Fork 535671） |
| Sunny's MWI 增强 | 2.0.21 | `js.nainai.eu.org`（Greasy Fork 577171） |

最近一次内置脚本更新（1.5.0）时 `mwisim.org` 源站不可达（Cloudflare 522），新战斗模拟数据
助手未升级，保留 1.2.20。表中的更新来源是各脚本头部声明的 `@updateURL`：`GM_info.script.updateURL`
/ `downloadURL` 原样保留（Sunny / MWITools 等脚本在页面内自己的更新检查仍可使用），但应用本身
不再请求这些地址、不比较版本，也不发送提醒。

从旧版升级时，如果内置脚本、`@require` 依赖或 `@resource` 资源的内容指纹（`bundle_hash`）变了，
新内置的正文会覆盖已安装的脚本；未变化的脚本不重写。**启用开关、脚本顺序，以及 GM 存储、购物车、
战斗历史等本地数据都会保留**。因此脚本要更新，只能安装带新版内置脚本的新 APK；应用内不会检查、
下载或替换脚本。完整的来源目录与实现见 [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)。

Ranged Way Idle 的脚本头声明与 MWITools ≥ 26.4 有已知兼容问题。应用不会替用户停用它，脚本管理顶部
会显示这条提示；需要时可以自行关掉其中一个。所有脚本共用页面、会 hook 游戏网络请求，并可能访问
游戏账号能访问的数据，行为与你此前在 Tampermonkey 中使用时相同。请只使用自己信任的来源。

## 脚本更新

应用层不再检查脚本更新，也没有任何脚本更新提醒：

- 没有启动/回到前台时的 10 分钟节流检查，也没有保活服务里的 30 分钟周期检查；
- 「更多」菜单没有「检查脚本更新」；脚本管理里没有「检查版本」按钮、行内新版本或“最后检查”
  时间，也没有顶部的更新状态；
- 不发送脚本更新通知：`mwi_updates` 通知渠道和通知 ID 1002 不再创建，旧版本遗留的渠道与提醒
  会在启动时删除。

内置脚本正文随 APK 提供；要更新内置脚本只能安装带新版内置脚本的新 APK。各脚本头部保留的
`@updateURL` / `@downloadURL` 仍通过 `GM_info` 暴露，Sunny、MWITools 等脚本在页面内自己的
版本检查或更新入口保持不变，由脚本自行处理，不受应用管理。旧版本安装的脚本继续可用；脚本
管理仍可查看版本、来源、错误，并逐个开关（见「脚本管理」）。

## MWITools 内置优化

内置的 MWITools 版本号为 26.4.28（内置修改版），包含针对本应用的界面和归因修改；上游 26.4.28
新增的“增伤归因”（damage-credit）与战斗能力快照（`@resource mwiCombat` / `GM_getResourceText`）
也原样保留：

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

从 **下拉操作区 → 脚本管理** 可查看版本、作者、来源、错误、提示和开关；每行整行或右侧开关都能
切换启用/停用，状态立即保存、重新载入页面后生效。
**脚本菜单** 列出脚本通过 `GM_registerMenuCommand` 注册的命令（例如食用工具和战斗模拟助手的命令）。

脚本管理弹窗的列表可以滚动到底，完整查看每个脚本（含最后一个）；底部只有“重新载入 / 关闭”两个
等宽等间距按钮，没有“检查版本”按钮，每行也不显示新版本或最后检查时间。顶部显示 Ranged Way
Idle 与 MWITools 的兼容性提示，底部状态行在改动开关后提示需要重新载入。

启用/停用脚本后需要 **下拉操作区 → 重新载入** 才会生效（关闭弹窗时也会提示并给出「重新载入」），
没有工具栏按钮；内置脚本的更新只能通过安装新的 APK。

## 后台保活与静默通知

应用在 Android 8.0–15 上使用前台服务（Android 14+ 为 `specialUse` 类型），持有 `PARTIAL_WAKE_LOCK`
和 WifiLock；WebView 不调用 `onPause()`/`pauseTimers()`。页面运行期间，自定义 WebView 还会在切到
后台或息屏时继续向 Chromium 报告 `VISIBLE`，避免页面被判为 hidden 后在约一分钟后冻结计时器；
屏幕旋转等配置变化不会重建 WebView。保活状态与电池优化入口在 **更多 → 保活状态与电池优化**。
页面可见性保活的实现参考了
[meshbay 的 ShellWebView 补丁](https://git.meshbay.org/meshbay.git/patch/packages/meshbay-android/app/src/main/kotlin/org/meshbay/client/shell?id=57758895bc7b0f7f21497194e81172f43d634852)。

常驻通知已改为极简静默：渠道名是 **“后台运行”**（申请 `IMPORTANCE_MIN`，前台服务运行期间系统会以
LOW 显示），无声音、无振动、无角标、无亮灯；通知只显示“银河奶牛放置 / 点击返回游戏”，没有“后台保活”
字样，也没有通知 action 按钮，点击通知回到游戏。旧的“后台保活”渠道已删除；脚本更新提醒渠道
`mwi_updates` 与旧通知（ID 1002）不再创建，并会在启动时清理。脚本通知（`GM_notification`）使用
独立渠道。Android 要求前台服务运行期间显示通知，这条通知不能完全隐藏。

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
- 通知权限用于保活通知和脚本通知（`GM_notification`）；Android 13+ 未授权时可在
  **更多 → 保活状态与电池优化** 里重新授权。没有权限时脚本通知不会出现；保活通知即使被拒绝
  权限也不影响前台服务启动，但你在通知栏看不到提示。
- 应用不检查脚本更新，也不发送脚本更新提醒；脚本要更新内置版本只能安装带新版内置脚本的 APK。
  启用/停用脚本后需要 **下拉操作区 → 重新载入** 才会生效。
- 顶部/底部安全区的自动值依赖系统提供的挖孔、圆角与导航栏高度信息；个别厂商可能不提供（自动值
  会偏小），可以手动调高。底部安全区在手势与三键模式下推荐值不同（本机模拟器约 24dp / 48dp），
  切换导航模式后自动值会重算。
- **系统限制（浅色系统主题 + 三键导航）**：这时 Android 的 SystemUI 会把底部三键图标画成深灰
  （约 `#44464F`）；应用固定暗色主题也改不了 SystemUI 的图标 tint（系统 Camera 应用也能看到同样
  现象）。把系统切到深色主题或改用系统手势导航后图标显示正常。应用内 Material sheet / 对话框打开
  时由它们自己的窗口绘制导航栏，图标可读。
- **应用自身更新是手动的**：只在 **更多 → 检查应用更新** 中触发，不自动检查、下载或安装；更新源
  固定为 `http://101.133.156.172:18080/mwi/update.json`，仅该主机放行明文 HTTP。没有可用的系统
  安装器、未授予“安装未知应用”、或下载 / 校验失败时无法安装；取消系统安装后不会自动重新弹出。
  系统可能清理缓存中的待安装包。应用内更新要求新 APK 与已安装应用签名一致；签名材料
  （`keystore/mwi-shell-release.jks` 与仓库根 `keystore.properties`）不在公开仓库中，必须保存在
  私有备份里，否则无法覆盖升级（只能卸载重装，游戏登录和本地脚本数据会丢）。见
  [docs/SIGNING.md](docs/SIGNING.md)。
- **启动日志上传依赖构建配置与网络**：未配置 `log.properties`（或令牌为占位符）时上传静默
  禁用；整个启动期间断网或日志服务停机超过重试窗口时不做离线补传，只能依靠服务恢复后的后续
  快照（启动完成快照会携带完整状态）。日志服务与更新通道都使用明文 HTTP（沿用 IP + 端口），
  `ingestToken` / `viewToken` 只防未授权访问，不能防链路窃听；不要把账号、页面内容等敏感信息
  写入日志。`viewToken` 仅从远端 0600 配置读取，不要写入仓库或 URL。上传失败不弹窗、不影响启动。
- 本应用与 Milky Way Idle 官方无关。游戏自身更新可能导致脚本失效或样式异常；这类问题先看
  脚本管理里的错误信息，或暂时关闭对应脚本；脚本本身更新需等包含新版内置脚本的 APK。

## 验证与开发

`docs/releases/1.0.0.md` 记录最初的逐项验收与实测证据；各版本的变更记录与 QA 验收已合并到
`docs/releases/<版本>.md`（版本索引见 [CHANGELOG.md](CHANGELOG.md)）。`docs/qa/` 下的验收计划与脚本
保留在仓库中；`docs/qa/evidence/` 仅本机保留、不入库（详见 [docs/qa/README.md](docs/qa/README.md)）。

**1.5.1 的 QA 验收结论为 PASS**（移除 app 层脚本更新检查，debug 构建 + Android 15 / API 35
模拟器，2026-12-29），详见 [docs/releases/1.5.1.md](docs/releases/1.5.1.md) 与本机证据
`docs/qa/evidence/script-update-removal-1.5.1/SUMMARY.md`、`publish/summary.md`（证据目录被
gitignore、仅本机保留）：

- `tools/build.sh test` 通过（含 `--rerun-tasks` 非缓存复跑）：JUnit **149** 项（20 个测试类，
  0 失败 / 0 错误 / 0 跳过；`MetaUpdateCheckerTest` 16 项已删除，165 − 16 = 149）+ Node bootstrap
  **21** 项（全部通过，0 跳过）+ server Python **39** 项。
- `tools/build.sh debug` / `release` 与 `tools/verify.sh` 通过：`dist/mwi-shell-1.5.1.apk`
  **7,731,528 字节**，SHA-256 `73ae2eab6aa7a1e6a8447fdafffa3f859865cf3bc95dfcdb69193546cbace23d`；
  `dist/mwi-shell-1.5.1-debug.apk` **9,244,657 字节**，SHA-256
  `892cb104d48157ce33d1e0aae7a6c869a1f598f6ab1b3c532a9aa4e162531df9`；两包均 versionCode 18 /
  versionName 1.5.1、同证书 `CN=MWI Shell`（SHA-256
  `a6058156696a48487e89be30ae0e6a6a69d7a6312a91beceb29bbcab0bb541a8`）、zipalign OK，release
  非 debuggable、debug 可调试；`dist/SHA256SUMS` 已更新为 1.5.1 release APK。
- 模拟器（`emulator-5554` / AVD `mwi_api35`，Android 15 / API 35，WebView 124.0.6367.219）：
  1.5.0 → 1.5.1 覆盖升级（同源码 debug-key 临时包，保留旧数据）后旧 `mwi_updates` 渠道被删除、
  无 1002 通知；启动 `[startup] complete total=5.50 s steps=15`（旧版 16），无 `bg.version_check`
  与脚本更新日志；更多菜单 8 项且无「检查脚本更新」；脚本管理仅两按钮、6 行与开关提示正常；
  6 个脚本注入成功，无 FATAL / ANR / crash。`dist/mwi-shell-1.5.1-debug.apk` 全新安装复核
  `steps=15`、6 脚本注入、无旧错误行。
- 静态检查：`node docs/qa/source_audit.mjs` **66/66 PASS**；APK 资源 / DEX 中旧字符串、旧菜单项、
  旧类与旧 API 均为 0（仅 legacy 清理常量）。
- **推送与发布（2026-12-29）**：代码已 fast-forward 推送到 `origin/main`（`0cc3c9c..bbba52a`，
  远端 HEAD `bbba52a`，含前一个未推送提交 `371633a`）；1.5.1 APK 与 `update.json` 已原子发布到
  `lgz`（未运行 `server/deploy.sh`，未修改服务端代码；旧 1.5.0 / 1.4.1 APK 保留）。新 manifest
  683 字节（SHA-256 `8c583d2db038ad95ac01a1713f96bd410ea1c77ab99188be5efedf542a0cd6ba`），字段为
  `versionCode` 18 / `versionName` "1.5.1" / `apkUrl`
  `http://101.133.156.172:18080/mwi/mwi-shell-1.5.1.apk` / `sha256`
  `73ae2eab6aa7a1e6a8447fdafffa3f859865cf3bc95dfcdb69193546cbace23d` / `sizeBytes` 7,731,528；
  旧 manifest 曾指向 1.5.0（versionCode 17，7,434,778 字节，SHA-256 `c8f268ef…cc2dd`）并已备份。
  公网验证：`GET /mwi/update.json` 200（683 字节，正文与本地新 manifest 逐字节一致）、
  `HEAD /mwi/mwi-shell-1.5.1.apk` 200（7,731,528 字节）、实际公网下载 APK 与本地 release 包逐字节
  一致，旧 1.5.0 / 1.4.1 APK HEAD 仍 200，`healthcheck.sh` 输出 `HEALTH: OK`，远端 `server.log`
  记录发布与 e2e 请求。
- **应用内更新 e2e（1.5.0 → 1.5.1）**：AVD `mwi_api35` 全新安装 `dist/mwi-shell-1.5.0.apk`
  （versionCode 17）→ 更多 → 检查应用更新 → “发现新版本 1.5.1（versionCode 18，7,731,528 字节）”
  → 立即更新 → 下载并校验完成“更新已下载” → 立即安装 → 首次引导允许“安装未知应用” → 系统安装器
  确认 Update → `App installed`；`dumpsys package` 为 versionCode 18 / versionName 1.5.1
  （`firstInstallTime` 保留、`lastUpdateTime` 更新）；启动 1.5.1：更多菜单 8 项且无「检查脚本更新」，
  再次检查更新显示“已是最新版本 1.5.1（versionCode 18）”；无 FATAL / ANR，crash buffer 0 行。
  证据在 `docs/qa/evidence/script-update-removal-1.5.1/publish/`（`summary.md`、旧/新 manifest、
  上传日志、公网头/正文/下载校验、healthcheck、`server.log` 摘录、e2e 截图/XML）。
- 仍未覆盖：页面未登录游戏，未做真实游戏内操作、游戏页脚本菜单或脚本页面内更新检查实测；未直接
  查询远端上传 trace；未在真机、其他 Android 版本或厂商 ROM 验证。局限见 1.5.1 发布文档。

**1.5.0 的 QA 验收结论为 PASS**（启动日志实时上传与 `lgz` 托管，debug 构建 + Android 15 /
API 35 模拟器，2026-12-29），详见 [docs/releases/1.5.0.md](docs/releases/1.5.0.md)。
本机证据分两轮（均被 gitignore、仅本机保留）：最终合并后回归在
`docs/qa/evidence/startup-log-hosting-merge/SUMMARY.md`（35 个证据文件），合并前完整验收在
`docs/qa/evidence/startup-log-hosting/SUMMARY.md`（45 个证据文件，历史）：

**合并后回归（最终构建，main 启动优化已合入）— PASS**

- `tools/build.sh test` 通过：JUnit **157** 项（0 失败 / 1 项可选跳过；1.4.1 的 119 项 + 主分支
  启动边界/并行版本检查 9 项 + 本分支上传测试 26 项 + 合并整合新增 `resetStep` 监听测试 3 项；
  其中 `StartupTraceTest` 21、`StartupTraceListenerTest` 10、`MetaUpdateCheckerTest` 16、
  `StartupLogJsonTest` 9、`StartupLogUploaderTest` 10）+ Node bootstrap **19** 项（17 通过 /
  2 项可选跳过）+ server Python **39** 项。
- 最终 `dist/mwi-shell-1.5.0-debug.apk` 为 **10,079,021 字节**，SHA-256
  `a15247b70d4ef56d3aecd818f2cda9718cfa32f59804a1a4758ee893a849fb2f`，v2 调试签名；同签名
  `adb install -r` 覆盖合并前 debug 包成功并保留数据。未构建 release，远程 `update.json` 仍为
  1.4.1（versionCode 16），未发布 1.5.0（当时状态；1.5.0 后续曾作为发布版本，现由 1.5.1 取代）。
- **实时上报与完成边界**：13:47:26 冷启动（`LaunchState: COLD`，TotalTime 2609 ms）；
  13:47:27.020 首次看到进行中会话 `completed=false`、`seq=2`；启动中观察到 9 个未完成状态
  （`seq 2→15`）；13:47:34.231 首次完成，`seq=17`、`kind=complete`、`totalMs=7181`、16 步，
  此时 `page.resources` 与 `bg.version_check` 仍为后台 RUNNING；logcat
  `[startup] complete total=7.18 s steps=16`。完成后同一会话继续补发 `seq=18`
  （13:47:40.867 `bg.version_check=DONE`）与 `seq=19`（13:48:18.677 `page.resources=DONE`，
  `totalMs` 仍为 7181，logcat late background 47.50 s）；最终 `eventCount=19`、16 步全部
  DONE；无 FATAL / ANR，crash buffer 0 字节。
- **查看页、服务与令牌**：查看页 / API 401/200 正常，无头 Chrome 可加载并自动选中合并后会话；
  远端 healthcheck 通过；35 个证据文件、19 个远端文件、git 跟踪文件与 journal 的令牌扫描均
  无命中。
- 合并后未重测：远端停机/恢复、systemd `kill -9` 自动重启、`reload` / `renderer_rebuild`
  reason 与主机重启；`reload` / `renderer_rebuild` 在两轮均未动态验证，只有单测覆盖。未构建
  release，未在真机或移动浏览器验证；明文 HTTP 为既有架构限制。

**合并前完整验收（历史，使用合并前 debug 包 9,033,925 字节 / SHA-256
`421b6daad9aba47d96ef66a7e56c19e35da35bcf160669ee0a1b1088303e7823`）— PASS**

- 合并前完整验收（2026-12-29 12:03–12:11 CST）覆盖：12:04:56 冷启动，12:04:57 首次看到
  `completed=false`，共 14 次状态变化，12:06:23 完成时 `seq=22`、16 步、logcat
  `[startup] complete total=86.38 s steps=16`；停止 `mwi-update.service` 后冷启动
  `TotalTime=1902 ms`，恢复后完成快照送达（15 步 / 83.28 s）；查看页、`kill -9` 后约 2 秒
  systemd 拉起（`NRestarts 0→1`，会话数据保留）、原 `update.json` / APK 哈希与 405/403
  契约回归；45 个证据文件、18 个远端文件与 journal 令牌扫描 0 命中。该轮使用合并前代码与
  debug 包，以上停机、自动重启与更新通道完整回归未在合并后重测。

**1.4.1 的 QA 验收结论为 PASS**（应用内自更新端到端，Android 15 / API 35 模拟器，2026-12-28），
详见 [docs/releases/1.4.1.md](docs/releases/1.4.1.md) 与本机证据
`docs/qa/evidence/app-update/50-e2e-update-report.md`（证据目录被 gitignore，仅本机保留）：

- 在 `emulator-5554`（Android 15 / API 35，WebView 124.0.6367.219）上，1.4.0 通过
  **更多 → 检查应用更新** 请求 `http://101.133.156.172:18080/mwi/update.json`，弹窗显示当前 1.4.0
  （versionCode 15）→ 新版本 1.4.1（versionCode 16）、大小与更新说明；点击“立即更新”后从同源下载
  **7,419,622 字节** APK（远程访问日志：17:35:25 `GET /mwi/update.json 200 561`、17:36:18
  `GET /mwi/mwi-shell-1.4.1.apk 200 7419622`），显示进度并在校验完成后显示“更新已下载”。
- 点击“立即安装”跳转系统“安装未知应用”设置页，开启“Allow from this source”后返回，应用
  `onResume` 自动继续并调起系统安装器；在系统安装器确认 Update 后覆盖安装成功
  （`installerPackageName=com.google.android.packageinstaller`，`firstInstallTime` 保留）。
- 更新后 `versionCode=16` / `versionName=1.4.1`，已安装 APK 大小与 SHA-256
  `b0a5a1c4bc84d09f20c3da833e3ec5e7f583ddb809a318d47ce5d2034f7521e3` 与清单一致；v2 签名证书
  `a6058156696a48487e89be30ae0e6a6a69d7a6312a91beceb29bbcab0bb541a8` 与 1.4.0 相同；旧进程退出
  原因 `PACKAGE UPDATED`（非崩溃）；更新后启动与显式冷启动正常，再次检查显示“已是最新版本：
  1.4.1（versionCode 16）”，“关于”显示版本 1.4.1，无崩溃 / ANR。
- 本次 QA 仅覆盖 Android 15 / API 35 模拟器上的主成功路径（另含 1.4.0 的检查超时失败态）；未在
  真机、API 26–28 真机或其它 ROM 验证，取消下载 / 断网 / 校验失败 / 拒绝授权 / 进程回收等异常分支
  未端到端实测；证据与限制见 [docs/releases/1.4.1.md](docs/releases/1.4.1.md)。

**1.4.0 的 QA 验收结论为 PASS**（应用自更新基线，Android 15 / API 35 模拟器，2026-12-28），详见
[docs/releases/1.4.0.md](docs/releases/1.4.0.md) 与本机证据
`docs/qa/evidence/app-update/40-1.4.0-baseline-report.md`：

- 从 1.2.1（versionCode 13）以同一 release 签名 `adb install -r` 覆盖安装
  `dist/mwi-shell-1.4.0.apk`（7,419,618 字节，SHA-256
  `f1f302ec1a683ae79e7f82cb0067813bc596c645db5c35aee171f4ecdf822c95`，证书 SHA-256 同上）成功；
  已安装 APK 与本地 `dist` 文件逐字节相同，冷启动与“启动日志”正常。
- “更多”菜单实测 **9 项**（新增“检查应用更新”，原 8 项入口全部保留）；更新服务端口尚未放行时，
  “检查应用更新”显示“正在检查应用更新…”→“检查更新失败 / 连接更新服务器超时…”，可“重试”或
  “关闭”，重试同样失败，关闭后回到首页，进程稳定、无崩溃 / ANR。
- 1.4.0 的成功检查、下载、未知来源授权与系统安装路径由 1.4.1 端到端验收以 1.4.0 为更新前版本覆盖
  （同一套更新实现）。

**构建 / 自动测试与静态校验（1.4.1 历史产物）**：

- `tools/build.sh test` 通过（当前工作区）：JUnit **165** 项（1.4.1 交付时 119 项 + 主分支启动
  边界/并行版本检查 9 项 + 启动日志上传 26 项 + 合并整合 `resetStep` 监听测试 3 项 + 内置脚本
  `@resource` 支持 8 项；其中 `com.lgz.mwishell.update` 55 项；`/private/tmp/mwi-source` 存在时
  0 跳过，缺失时 1 项可选在线源检查跳过）+ Node bootstrap **21** 项（含 2 项可选在线源用例；
  `/private/tmp/mwi-source` 缺失时 19 项通过、2 项跳过）+ server Python **39** 项。1.4.1 交付时
  （其中 JUnit 119 项）独立审查以 `--rerun-tasks` 复核结果一致，未发现阻断 / 高 / 中问题。
- `tools/build.sh release` 通过，生成并签名 `dist/mwi-shell-1.4.1.apk`（7,419,622 字节，SHA-256
  `b0a5a1c4bc84d09f20c3da833e3ec5e7f583ddb809a318d47ce5d2034f7521e3`）：`apksigner verify` 为 v2
  签名，证书 SHA-256 `a6058156696a48487e89be30ae0e6a6a69d7a6312a91beceb29bbcab0bb541a8`；
  `aapt2 dump badging` 为 `com.lgz.mwishell`、versionCode 16 / versionName 1.4.1、minSdk 26 /
  targetSdk 35、非 debuggable；`zipalign` 通过。合并后的 Manifest 含 `REQUEST_INSTALL_PACKAGES`
  与非导出的 FileProvider；`network_security_config` 仅对 `101.133.156.172` 放行明文；更新相关
  类、菜单与字符串已打入 APK。调试包 `dist/mwi-shell-1.4.1-debug.apk`（8,929,327 字节，SHA-256
  `fad8f5556dda1598514fcd5efdd5b2e1f5d9ad4ce05942f66f00135cf23b571c`）。
- 1.4.0 基线产物保留在本机 `dist/mwi-shell-1.4.0.apk`（7,419,618 字节，SHA-256
  `f1f302ec1a683ae79e7f82cb0067813bc596c645db5c35aee171f4ecdf822c95`）。
- 更新 UI 只提供中文文案；下载与校验在单线程后台执行，回调切回主线程；Activity 销毁时清除监听并
  关闭对话框。独立审查的低优先级后续项（下载整体 / 停滞时长上限、恢复待安装状态前预哈希、关键
  pending 标记改用 `commit()`、少量主线程清理 IO、补边界单测、文档措辞 / 注释）未纳入 1.4.1，
  记录在 [1.4.1 发布文档](docs/releases/1.4.1.md) 的「独立审查与后续改进」；QA 观察到的
  检查失败文案重复记在 [1.4.0 发布文档](docs/releases/1.4.0.md) 的「观察与局限」。

**1.3.0 的 QA 验收结论为 PASS**（历史），详见
[docs/releases/1.3.0.md](docs/releases/1.3.0.md)（新增启动日志；JUnit 64 项 / Node 19 项，
Android 15 / API 35 模拟器冷启动、自动/点击收起、重新载入与 M1 边界修复复验）。
**1.2.1 的 QA 验收结论为 PASS**（历史），详见
[docs/releases/1.2.1.md](docs/releases/1.2.1.md)（Android 15 / API 35 模拟器、WebView 124、
release 冷启动实测）。1.2.0 的验收为 **FAIL**：内置 MWITools 的 2,104,117 B 正文整行读取超过
Android CursorWindow 的约 2MB 上限，`SQLiteBlobTooBigException` 导致 MWITools 没有运行；
1.2.1 改为分块读取后通过（[docs/releases/1.2.0.md](docs/releases/1.2.0.md)，仅作 FAIL 历史）。
更早的历史：[docs/releases/1.1.6.md](docs/releases/1.1.6.md)（长按 guard，PASS）、
[docs/releases/1.1.5.md](docs/releases/1.1.5.md)（PASS）、
[docs/releases/1.1.4.md](docs/releases/1.1.4.md)（FAIL）、
[docs/releases/1.1.3.md](docs/releases/1.1.3.md)（PASS），更早见
[docs/releases/1.0.3.md](docs/releases/1.0.3.md)。

1.3.0 的历史验证覆盖：启动日志面板（处理项清单 / 当前项 / 每项耗时 / 实时总耗时 / 后台检查灰显）、
2 秒自动收起与点击收起、`EXTRA_RELOAD` 重新载入新一轮、M1 边界（`onPageFinished` 等待脚本期间
顶层跳转）动态复现与修复复验。1.2.1 的历史验证覆盖：全新数据 + 飞行模式离线 seed（seed 6 个，恢复网络后 6 脚本全
start/ok）、seed 幂等；1.1.6→1.2.1 升级 seed 写入 6 个脚本，sunny 的停用状态保留，
`script_values` 427 项不变，boot scripts=5 → 重新启用 sunny 后 6 个全部 ok，无
`SQLiteBlobTooBigException` / scriptError；版本检查只提醒（26.4.25 → 26.4.27/28 的通知 1002
无 action、点击不 reload、同批去重、无更新取消通知、检查失败不改脚本、脚本管理行内新版本与
“检查版本”按钮）；MWITools 合成 harness（DPS 便签卡 / 汇总 / 购物车 / 互斥 / S1–S15 /
G1–G6）；长按 guard、暗色、状态栏/导航栏、顶部/底部安全区、触发区、8 项菜单、静默通知 / FGS /
WakeLock、`onNewIntent` reload、双 BACK 退出与 release 冷启动等回归。当前（1.5.1）构建的自动
测试：

```sh
tools/build.sh test   # JUnit 149 + Node bootstrap 21 + server Python 39（0 失败 / 0 跳过）
                      # 1.5.1 移除了 MetaUpdateCheckerTest（16 项；165 - 16 = 149）
```

1.3.0 历史未验证 / 残余风险：启动日志行内只展示状态、名称与耗时，失败原因在 `adb logcat` 与脚本管理中查看；
后台版本检查若在启动完成后才结束，完成态面板不会刷新该行；慢网络下 `onPageFinished` 可迟至约 84 秒才触发，
期间面板一直显示“游戏页面加载”（1.3.0 时的行为；1.5.0 已改为上文 DOM-ready 完成边界与 15 秒兜底）；
页面错误层 / 渲染进程崩溃 / seed 失败路径为
静态审查与既有单测覆盖，未在模拟器动态触发。其余限制沿用 [1.2.1 发布文档](docs/releases/1.2.1.md)：
**未登录真实游戏**，
未登录首页没有 `.GamePage_*` DOM，`#mwitools-procurement-host` 不会挂载（character-scope），
真实 React 游戏 DOM、真实 WebSocket 战斗消息下的归因与 DPS 汇总未验证（harness 是 jsdom +
合成向量）；30 分钟后台定时检查 / 跨进程去重未实测；seed 失败路径只在 JUnit 覆盖；三键导航
切换只做了短时边界验证；网络恢复后首次重试曾短暂出现 “Webpage not available”，随后成功，
未判定为回归。更早的后台计时保持（1.1.3）、1.1.5 的安全区端点和 Android 版本/ROM 覆盖等
未测项以对应版本的发布文档为准。

从源码构建（新电脑的环境准备见 [docs/CONTINUE.md](docs/CONTINUE.md)；原始开发机工具链见
[docs/BUILD.md](docs/BUILD.md)）：

```sh
git clone https://github.com/lgzzzz/mwi-webview.git mwi-webview
cd mwi-webview
source tools/android-env.sh
tools/build.sh test      # JUnit + Node + server Python 测试（无 python3 时跳过服务端测试）
tools/build.sh debug     # 生成 dist/mwi-shell-1.5.1-debug.apk（无签名材料时用默认 debug key，不能覆盖已装 release）
tools/build.sh release   # 需恢复签名材料；生成 dist/mwi-shell-1.5.1.apk
```

`dist/` 是本地构建输出，已 gitignore、不入库。构建 release 前，先从私有备份恢复
`keystore/mwi-shell-release.jks` 与仓库根 `keystore.properties`，并执行
`chmod 600 keystore/mwi-shell-release.jks keystore.properties`；字段示例见
`keystore.properties.example`，说明见 [docs/SIGNING.md](docs/SIGNING.md)。

构建带启动日志上传的 APK 前，还需按「启动日志」一节的命令从 `lgz` 读取 `ingestToken`，写入仓库根
`log.properties`（示例见 `log.properties.example`，权限建议 600，已被 `.gitignore` 忽略）。
缺少该文件时仍可构建，但上传功能静默禁用；1.5.0 最终验收所用的 debug 包包含真实配置（历史），
1.5.1 验收所用的 dist debug 包包含真实配置，但本轮未直接查询远端上传 trace；覆盖升级使用的同源码
debug-key 临时包未配置上传。

主要目录：`app/src/main/java/com/lgz/mwishell/` 是运行时（Activity、前台服务、通知、长按 guard、
顶部/底部安全区、下拉操作区、下拉触发区；`BottomSafeAreaSettings` / `BottomSafeAreaSheet` /
`PulldownTriggerSettings` / `PulldownTriggerSheet` / `NoTextSelectionGuard` 等），`.../engine/`
是内置脚本 seed（`BuiltinSeeder`）、SQLite `ScriptStore`、脚本来源目录（`ScriptCatalog`，URL
供 `GM_info` 与来源展示）、GM 兼容层和注入；`.../update/` 是应用自更新（清单解析与校验、同源与
版本判定、SHA-256、下载器、APK 安装前校验、`AppUpdateController` 状态机）；`.../startuplog/`
是启动日志实时上传
（`StartupLogUploader`、`StartupLogJson`）；`app/src/main/assets/scripts/` 是 6 个内置脚本、
5 份 `@require` 依赖、1 份 `@resource` 资源（`resources/mwiCombat.json`）、`require-map.txt` 与
`resource-map.txt`，`app/src/main/assets/mwi-bootstrap.js` 是 document-start 引导；测试在
`app/src/test/`。

仓库结构：`docs/` 存放架构、构建、签名、模拟器、测试、DPS 归因、设计稿与 QA 文档（索引见
[docs/README.md](docs/README.md)）；`tools/` 是环境（`tools/android-env.sh`）、构建
（`tools/build.sh`）、产物校验（`tools/verify.sh`）和模拟器（`tools/emulator.sh`）脚本；
`server/` 是 `lgz` 上的更新/启动日志服务端源码、systemd 单元、部署与测试（见
[server/README.md](server/README.md)）；
`gradle/libs.versions.toml` 集中管理依赖版本，`app/build.gradle.kts` 是应用构建脚本。变更记录见
[CHANGELOG.md](CHANGELOG.md)。

设计约定和接口见 [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)，设计稿在
[docs/designs/](docs/designs/README.md)，DPS 归因规则见 [docs/DPS-ATTRIBUTION.md](docs/DPS-ATTRIBUTION.md)。
签名信息见 [docs/SIGNING.md](docs/SIGNING.md)，模拟器用法见 [docs/EMULATOR.md](docs/EMULATOR.md)，
测试说明见 [docs/TESTING.md](docs/TESTING.md)，日志服务运维见
[server/README.md](server/README.md)；新电脑从 [docs/CONTINUE.md](docs/CONTINUE.md) 开始。
