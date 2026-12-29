# 1.5.0 验收 addendum — **PASS**（启动日志实时上传与 lgz 托管；debug 构建；版本号 1.5.0 / versionCode 17）

日期：2026-12-29 12:03–12:11 CST · QA：verifier（task-3，模拟器端到端 + 远端实测）· 实现：
app-dev（task-1，客户端）/ server-dev（task-2，服务端与部署）· 证据：
`docs/qa/evidence/startup-log-hosting/`（`SUMMARY.md` 及 `00`–`14`、`run1`–`run3`，仅本机保留、
gitignored）

**结论：PASS，1.5.0 通过启动日志实时上传、远端查看与 `lgz` 服务托管验收。**

在 Android 15 / API 35 模拟器（`emulator-5554`）与远端主机 `lgz`
（`http://101.133.156.172:18080`，用户级 systemd）上实测：冷启动期间日志事件在启动尚未完成时
已到达远端（首次轮询 `completed=false`，共观察到 14 次状态变化），完成后 16 个步骤与启动面板、
logcat 一致；远端服务停机时启动不受影响、无崩溃 / ANR，恢复后完成快照携带完整状态送达；查看页
可用 viewToken 查看并自动刷新；`kill -9` 后约 2 秒被 systemd 拉起，会话数据保留；原更新通道
行为与文件哈希未变。

**边界：** 仅验证 **debug 构建**（工作树无 release 签名材料，未构建 release APK，模拟器原 1.4.1
release 包记录后卸载）与 Android 15 / API 35 模拟器；未重启远端主机验证真实开机自启（依据
`enabled` + `Linger=yes`）；未在真机、其它 Android 版本或移动浏览器验证；未单独动态触发面板
“重新载入”/渲染进程重建来验证 `reload` / `renderer_rebuild` reason（已有单元测试）；明文 HTTP
为既有架构限制。远端 `update.json` 仍为 1.4.1（versionCode 16），本次未发布 1.5.0。

## 构建 / 测试

- `tools/build.sh test` 通过：
  - JUnit **145** 项，0 失败 / 0 错误 / 1 项可选跳过（1.4.1 的 119 项 + 1.5.0 新增 26 项：
    `StartupTraceListenerTest` 7、`StartupLogJsonTest` 9、`StartupLogUploaderTest` 10）。
  - Node bootstrap **19** 项，17 通过 / 0 失败 / 2 项可选跳过。
  - Server Python unittest **39** 项通过（`server/tests`，仅标准库，Python 3.9 兼容）。
  - 证据：`01-tests.txt`、`10-test-counts.txt`。
- `tools/build.sh debug` 通过，生成 `dist/mwi-shell-1.5.0-debug.apk`：
  - **9,033,925 字节**，SHA-256
    `421b6daad9aba47d96ef66a7e56c19e35da35bcf160669ee0a1b1088303e7823`，v2 调试签名
    （Android Debug）；versionCode 17 / versionName 1.5.0。
  - 证据：`03-build-debug.txt`、`04-signatures.txt`。
- 安装：工作树缺少 release 签名材料，模拟器原 1.4.1 为 release 签名（证书 SHA-256
  `a6058156…541a8`），无法覆盖安装；记录后卸载（仅清空专用模拟器数据），安装 1.5.0 debug。
  原包 SHA-256 `b0a5a1c4…21e3`。
  - 证据：`00-baseline.txt`、`02-installed-before.txt`、`05-install-debug.txt`。

## 1. 启动过程中实时上报 — PASS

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

## 2. 远端服务停机时启动不阻塞、恢复后快照到达 — PASS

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

## 3. 查看页与鉴权 — PASS

- 无头 Chrome 159 打开 `http://101.133.156.172:18080/logs/`：输入 viewToken 后显示 2 个会话、
  自动选中最新会话、15 步全部完成、状态“已完成”；页面刷新后令牌与会话自动恢复。
- 令牌仅保存在 `sessionStorage`（键 `mwiStartupLogViewToken`），不出现在 URL、页面文本或
  服务端日志；缺失 / 错误令牌调用 API 返回 401；响应带 CSP、`X-Frame-Options`、
  `Referrer-Policy` 与 `nosniff`。浏览器控制台仅见 `/favicon.ico` 的 404（页面功能不受影响）。
- 证据：`run3-browser-viewer/viewer.png`、`run3-browser-viewer/viewer-result.json`、
  `11-http-headers.txt`。

## 4. systemd 托管与崩溃自动重启 — PASS

- `kill -9` 服务进程前：active，MainPID 98741，`NRestarts=0`；约 2 秒后：active，MainPID
  99497，**`NRestarts=1`**；healthcheck 再次输出 `HEALTH: OK`；重启后 2 个会话数据完整保留。
- `systemctl --user is-enabled` = `enabled`，`loginctl show-user lgz -p Linger` =
  `Linger=yes`。未执行主机重启；开机自启依据单元 enabled + linger 配置。
- 证据：`07-systemd-restart.txt`。

## 5. 原更新通道回归 — PASS

- `GET/HEAD /mwi/update.json` → 200（561 字节，仍为 1.4.1 / versionCode 16）；
  `HEAD /mwi/mwi-shell-1.4.1.apk` → 200；`POST /mwi/update.json` → 405 + `Allow: GET, HEAD`；
  `/mwi/`、未知路径 404；三种目录穿越 403。
- 远端 `update.json` SHA-256
  `da08b3eb689d9207f017b7c262ac34a1427dc666447b475be41e547ad1cb3abc`；APK SHA-256
  `b0a5a1c4bc84d09f20c3da833e3ec5e7f583ddb809a318d47ce5d2034f7521e3`（均未变化）。
- 证据：`08-update-regression.txt`。

## 6. 令牌与权限 — PASS

- 扫描 45 个证据文件、18 个远端运行文件（含 `server.log`、会话 NDJSON、代码与查看页）、
  git 跟踪文件及 journal：ingestToken / viewToken 命中 **0**。
- `server.log` 无 `token=` 或 `Bearer`；查看页令牌未进入 URL；`mwi-log-config.json` 权限
  0600、日志目录 0700。`log.properties` 未被 git 跟踪且已被 `.gitignore` 忽略；其 ingestToken
  按设计编入 APK（只授予受限追加权限）。
- 证据：`09-token-leak-scan.txt`、`14-final-evidence-scan.txt`。

## 未覆盖 / 限制

- 未重启远端主机；用户级 systemd 的开机自启仅依据 `enabled`、`WantedBy=default.target` 与
  `Linger=yes` 配置判定，未做真实 reboot 验证。
- 未构建或验证 1.5.0 release APK（工作树缺少签名材料）；端到端使用 debug APK；未验证
  release 覆盖安装路径。1.5.0 未发布到远程 `update.json`。
- 未在真机、其它 Android 版本或移动浏览器上验证；浏览器仅为无头 Chrome 桌面视口。
- 未单独动态触发“重新载入”或渲染进程重建来验证 `reload` / `renderer_rebuild` reason（仅冷启动
  与停机恢复经过动态验证；各 reason 的映射由 `StartupLogUploader` / `MainActivity` 单元测试和
  静态审查覆盖）。
- 明文 HTTP 为既有架构限制；本次未新开端口、未改防火墙 / 安全组、未修改 `update.json`。

## 证据索引

完整清单见 `docs/qa/evidence/startup-log-hosting/SUMMARY.md`。关键文件：

- 测试与构建：`01-tests.txt`、`03-build-debug.txt`、`10-test-counts.txt`
- 实时启动上报：`run1-cold-start/`、`12-panel-vs-server.txt`
- 服务停机与恢复：`run2-server-down-then-up/`
- 查看页：`run3-browser-viewer/viewer.png`、`viewer-result.json`
- 托管与更新回归：`07-systemd-restart.txt`、`08-update-regression.txt`
- 令牌扫描：`09-token-leak-scan.txt`、`14-final-evidence-scan.txt`
