# 1.5.0 验收 addendum — **PASS**（启动日志实时上传与 lgz 托管；合并后回归 + 合并前完整验收；debug 构建；版本号 1.5.0 / versionCode 17）

日期：2026-12-29（合并前完整验收 12:03–12:11 CST；合并后回归 13:46–13:50 CST）· QA：模拟器端到端 + 远端实测 · 实现：app-dev（task-1，客户端）/ server-dev（task-2，服务端与部署）· 证据：合并后 `docs/qa/evidence/startup-log-hosting-merge/`（35 个文件）、合并前 `docs/qa/evidence/startup-log-hosting/`（45 个文件），均仅本机保留、gitignored

**结论：PASS，1.5.0 通过合并后启动日志回归与合并前完整验收。**

最终 debug 构建（main 启动优化已合入）在 Android 15 / API 35 模拟器与远端主机 `lgz`
（`http://101.133.156.172:18080`，用户级 systemd）上回归：13:47:26 冷启动，13:47:27.020 首次看到
进行中会话（`completed=false`、`seq=2`）；9 个未完成状态（`seq 2→15`）后于 13:47:34.231 首次
完成（`seq=17`、`kind=complete`、`totalMs=7181`、16 步），此时 `page.resources` 与
`bg.version_check` 仍为后台 RUNNING，logcat `[startup] complete total=7.18 s steps=16`。完成后
同一会话继续补发 `seq=18`（`bg.version_check=DONE`）与 `seq=19`（`page.resources=DONE`，
`totalMs` 保持 7181，late background 47.50 s），最终 `eventCount=19`、16 步全部 DONE；无
FATAL / ANR、crash buffer 0 字节。查看页 / API 401/200 与无头 Chrome、远端 healthcheck 正常；
35 个证据文件、19 个远端文件及 git / journal 的令牌扫描 0 命中。

合并前完整验收（历史，使用合并前 debug 包 9,033,925 字节 / SHA-256
`421b6daad9aba47d96ef66a7e56c19e35da35bcf160669ee0a1b1088303e7823`）覆盖实时上报、远端停机
不阻塞、查看页、systemd 自动重启与原更新通道回归；其中停机、systemd 自动重启与原更新通道
完整回归未在合并后重测（查看页 / API 已在合并后回归中重新验证）。

**边界：** 1.5.0 仅验证 **debug 构建**（工作树无 release 签名材料，未构建 release APK，
Android 15 / API 35 模拟器）；未在真机、其它 Android 版本或移动浏览器验证。合并后回归未重测
远端停机 / 恢复、systemd `kill -9` 自动重启、`reload` / `renderer_rebuild` reason 与主机重启；
其中停机、自动重启与更新通道完整回归仅由合并前完整验收覆盖（查看页 / API 已在合并后重新
验证），`reload` / `renderer_rebuild` 仅有单元测试覆盖。明文 HTTP 为既有架构限制。远端
`update.json` 仍为 1.4.1（versionCode 16），1.5.0 未发布。

## 构建 / 测试（最终构建）

以下证据文件均位于 `docs/qa/evidence/startup-log-hosting-merge/`：

- `tools/build.sh test` 通过：
  - JUnit **157** 项，0 失败 / 0 错误 / 1 项可选跳过（1.4.1 的 119 项 + 主分支启动边界/并行
    版本检查 9 项 + 1.5.0 上传测试 26 项 + 合并整合新增 `resetStep` 监听测试 3 项；
    `StartupTraceTest` 21、`StartupTraceListenerTest` 10、`MetaUpdateCheckerTest` 16、
    `StartupLogJsonTest` 9、`StartupLogUploaderTest` 10）。
  - Node bootstrap **19** 项，17 通过 / 0 失败 / 2 项可选跳过。
  - Server Python unittest **39** 项通过（`server/tests`，仅标准库，Python 3.9 兼容）。
  - 证据：`01-tests.txt`、`02-test-counts.txt`。
- `tools/build.sh debug` 通过，生成最终 `dist/mwi-shell-1.5.0-debug.apk`：
  - **10,079,021 字节**，SHA-256
    `a15247b70d4ef56d3aecd818f2cda9718cfa32f59804a1a4758ee893a849fb2f`，v2 调试签名
    （证书 SHA-256 `4ce3e7545d46b0bf945c24d050b52958b89f30017d0445e1016bbdcb13885d38`）；
    versionCode 17 / versionName 1.5.0。
  - 证据：`03-build-debug.txt`、`04-apk-metadata.txt`。
- 安装：模拟器原有合并前 1.5.0 debug 包（签名一致），`adb install -r` 覆盖安装成功并保留数据
  （`firstInstallTime` 保留）；安装后 APK 与本地最终包哈希一致。
  证据：`05-install-merged-debug.txt`。

## 合并后回归（main 启动优化已合入）— PASS

以下证据文件均位于 `docs/qa/evidence/startup-log-hosting-merge/`。测试开始前主分支的
DOM-ready 完成边界、15 秒兜底、二次导航 `resetStep`、后台 `page.resources` 与错峰版本检查已
合入工作树。

### 1. 冷启动实时上报 — PASS

- 13:47:26 CST 冷启动，`LaunchState: COLD`，TotalTime **2609 ms**。
- 会话 `90d830fd-6921-41d5-98e1-5f6ac9bd12ec`，reason=`cold_start`，App 1.5.0（17），
  Google `sdk_gphone64_arm64` / Android 15 / API 35。
- 轮询在 **13:47:27.020** 首次看到该会话：`completed=false`、`seq=2`，随后在启动过程中持续
  观察到 9 个未完成状态（`seq 2→15`，`page.resources` 由 PENDING 到 RUNNING）。
- 证据：`run1-merged-cold-start/poll-summary.txt`、`poll-events.jsonl`、`06-trace-comparison.txt`。

### 2. 完成边界与 late `page.resources` 后台快照 — PASS

- **首次完成**：13:47:34.231，`seq=17`，`kind=complete`，`completed=true`，`totalMs` **7181**，
  16 步；此时 `page.resources=RUNNING (background=true)`、`bg.version_check=RUNNING
  (background=true)`。logcat：`[startup] complete total=7.18 s steps=16`（13:47:33.597）。
- 启动面板截图 5 秒时显示“启动完成 · 7.18 s”，后台的“游戏页面加载（后台·不阻塞）”和
  “后台检查脚本版本（后台·不阻塞）”仍为进行中；7 秒时已显示游戏页面、面板收起。
- **完成后更新 1**：13:47:40.867，`seq=18`，`kind=snapshot`，`bg.version_check=DONE`，
  `page.resources` 仍 RUNNING，`totalMs` 仍为 7181；logcat
  `bg.version_check done ... elapsed=6635 ms`。
- **完成后更新 2（late `page.resources`）**：13:48:18.677，`seq=19`，`kind=snapshot`，
  `page.resources=DONE`、`bg.version_check=DONE`，仍为同一会话，`totalMs` 仍冻结在 7181；
  logcat `done page.resources elapsed=47.50 s (late, background)`（13:48:16.576）。最终
  `eventCount=19`、`lastSeq=19`、16 步全部完成。
- 证据：`run1-merged-cold-start/poll-summary.txt`、`poll-events.jsonl`、`logcat-startup.txt`、
  `screen-05s.png`、`screen-07s.png`、`08-server-access-excerpt.txt`。

### 3. 查看页 / API — PASS

- `GET /logs/` 200（2803 字节，含 CSP / X-Frame-Options / Referrer-Policy / nosniff）；未带
  令牌或错误令牌访问 `/logs/api/sessions` 均为 401；带 viewToken 列表 200（3 个会话，最新为
  合并后会话）与详情 200。
- 最新详情：`completed=true`、`totalMs=7181`、16 步、`page.resources=DONE/bg=true`、
  `bg.version_check=DONE`、`eventCount=19`。
- 无头 Chrome 159：输入 viewToken 后加载 3 个会话、自动选中合并后会话、显示总耗时 7.18 s 与
  16 步；刷新后令牌 / 会话自动恢复；令牌只在 `sessionStorage`，不在 URL / 页面文本；控制台
  404 仅为 `/favicon.ico`。
- 证据：`run2-viewer-and-api/api-check.txt`、`viewer.png`、`viewer-result.json`、
  `09-service-health.txt`。

### 4. 稳定性与令牌 — PASS

- 无 FATAL EXCEPTION / ANR / Force finishing；crash buffer 0 字节；进程存活（pid 3088）。
- 令牌扫描：最终 **35** 个证据文件、**19** 个远端运行文件、git 跟踪文件、journal 中
  ingest/view token 命中 **0**；`server.log` 无 `token=` / `Bearer`；配置权限 0600、日志目录
  0700。
- 远端 `healthcheck.sh` 全部通过（systemd active、enabled、Linger=yes、原更新通道、日志路由与
  权限）。
- 证据：`07-token-leak-scan.txt`、`09-service-health.txt`。

## 合并前完整验收（历史，使用合并前 debug 包）— PASS

> 以下第 1–6 节是 2026-12-29 12:03–12:11 CST 使用**合并前 debug 包**（9,033,925 字节，
> SHA-256 `421b6daad9aba47d96ef66a7e56c19e35da35bcf160669ee0a1b1088303e7823`，v2 调试签名）
> 的完整验收，共 45 个证据文件，位于 `docs/qa/evidence/startup-log-hosting/`；该包已被最终
> 10,079,021 字节 / SHA-256 `a15247b7…9fb2f` 的 debug 包取代。模拟器原 1.4.1 release 包
> （证书 SHA-256 `a6058156…541a8`，旧包 `b0a5a1c4…21e3`）记录后卸载，安装的是该合并前 debug
> 包。以下停机 / 恢复、systemd 自动重启与原更新通道完整回归均未在合并后重新执行（查看页 /
> API 在合并后回归中重新验证，见上一节）。以下证据文件均位于
> `docs/qa/evidence/startup-log-hosting/`。

### 1. 启动过程中实时上报（合并前） — PASS

- 冷启动时间：2026-12-29 12:04:56 CST（`LaunchState: COLD`，TotalTime 1971 ms）。
- 会话 `ff0f03db-5988-4362-abb0-3ea21e268629`，reason=`cold_start`，App 1.5.0（17），
  Google `sdk_gphone64_arm64` / Android 15 / API 35。
- 轮询在 **12:04:57** 首次看到该会话时 `completed=false`、`seq=2`；启动过程中共观察到 14 个
  状态变化（含多次 `completed=false`）；最终 12:06:23 `completed=true`、`seq=22`、
  `kind=complete`。
- 最终 trace 含 16 个步骤并全部完成，总耗时 86,383 ms；logcat
  `[startup] complete total=86.38 s steps=16` 与启动面板步骤一致（含后台
  `bg.version_check`）。
- 证据：`run1-cold-start/poll-summary.txt`、`run1-cold-start/poll-events.jsonl`、
  `run1-cold-start/logcat-startup.txt`、`run1-cold-start/screen-11s.png`、
  `12-panel-vs-server.txt`。

### 2. 远端服务停机时启动不阻塞、恢复后快照到达（合并前） — PASS

- 12:07:01 显式停止 `mwi-update.service`（`inactive`，18080 无监听）；12:07:03 冷启动 App。
- 冷启动 `LaunchState: COLD`、TotalTime **1902 ms**；5 秒时面板正常推进；无 FATAL / ANR，
  crash buffer 为 0 字节。证据：`run2-server-down-then-up/`、`02-launch-while-down.txt`。
- 12:07:12 恢复服务，healthcheck 全部通过，App 未重启。上传器在停机期间 5 次重试失败（logcat
  `MwiStartupLog ... failed after 5 attempts`）；12:08:28 启动完成时将自包含的最终快照送达
  并记为 complete：会话 `de3ba1f7-c8fc-4691-b087-82470fedb56d`，`seq 6`（`kind=session`，
  `completed=false`）→ `seq 7`（`kind=complete`，`completed=true`），15 步、83,277 ms；
  logcat `[startup] complete total=83.28 s steps=15`。
- 说明：停机超过客户端重试窗口后，停机期间的中间快照不会补传；服务恢复后的下一次快照（本次为
  完成快照）携带完整最新状态。符合设计（有界重试、无磁盘离线补传）。证据：
  `run2-server-down-then-up/02-launch-while-down.txt`、`03-start-service.txt`、
  `run2-server-down-then-up/poll-summary.txt`。

### 3. 查看页与鉴权（合并前） — PASS

- 无头 Chrome 159 打开 `http://101.133.156.172:18080/logs/`：输入 viewToken 后显示 2 个会话、
  自动选中最新会话、15 步全部完成、状态“已完成”；页面刷新后令牌与会话自动恢复。
- 令牌仅保存在 `sessionStorage`（键 `mwiStartupLogViewToken`），不出现在 URL、页面文本或
  服务端日志；缺失 / 错误令牌调用 API 返回 401；响应带 CSP、`X-Frame-Options`、
  `Referrer-Policy` 与 `nosniff`。浏览器控制台仅见 `/favicon.ico` 的 404（页面功能不受影响）。
- 证据：`run3-browser-viewer/viewer.png`、`run3-browser-viewer/viewer-result.json`、
  `11-http-headers.txt`。

### 4. systemd 托管与崩溃自动重启（合并前） — PASS

- `kill -9` 服务进程前：active，MainPID 98741，`NRestarts=0`；约 2 秒后：active，MainPID
  99497，**`NRestarts=1`**；healthcheck 再次输出 `HEALTH: OK`；重启后 2 个会话数据完整保留。
- `systemctl --user is-enabled` = `enabled`，`loginctl show-user lgz -p Linger` =
  `Linger=yes`。未执行主机重启；开机自启依据单元 enabled + linger 配置。
- 证据：`07-systemd-restart.txt`。

### 5. 原更新通道回归（合并前） — PASS

- `GET/HEAD /mwi/update.json` → 200（561 字节，仍为 1.4.1 / versionCode 16）；
  `HEAD /mwi/mwi-shell-1.4.1.apk` → 200；`POST /mwi/update.json` → 405 + `Allow: GET, HEAD`；
  `/mwi/`、未知路径 404；三种目录穿越 403。
- 远端 `update.json` SHA-256
  `da08b3eb689d9207f017b7c262ac34a1427dc666447b475be41e547ad1cb3abc`；APK SHA-256
  `b0a5a1c4bc84d09f20c3da833e3ec5e7f583ddb809a318d47ce5d2034f7521e3`（均未变化）。
- 证据：`08-update-regression.txt`。

### 6. 令牌与权限（合并前） — PASS

- 扫描 45 个证据文件、18 个远端运行文件（含 `server.log`、会话 NDJSON、代码与查看页）、
  git 跟踪文件及 journal：ingestToken / viewToken 命中 **0**。
- `server.log` 无 `token=` 或 `Bearer`；查看页令牌未进入 URL；`mwi-log-config.json` 权限
  0600、日志目录 0700。`log.properties` 未被 git 跟踪且已被 `.gitignore` 忽略；其 ingestToken
  按设计编入 APK（只授予受限追加权限）。
- 证据：`09-token-leak-scan.txt`、`14-final-evidence-scan.txt`。

## 未覆盖 / 限制

- 未重启远端主机验证真实开机自启；用户级 systemd 的开机自启仅依据 `enabled`、
  `WantedBy=default.target` 与 `Linger=yes` 配置判定，未做真实 reboot 验证。
- 未构建或验证 1.5.0 release APK（工作树缺少签名材料）；端到端使用 debug APK；未验证
  release 覆盖安装路径。1.5.0 未发布到远程 `update.json`。
- 未在真机、其它 Android 版本或移动浏览器上验证；浏览器仅为无头 Chrome 桌面视口。
- 合并后最终回归未重测远端停机 / 恢复、systemd `kill -9` 自动重启、`reload` /
  `renderer_rebuild` reason 与主机重启；这些场景中的停机、自动重启与更新通道完整回归仅由
  合并前完整验收覆盖。`reload` / `renderer_rebuild` 在两个轮次均未动态触发，仅有单元测试与
  静态审查覆盖。
- 合并前完整验收使用合并前 debug 包与当时的代码；最终回归使用合并后 debug 包（10,079,021
  字节）。两者不可混用为同一构建的验证结果。
- 明文 HTTP 为既有架构限制；本次未新开端口、未改防火墙 / 安全组、未修改 `update.json`。

## 证据索引

- 合并后最终回归（35 个文件）：`docs/qa/evidence/startup-log-hosting-merge/`
  - 汇总：`SUMMARY.md`
  - 测试与构建：`01-tests.txt`、`02-test-counts.txt`、`03-build-debug.txt`、
    `04-apk-metadata.txt`、`05-install-merged-debug.txt`
  - 实时启动与后台补发：`06-trace-comparison.txt`、`run1-merged-cold-start/`、
    `08-server-access-excerpt.txt`
  - 查看页与服务：`run2-viewer-and-api/`、`09-service-health.txt`
  - 令牌扫描：`07-token-leak-scan.txt`
- 合并前完整验收（45 个文件，历史）：`docs/qa/evidence/startup-log-hosting/`
  - 汇总：`SUMMARY.md`
  - 测试与构建：`01-tests.txt`、`03-build-debug.txt`、`10-test-counts.txt`
  - 实时启动上报：`run1-cold-start/`、`12-panel-vs-server.txt`
  - 服务停机与恢复：`run2-server-down-then-up/`
  - 查看页：`run3-browser-viewer/viewer.png`、`viewer-result.json`
  - 托管与更新回归：`07-systemd-restart.txt`、`08-update-regression.txt`
  - 令牌扫描：`09-token-leak-scan.txt`、`14-final-evidence-scan.txt`
