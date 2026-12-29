# 变更记录

本文件记录银河奶牛放置 Android WebView 壳的用户可见变化。格式参考 [Keep a Changelog](https://keepachangelog.com/zh-CN/1.1.0/)，按版本倒序排列。文档索引见 [docs/README.md](docs/README.md)，各版本的验收记录见 [docs/qa/README.md](docs/qa/README.md)。

版本标题中的日期取自对应的 QA 验收记录；QA 记录未给出日期的中间版本只写版本号。QA 结论为 FAIL 的中间版本已被后续版本取代，不应安装。

## [1.5.0] - 2026-12-29

QA 验收：[ADDENDUM-1.5.0](docs/qa/ADDENDUM-1.5.0.md)（**PASS**，启动日志实时上传与 `lgz` 托管；合并后最终回归 + 合并前完整验收；debug 构建，Android 15 / API 35 模拟器）

### 变更

- 版本升至 1.5.0（versionCode 17）。**远程 `update.json` 仍为 1.4.1（versionCode 16），本次未发布
  1.5.0，也未构建 release APK**（工作树缺少 release 签名材料）；端到端验收使用 debug 包。
- 合入主分支提交“优化启动加载与脚本检查耗时”，启动与版本检查体验有以下变化：
  - 启动完成边界改为 **DOM 就绪（bootstrap 的 `dom-ready` 事件，`onPageFinished` 兜底）+
    全部启用脚本完成**：DOM 就绪后若仍有脚本未上报结果，最多再等 2 秒，超时的脚本标记为跳过；
    若 15 秒内仍未进入可交互流程（DOM 就绪事件和 `onPageFinished` 都未到达），兜底收尾并显示
    页面，未完成的页面/脚本步骤标记为跳过（`page.domready` 显示“等待超时，页面未就绪”）。真实的
    页面加载失败、HTTP/SSL 错误和渲染进程崩溃仍优先进入错误层。
  - “游戏页面加载”（页面资源，`page.resources`）改为后台步骤：`onPageStarted` 开始、
    `onPageFinished` 结束并补记实际耗时，显示为灰显的“后台·不阻塞”，不计入总耗时；完成后的
    2 秒面板保持期内会刷新该行，trace 完成后晚到只补记日志/行。
  - 后台脚本版本检查错峰到页面可交互（启动日志收尾前）才启动，不再与首屏资源加载同时抢网络；
    回到前台时页面正在加载也跳过。6 个 metadata 请求并行发出，单请求总超时 8 秒、整轮最多
    10 秒，超时或失败只影响对应脚本；手动检查与保活服务的 30 分钟周期检查不受错峰影响。
  - 启动时预热脚本 bundle 缓存：seed 成功后清空缓存，在后台按 `@run-at` 顺序预热已启用脚本，
    页面 document-start 注入时直接读取缓存；`setEnabled` 后缓存失效并重新预热，bundle 接口与
    注入顺序不变。
  - 同一 trace 内再次顶层导航时用 `StartupTrace.resetStep` 重置页面步骤并重排 15 秒兜底，旧文档
    的终态不会让新页面提前完成。启动日志失败详情仍看 logcat，`[perf]` 行额外输出 Navigation/
    Resource Timing 诊断。
- 启动日志实时上传：`StartupTrace` 新增不可变 `Snapshot` / `Listener`，步骤新增、开始、完成、
  失败、跳过、`resetStep` 重置、完成汇总，以及后台步骤（页面资源、脚本版本检查）的创建与结束会
  立即异步上报；上传与启动面板、加载耗时互不阻塞。`App` 在进程启动时先建会话，`MainActivity`
  的重载、Activity 重建与渲染进程重建分别使用对应 reason；每个事件都是自包含的完整快照，包含
  App 版本、设备型号/Android 版本、步骤状态/耗时/详情与总耗时，不包含游戏 URL/角色 ID、账号、
  页面内容、Android ID 或 logcat。`resetStep` 只在真实改变步骤状态时触发上报。
- 新增 `com.lgz.mwishell.startuplog`（`StartupLogUploader`、`StartupLogJson`）：后台单线程、
  每会话只保留最新待发快照、瞬时错误最多 5 次指数退避（0.5/1/2/4 秒）、永久 4xx 不重试、禁用
  重定向、令牌只在请求头；无磁盘离线补传，失败不弹窗、不影响启动。
- 构建配置：仓库根 `log.properties`（已忽略，示例 `log.properties.example`）提供 `uploadUrl` /
  `uploadToken`，构建时写入 BuildConfig；缺失或占位符时上传静默禁用。真实令牌未入库。
- `lgz` 更新服务纳入仓库 `server/` 并扩展为更新 + 启动日志服务：沿用 `101.133.156.172:18080`
  与原 `/mwi/` 更新契约，新增携带 Bearer 令牌的日志上报/查询接口和 `/logs/` 查看页（每 2 秒
  刷新，view token 只存 `sessionStorage`）。日志按会话写入 NDJSON（逐条 fsync、重启恢复、
  `seq` 去重且允许跳号），带 64 KiB 请求、每会话 200 条、200 会话、64 MiB / 14 天清理和每 IP
  限流；日志目录不对外静态提供。
- 服务改由用户级 systemd 单元 `mwi-update.service` 托管：`Restart=always` / `RestartSec=2`、
  `enabled` + linger 随开机启动，无需 root；原 PID 文件/nohup 管理移除，`ctl.sh` 等委托
  `systemctl --user`，`healthcheck.sh` 同时校验更新与日志接口。新增幂等 `server/deploy.sh`。
- 文档：新增 [server/README.md](server/README.md)（接口 schema、限额、令牌获取、部署与运维），
  更新 README、ARCHITECTURE、TESTING 与文档索引。

### 验证

- `tools/build.sh test` 通过（合并后当前工作区）：JUnit **157** 项（0 失败 / 1 项可选跳过；
  1.4.1 的 119 项 + 主分支启动边界/并行版本检查 9 项 + 本分支上传测试 26 项 + 合并整合新增
  `resetStep` 监听测试 3 项；`StartupTraceTest` 21、`StartupTraceListenerTest` 10、
  `MetaUpdateCheckerTest` 16、`StartupLogJsonTest` 9、`StartupLogUploaderTest` 10）+ Node
  bootstrap **19** 项（17 通过 / 2 项可选跳过）+ server Python **39** 项（`server/tests`）。
- `tools/build.sh debug` 生成最终 `dist/mwi-shell-1.5.0-debug.apk`（10,079,021 字节，SHA-256
  `a15247b70d4ef56d3aecd818f2cda9718cfa32f59804a1a4758ee893a849fb2f`，v2 调试签名；
  versionCode 17 / versionName 1.5.0）；合并后以同签名 `adb install -r` 覆盖合并前 debug 包
  成功并保留数据。未构建 release。

### 验收

- **合并后回归（最终构建，main 启动优化已合入；2026-12-29 13:46–13:50 CST）— PASS**：
  13:47:26 冷启动（`LaunchState: COLD`，TotalTime 2609 ms）；13:47:27.020 首次看到进行中
  会话（`completed=false`、`seq=2`）；共观察到 9 个未完成状态（`seq 2→15`）；13:47:34.231
  首次完成，`seq=17`、`kind=complete`、`totalMs=7181`、16 步，此时 `page.resources` 与
  `bg.version_check` 仍为后台 RUNNING，logcat
  `[startup] complete total=7.18 s steps=16`。完成后同一会话继续补发 `seq=18`
  （13:47:40.867 `bg.version_check=DONE`）与 `seq=19`（13:48:18.677 `page.resources=DONE`，
  `totalMs` 仍为 7181，logcat late background 47.50 s），最终 `eventCount=19`、16 步全部
  DONE；无 FATAL / ANR、crash buffer 0 字节。查看页 / API 401/200 与无头 Chrome 正常；
  远端 healthcheck 通过；35 个证据文件、19 个远端文件、git 跟踪文件与 journal 的令牌扫描
  均 0 命中。
- **合并前完整验收（历史，使用合并前 debug 包 9,033,925 字节 / SHA-256
  `421b6daad9aba47d96ef66a7e56c19e35da35bcf160669ee0a1b1088303e7823`；2026-12-29
  12:03–12:11 CST）— PASS**：12:04:56 冷启动，12:04:57 首次看到 `completed=false`，共 14 次
  状态变化，12:06:23 完成时 `seq=22`、16 步、logcat
  `[startup] complete total=86.38 s steps=16`；停止 `mwi-update.service` 后冷启动
  `TotalTime=1902 ms`，恢复后完成快照送达（15 步 / 83.28 s），停机超过 5 次重试窗口的中间
  快照不补传；无头 Chrome 查看页正常；`kill -9` 后约 2 秒 systemd 拉起（`NRestarts 0→1`），
  healthcheck 通过、会话数据保留，`enabled` 且 `Linger=yes`；原 `update.json` / APK 哈希与
  405 / 403 契约回归通过；45 个证据文件、18 个远端文件与 journal 的令牌扫描均无命中。该轮
  使用合并前代码与 debug 包，以上停机、自动重启与更新通道完整回归未在合并后重测。
- 合并后未重测远端停机 / 恢复、systemd `kill -9` 自动重启、`reload` / `renderer_rebuild`
  reason 与主机重启；`reload` / `renderer_rebuild` 在两轮均未动态触发，仅由单测覆盖。未构建
  release，未在真机或移动浏览器验证；明文 HTTP 为既有架构限制。

## [1.4.1] - 2026-12-28

QA 验收：[ADDENDUM-1.4.1](docs/qa/ADDENDUM-1.4.1.md)（**PASS**，应用内自更新端到端，Android 15 / API 35 模拟器）

### 变更

- 版本升至 1.4.1（versionCode 16）。1.4.1 是用于验证应用内自更新的新版本，包含 1.4.0 的全部能力：
  手动检查 `http://101.133.156.172:18080/mwi/update.json`、清单严格校验与同源限制、下载进度与取消、
  `sizeBytes` / SHA-256 校验、APK 包名 / `versionCode` / 签名证书校验、FileProvider + 系统安装器、
  安装未知应用设置引导、取消安装后不重复弹出与 pending 状态恢复。相对 1.4.0 仅提升应用版本号，
  不改动更新逻辑、WebView、内置脚本、启动日志、安全区、下拉操作区与保活行为。
- 作为远程 `update.json` 的目标版本（versionCode 16），用于在已安装 1.4.0 的设备上端到端验证
  “检查应用更新 → 立即更新 → 下载并校验 → 允许安装未知应用 → 系统安装器 → 覆盖升级”。

### 验证

- `tools/build.sh test`：JUnit 119 项（原有 64 项 + 应用更新 55 项；1 项可选在线源检查跳过）通过；
  Node bootstrap 19 项（17 项通过，2 项可选跳过）通过。
- `tools/build.sh release`：生成并签名 `dist/mwi-shell-1.4.1.apk`（7,419,622 字节，SHA-256
  `b0a5a1c4bc84d09f20c3da833e3ec5e7f583ddb809a318d47ce5d2034f7521e3`）；`tools/verify.sh`
  校验通过（v2 签名，证书 SHA-256 `a6058156696a48487e89be30ae0e6a6a69d7a6312a91beceb29bbcab0bb541a8`、
  zipalign 通过；包信息 `com.lgz.mwishell`、versionCode 16 / versionName 1.4.1、minSdk 26 /
  targetSdk 35、非 debuggable）。1.4.0 产物 `dist/mwi-shell-1.4.0.apk`（7,419,618 字节，SHA-256
  `f1f302ec1a683ae79e7f82cb0067813bc596c645db5c35aee171f4ecdf822c95`）保留未改动。
- 调试包 `dist/mwi-shell-1.4.1-debug.apk`（8,929,327 字节，SHA-256
  `fad8f5556dda1598514fcd5efdd5b2e1f5d9ad4ce05942f66f00135cf23b571c`）同为本地构建产物。

### 验收

- 2026-12-28 在 `emulator-5554`（Android 15 / API 35，WebView 124.0.6367.219）完成 1.4.0 → 1.4.1
  应用内更新端到端验收（**PASS**）：1.4.0 经 **更多 → 检查应用更新** 发现 1.4.1，确认后从
  `http://101.133.156.172:18080/mwi/mwi-shell-1.4.1.apk` 下载 7,419,622 字节 APK 并校验通过；
  跳转系统“安装未知应用”设置页开启并返回后自动继续调起系统安装器，用户确认 Update 后覆盖安装
  成功。远程访问日志对应 `GET /mwi/update.json 200 561`（17:35:25）、
  `GET /mwi/mwi-shell-1.4.1.apk 200 7419622`（17:36:18）与再次检查
  `GET /mwi/update.json 200 561`（17:39:44）。
- 更新后 `versionCode=16` / `versionName=1.4.1`，已安装 APK 7,419,622 字节、SHA-256 与清单一致；
  v2 证书 SHA-256 与 1.4.0 相同；`firstInstallTime` 保留，旧进程退出原因 `PACKAGE UPDATED`；
  `logcat` 无崩溃 / ANR。安装后启动、显式冷启动、再次检查“已是最新版本：1.4.1（versionCode 16）”、
  “关于”显示版本 1.4.1 均正常。
- 独立审查（task-7）：无阻断 / 高 / 中问题；低优先级改进未纳入本版本。证据：
  `docs/qa/evidence/app-update/50-e2e-update-report.md`（本机，gitignored）。

### 已知限制

- 端到端验收仅覆盖 Android 15 / API 35 模拟器（`mwi_api35`）的主成功路径；未在真机、API 26–28
  真机或其它厂商 ROM 验证，未端到端验证取消下载、断网、大小 / SHA-256 / 包 / 签名校验失败、拒绝
  授权、取消系统安装器、设置 / 安装期间进程被回收等异常分支（检查超时失败 / 重试 / 关闭由 1.4.0
  基线覆盖）。
- 独立审查提出的低优先级改进留待后续迭代：下载整体 / 停滞时长上限；进程重建恢复待安装状态前预哈希
  （当前在点击安装前强制重新完整校验）；关键 pending 标记由 `apply()` 改为 `commit()`；把少量主线程
  SharedPreferences / 清理 IO 移到工作线程；补少量边界单测；文档措辞（`READY_TO_INSTALL` 时点击
  菜单只重显待安装弹窗）与注释。另 QA 观察到检查失败文案重复（原因已含“请检查网络后重试”，外层
  又追加一次），非阻塞，未在本版本修改。
- 应用更新仍为手动触发、固定 HTTP 更新源与严格清单校验；系统清理 `cacheDir` 会丢失待安装包；
  成功路径无应用侧 `MwiUpdate` 成功日志（仅 `Log.w`），验收依靠 UI、系统日志与远程访问日志交叉证明。

## [1.4.0] - 2026-12-28

QA 验收：[ADDENDUM-1.4.0](docs/qa/ADDENDUM-1.4.0.md)（**PASS**，应用自更新基线，Android 15 / API 35 模拟器）

### 新增

- 应用自身更新：**更多**菜单新增“检查应用更新”（菜单共 9 项），手动请求固定清单
  `http://101.133.156.172:18080/mwi/update.json`。中文状态覆盖检查中、已是最新、发现新版本、
  检查失败（可重试）、下载进度、下载完成待安装、下载失败（可重试）与安装失败（可重试）。
- 清单严格校验：固定字段 `versionCode`、`versionName`、`apkUrl`、`sha256`、`sizeBytes`、
  `changelog`（字符串或 `null`）；拒绝缺失 / 未知 / 重复字段、错误类型、小数、越界数值、
  非法 URL、非同源 `apkUrl` 与超过 64 KiB 的响应。仅远端 `versionCode` 严格大于当前版本
  （`BuildConfig.VERSION_CODE`）时提示更新，禁止降级；确认弹窗显示当前版本、新版本名称与
  `versionCode`、安装包大小和更新说明，按钮“立即更新 / 稍后”。
- 下载与完整性：OkHttp 下载到 `cacheDir/updates/mwi-shell-<versionCode>.apk.part`，显示进度并
  支持取消；只允许同源重定向（最多 3 次），处理非 200、超时（连接 15 秒 / 读取 30 秒 / 清单
  总时长 30 秒）与 IO 错误；APK 上限 150 MiB。只有实际字节数等于 `sizeBytes` 且 SHA-256 与
  清单一致后才改名为 `mwi-shell-<versionCode>.apk`；失败或取消删除 `.part`。
- 安装前校验与系统安装：使用 PackageManager 校验包名 `com.lgz.mwishell`、`versionCode`
  等于清单且大于当前应用、签名证书 SHA-256 与当前已安装应用一致（API 28+ 使用
  `signingInfo`，API 26/27 使用 `signatures`），并再次核对文件大小与 SHA-256；通过后经非导出
  FileProvider（`com.lgz.mwishell.fileprovider`，仅暴露 `cacheDir/updates/`）以
  `content://` + `FLAG_GRANT_READ_URI_PERMISSION` + `application/vnd.android.package-archive`
  调起系统安装器。Manifest 增加 `REQUEST_INSTALL_PACKAGES`。
- 安装未知应用流程：未授权时跳转 `ACTION_MANAGE_UNKNOWN_APP_SOURCES`，返回 `onResume` 且已授权
  时自动继续安装；未授权返回给出提示；调起系统安装器后取消再返回不自动重复弹出。已校验清单与
  “等待授权 / 已调起安装器”标记保存在 SharedPreferences，设置页 / 安装器期间进程被回收后可恢复；
  待安装版本不高于当前版本时清理旧状态与缓存。
- 网络安全配置仅对 `101.133.156.172` 增加 `domain-config` 放行明文 HTTP；`base-config` 仍为
  `cleartextTrafficPermitted="false"`，Manifest 仍为 `usesCleartextTraffic="false"`。
- 新增 55 项纯 JVM 单测（`com.lgz.mwishell.update`，8 个测试类）：清单解析 / 校验、版本判定、
  URL 同源与重定向、SHA-256 流式工具、缓存文件管理、APK 校验规则、本地回环 HTTP 的清单拉取与
  下载校验（重定向 / 大小 / 哈希 / 取消 / 清理）。

### 变更

- 版本升至 1.4.0（versionCode 15）；“关于”对话框补充应用自身更新的手动检查与系统安装说明。
- 脚本版本检查仍为仅提醒，不下载脚本正文、不写脚本、不自动升级；原有启动日志、WebView、安全区、
  下拉操作区与保活逻辑未改动。

### 验证

- `tools/build.sh test`：JUnit 119 项（原 64 项 + 新增 55 项；1 项可选在线源检查跳过）通过；
  Node bootstrap 19 项（17 项通过，2 项可选跳过）通过。
- `tools/build.sh release`：生成并签名 `dist/mwi-shell-1.4.0.apk`（7,419,618 字节，SHA-256
  `f1f302ec1a683ae79e7f82cb0067813bc596c645db5c35aee171f4ecdf822c95`）；`tools/verify.sh`
  校验签名（v2，证书 SHA-256 `a6058156696a48487e89be30ae0e6a6a69d7a6312a91beceb29bbcab0bb541a8`）、
  zipalign 与包信息（`com.lgz.mwishell`、versionCode 15 / 1.4.0、minSdk 26 / targetSdk 35、
  非 debuggable）通过；静态检查确认合并 Manifest 含 `REQUEST_INSTALL_PACKAGES` 与非导出
  FileProvider、网络安全配置仅白名单 `101.133.156.172`、9 项菜单及更新类已打入 APK。
- 调试包 `dist/mwi-shell-1.4.0-debug.apk`（8,957,132 字节，SHA-256
  `db81973e9e0effdc37a4dec522419392df2a4a0f0beacb267aba91d6129443d1`）同为本地构建产物。

### 验收

- 2026-12-28 在 `emulator-5554`（Android 15 / API 35，WebView 124.0.6367.219）完成基线验收
  （**PASS**）：从 1.2.1（versionCode 13）同签名覆盖安装 `dist/mwi-shell-1.4.0.apk`（7,419,618 字节，
  SHA-256 `f1f302ec1a683ae79e7f82cb0067813bc596c645db5c35aee171f4ecdf822c95`）成功，已安装 APK 与
  本地文件逐字节相同，`versionCode=15` / `versionName=1.4.0`，`firstInstallTime` 保留；冷启动与
  启动日志正常。
- “更多”菜单实测 9 项并含“检查应用更新”，原 8 项全部保留；更新服务端口尚未放行时，点击后显示
  “正在检查应用更新…”→“检查更新失败 / 连接更新服务器超时…”，可重试 / 关闭，重试同样失败，关闭
  回到首页，无崩溃 / ANR。
- 1.4.0 的成功检查、下载、未知来源授权与系统安装路径由 1.4.1 端到端验收以 1.4.0 为更新前版本覆盖
  （见 [ADDENDUM-1.4.1](docs/qa/ADDENDUM-1.4.1.md)）。证据：
  `docs/qa/evidence/app-update/40-1.4.0-baseline-report.md`（本机，gitignored）。

### 已知限制

- 应用更新只在用户手动点击时触发，不自动检查、下载或安装；更新源固定为单一 HTTP 地址。
- 基线验收仅覆盖 Android 15 / API 35 模拟器；未在真机、API 26–28 真机或其它厂商 ROM 验证。成功
  下载、未知来源授权、系统安装器与再次检查“已是最新版本”由 1.4.1 端到端验收以 1.4.0 为更新前
  版本覆盖（[ADDENDUM-1.4.1](docs/qa/ADDENDUM-1.4.1.md)）；取消下载、断网、校验失败、拒绝授权、
  取消安装后不重复弹出与进程回收恢复等异常分支尚未端到端实测。
- 系统清理 `cacheDir` 会丢失待安装包，需要重新检查下载；没有可用系统安装器或签名材料丢失时
  无法应用内更新。

## [1.3.0] - 2026-12-28

QA 验收：[ADDENDUM-1.3.0](docs/qa/ADDENDUM-1.3.0.md)

### 新增

- 启动时加载层改为「启动日志」：按顺序显示处理项清单（应用/界面初始化、创建 WebView、准备并注入内置脚本、各已启用脚本、页面 DOM 就绪、游戏页面加载）、当前项与每项耗时、实时总耗时；全部完成后显示总耗时并停留约 2 秒自动收起，也可点击立即收起；后台脚本版本检查灰显且不阻塞启动；失败步骤以 ✗ 标出，页面出错仍进入原有错误层与重试入口。

### 变更

- 仓库整理为 Android Studio 标准工程结构：Gradle 构建脚本迁移为 Kotlin DSL（`*.gradle.kts`），依赖与插件版本集中到 `gradle/libs.versions.toml`。
- 文档归拢到 `docs/`：架构、构建、签名、模拟器、测试、DPS 归因与设计稿；QA 文档与脚本移入 `docs/qa/`。
- 签名配置改读仓库根目录的 `keystore.properties`（已忽略），并提供 `keystore.properties.example` 示例；签名材料仍为 `keystore/mwi-shell-release.jks`。
- 新增 `.editorconfig` 与 `.gitattributes` 的 Kotlin DSL / Kotlin 脚本规则，统一缩进、换行与行尾空白。
- GitHub 仓库改名为 [lgzzzz/mwi-webview](https://github.com/lgzzzz/mwi-webview)；本地工程目录名与 APK 文件名保持不变。

## [1.2.1] - 2026-12-24

QA 验收：[ADDENDUM-1.2.1](docs/qa/ADDENDUM-1.2.1.md)

### 修复

- 修复 1.2.0 的 MWITools 加载 FAIL：`ScriptStore.loadCode/loadRequires` 改用分块 `substr` 读取，绕过 Android CursorWindow 约 2 MB 的表行上限，不再抛出 `SQLiteBlobTooBigException`。
- 全新数据与 1.1.6→1.2.1 升级两条路径都达到 `boot scripts=6`，MWITools 为 `start` → `ok`（v26.4.25）；QA 结论 PASS（versionCode 13）。

### 验证

- 飞行模式下可用本地 seed 离线写入 6 个脚本，恢复网络后重试成功；seed 幂等，1.1.6→1.2.1 升级保留 sunny 的停用状态与 427 项 `script_values`。
- 版本检查「仅提醒」通过：1002 通知无 action、点击不 reload、同批去重、无更新时取消通知、检查失败不改动已安装脚本。
- 回归通过：长按 guard、暗色、顶部/底部安全区、下拉触发区、8 项菜单、静默通知 / FGS、onNewIntent reload、双 BACK 退出、release 冷启动；JUnit 45 项、Node bootstrap 16 项通过。
- 已知限制：未登录真实游戏 / 真实战斗 DOM；DPS 挂载与归因仅用 jsdom + 合成向量（S1–S15、G1–G6）验证，30 分钟后台定时检查等未实测。

## [1.2.0] - 2026-12-24

QA 验收：[ADDENDUM-1.2.0](docs/qa/ADDENDUM-1.2.0.md)

### 新增

- 6 个脚本与 5 份 `@require` 依赖内置进 APK：首次启动由本地 SQLite 种子直接写入，不再联网下载脚本；升级时覆盖指纹变化的内置脚本，保留启用开关、脚本顺序与 GM 存储等本地数据。
- 新增内置修改版 MWITools 26.4.25：DPS 入口改为战斗标签页的便签卡；去除浮窗标题、语言切换与复制按钮；走势图与 DPS 等模式互斥；空购物车隐藏入口。
- DPS 面板显示总 DPS / 总伤害 / 用时与按 source 汇总的技能分项；为血刃斩 DoT（`dot:/abilities/maim`）与君王剑格挡反击（`parry`）补充保守归因，用 S1–S15、G1–G6 合成向量验证。

### 变更

- 版本检查改为「只提醒」：只请求 metadata 并比较版本，不下载正文或 `@require`、不写脚本、不自动升级；更新通知 1002 无 action，点击不会 reload 页面；同批去重，无更新时取消旧通知，检查失败不改动已安装脚本。

### 已知问题

- QA 结论 FAIL（versionCode 12），已被 1.2.1 取代：内置 MWITools 正文 2,104,117 B 超过 Android CursorWindow 约 2 MB 上限，`SQLiteBlobTooBigException` 使 MWITools 未运行。请安装 1.2.1。

## [1.1.6] - 2026-12-24

QA 验收：[ADDENDUM-1.1.6](docs/qa/ADDENDUM-1.1.6.md)

### 新增

- 主 WebView 非输入区域长按不再选中文本，也不出现选择手柄、复制工具栏或上下文菜单；输入框、`textarea`、`contenteditable` 保留系统选择、复制与粘贴。
- 长按 guard 通过注入 CSS 与 capture 阶段拦截 `selectstart` / `contextmenu` / `dragstart` 实现；仅作用于主 WebView 的文档，不影响 JS prompt / alert / confirm 与 native 对话框。

### 说明

- QA 结论 PASS（versionCode 11）；用注入 `user-select:text` 的加强对照确认 guard 生效，1.1.5 的暗色、导航栏、安全区、下拉触发区与 8 项菜单回归通过。
- 已知限制：模拟器未登录首页本身为 `user-select:none`，未能直接复现原问题；登录后游戏内文本未验证；popup WebView 与 iframe 未处理。

## [1.1.5] - 2026-12-24

QA 验收：[ADDENDUM-1.1.5](docs/qa/ADDENDUM-1.1.5.md)

### 变更

- 应用固定使用暗色主题，不随系统浅色 / 深色变化；移除主题设置入口与主题切换（菜单 8 项，无主题入口）。
- 1.1.4 FAIL 后续处理：不再判断系统主题，恢复系统默认导航栏处理；「浅色系统主题 + 三键导航」图标对比度 1.87:1 记为平台限制，不作为 FAIL。

### 验证

- 下拉触发区完整验收：24–240dp（默认 96dp），仅页面在顶部且手势起点在带内时触发，带外不拦截交互；设置独立持久化。
- 底部安全区与导航栏：系统导航栏始终可见、状态栏隐藏；自动适配在手势模式约 24dp、三键模式约 48dp，手动范围 24–120dp（三键下限 48dp）；顶部安全区支持 0–120dp 与自动 48dp。
- QA 结论 PASS（versionCode 10）；暗色各表面、8 项菜单、脚本弹窗、静默通知 / FGS、双 BACK 与 onNewIntent reload 回归通过。

## [1.1.4] - 2026-12-24

QA 验收：[ADDENDUM-1.1.4](docs/qa/ADDENDUM-1.1.4.md)

### 新增

- 底部安全区与系统导航栏保留：状态栏仍隐藏，导航栏始终可见；页面底边位于导航栏上方。自动值取导航栏高度、底部圆角与挖孔的最大值（手势约 24dp、三键约 48dp），手动可调至 120dp。
- 新增下拉触发区：从游戏页面顶部（顶部安全区下方）起算、全宽，高度 24–240dp（默认 96dp）；仅页面在顶部且手势起点在带内才展开，带外不拦截网页交互。
- 「更多」菜单增至 8 项，新增底部安全区与下拉触发区。

### 已知问题

- QA 结论 FAIL（versionCode 9），已被 1.1.5 取代：浅色系统主题 + 三键导航时，导航栏图标对比度仅 1.87:1（深色系统主题为 10.32:1），底部按键难以辨认。请勿安装。
- 下拉触发区在本轮未及完整验收，1.1.5 补测通过。

## [1.1.3] - 2026-12-24

QA 验收：[ADDENDUM-1.1.3](docs/qa/ADDENDUM-1.1.3.md)

### 新增

- 极简静默保活通知：渠道 `mwi_keepalive_silent`「后台运行」，请求 `IMPORTANCE_MIN`（前台服务运行期间系统以 LOW 呈现），无声音、振动、角标与亮灯，通知无 action；旧「后台保活」渠道删除。
- 顶部安全区：0–120dp 可调，默认自动适配（模拟器推荐 48dp），独立保存并在重启后保持。
- 页面顶部下拉操作区：页面到顶并下拉超过约 72dp 后展开，提供「重新载入 / 脚本管理 / 更多」三枚 56dp 按钮；识别游戏内部滚动容器，未到顶不触发。
- 脚本管理弹窗重做：自定义 Dialog、整行可点切换开关、列表可滚到底、三按钮「重新载入 / 关闭 / 检查版本」等宽等距；开关改动即时保存，重新载入后生效。

### 说明

- QA 结论 PASS（versionCode 8）；1.1.0–1.1.2 的 FAIL 在该版本修复并复验。

## [1.1.2]

QA 记录：[ADDENDUM-1.1.3 的迭代历史](docs/qa/ADDENDUM-1.1.3.md)

### 修复

- 修复未到顶误触（versionCode 7）：`atTop` 探测纳入游戏内部滚动容器（`div.App_app__3vFLV`）、`elementFromPoint` 祖先链与 deep scan，滚动未到顶时下拉不再拦截正常滚动。

### 已知问题

- 脚本管理弹窗三按钮不等宽等距（旧 AlertDialog ButtonBar）；1.1.3 重做弹窗后取代 1.1.2。
- 用户反馈的「开关关不掉 / 最后一项被裁切」在 1.1.2 的模拟器未能复现；1.1.3 仍按反馈做了防御性修复。

## [1.1.1]

QA 记录：[ADDENDUM-1.1.3 的迭代历史](docs/qa/ADDENDUM-1.1.3.md)

### 修复

- 修复 1.1.0 下拉不触发（versionCode 6）：首载 / 重载 `onPageFinished` 后自动上报 atTop，手势改回 `onIntercept` 版本。

### 已知问题

- 页面在内部滚动容器中滚动时 `window.scrollY` 恒为 0，`atTop` 始终为 true，导致未到顶时下拉仍展开并拦截正常滚动；1.1.2 修复并取代 1.1.1。

## [1.1.0]

QA 记录：[ADDENDUM-1.1.3 的迭代历史](docs/qa/ADDENDUM-1.1.3.md)

### 新增

- 新增页面顶部下拉操作区（重新载入 / 脚本管理 / 更多）、0–120dp 顶部安全区与极简静默保活通知。
- 1.1.x 布局去掉 MaterialToolbar 常驻底栏，主界面不再显示 48dp 底部工具栏。

### 已知问题

- QA 发现下拉不触发：`AT_TOP_PROBE_JS` 初始不报（`last` 门控 / 初始 true 没上报）；versionCode 5，已被 1.1.1 取代。

## [1.0.3] - 2026-12-24

QA 验收：[ADDENDUM-1.0.3](docs/qa/ADDENDUM-1.0.3.md)

### 修复

- 修复 1.0.2 顶部 128px 留白：WebView 与加载层从屏幕 y=0 开始，顶部不再有空白带。

### 变更

- 状态栏与导航栏隐藏（沉浸式全屏）；从屏幕上 / 下边缘滑动可临时唤出系统栏，约 4 秒后自动隐藏。
- 底部只有 3 个图标（重新载入 / 脚本管理 / 更多），高 48dp，无顶部标题；「更多」菜单 5 项：检查脚本更新 / 脚本菜单 / 保活状态与电池优化 / 退出游戏 / 关于。
- QA 结论 PASS（versionCode 4）；覆盖安装保留旧数据与脚本（6/6），但未重跑 1.0.0 的后台保活、退出、更新通知等全套验证。

## [1.0.2]

QA 记录：[ADDENDUM-1.0.3（仅作历史参考）](docs/qa/ADDENDUM-1.0.3.md)

### 新增

- 界面改版为底部 3 图标工具栏（重新载入 / 脚本管理 / 更多）与沉浸式全屏；versionCode 3。

### 已知问题

- 页面顶部仍保留 128px 留白（`web_container` [0,128][1080,2274]）；1.0.3 已修复并取代 1.0.2。

## [1.0.1] - 2026-12-24

QA 验收：[ADDENDUM-1.0.1](docs/qa/ADDENDUM-1.0.1.md)

### 变更

- 顶部工具栏移除「银河奶牛放置」标题与「保活运行中 · 建议关闭电池优化」两行文字，只保留 3 个图标（重新载入 / 脚本管理 / 更多）。

### 说明

- QA 结论 PASS（versionCode 2）；覆盖安装保留旧数据与脚本（6/6）；3 个图标的功能仍然可用。
- QA 的 `apk_static_check.mjs` 改为从 `app/build.gradle` 读取版本号（当时的非产品修复；重组后对应 `app/build.gradle.kts`）。

## [1.0.0] - 2026-12-24

QA 验收：[REPORT](docs/qa/REPORT.md)

### 新增

- 首个可用版本（versionCode 1）：Android WebView 壳加载固定游戏 URL，前台服务 + `PARTIAL_WAKE_LOCK` / `WifiLock` 保持页面运行；切到其他应用或息屏后页面保持可见、计时继续且不重载。
- 首次启动从来源下载 6 个油猴脚本与 `@require` 依赖，校验 SHA-256 后写入本地 SQLite；内置 GM 兼容层，默认全部启用，脚本管理支持开关、版本检查与重新载入后生效。
- 版本更新流程：发现新版本时发通知 1002（带「重新载入」action），允许用户点击重载应用新脚本；`onNewIntent` reload、双 BACK 退出、最近任务划掉退出、通知退出等生命周期路径可用。
- 应用操作入口：重载、脚本管理、更多菜单（检查脚本更新 / 脚本菜单 / 保活状态与电池优化 / 退出游戏 / 关于）；Android 13+ 首次启动申请通知权限。

### 说明

- QA 全套报告结论 PASS；自动测试 JUnit 22 项、Node bootstrap 16 项、`source_audit.mjs` 66/66、6 个真实脚本 wrapper 编译 6/6。
- 已知限制：仅 Android 15 / API 35 / WebView 124 模拟器实测；未登录真实游戏账号；30 分钟后台定时检查、旋转 / 分屏、renderer 崩溃恢复、断网首次下载失败路径等未实测。
