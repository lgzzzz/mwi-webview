# lgz 更新与启动日志服务

远程主机 `lgz`（公网 `101.133.156.172`，用户 `lgz`，无 root 依赖）上的应用更新分发与启动日志托管目录。服务监听 `0.0.0.0:18080`，由 **用户级 systemd** 托管，崩溃自动重启，开启 linger 后随主机启动，不依赖 nginx/docker/数据库。

| 项目 | 值 |
| --- | --- |
| 监听 | `0.0.0.0:18080` |
| 更新基础 URL | `http://101.133.156.172:18080/mwi/` |
| 查看页 | `http://101.133.156.172:18080/logs/` |
| 服务端目录 | `/home/lgz/mwi-update/` |
| systemd 单元 | `~/.config/systemd/user/mwi-update.service` |
| 更新文件目录 | `/home/lgz/mwi-update/mwi/`（唯一对外静态目录） |
| 日志数据目录 | `/home/lgz/mwi-update/logs/sessions/`（0700，不对外静态提供） |
| 令牌配置 | `/home/lgz/mwi-update/mwi-log-config.json`（0600） |
| 访问/错误日志 | `/home/lgz/mwi-update/server.log`（systemd 追加） |

> 公网访问需要阿里云安全组放行入方向 TCP 18080；沿用现有端口，不需要新增放行规则。

## 文件

```
server/                       # 仓库中的源文件（deploy.sh 与 tests/ 只留在仓库）
├── mwi_http.py               # 更新白名单静态服务 + 日志 API + 查看页路由
├── log_store.py              # schema 校验、NDJSON 存储、去重、限额、令牌、限流
├── mint_config.py            # 首次生成 0600 随机令牌配置（不打印令牌）
├── viewer/                   # 查看页（index.html / app.js / style.css）
├── mwi-update.service        # 用户级 systemd 单元
├── ctl.sh / start.sh / stop.sh / restart.sh / healthcheck.sh
├── deploy.sh                 # 从本仓库幂等部署到 lgz（不复制到远端）
├── README.md
└── tests/                    # unittest（仅标准库，Python 3.9+；不复制到远端）
```

远端运行时还会保留：

```
/home/lgz/mwi-update/
├── mwi/                      # update.json 与 mwi-shell-*.apk（部署不会覆盖）
├── logs/sessions/*.ndjson    # 启动日志事件（每个会话一个文件）
├── mwi-log-config.json       # ingestToken / viewToken（0600）
├── server.log                # 访问日志 + 启动/错误日志（持久保留）
└── ...                       # 上述源文件副本
```

## systemd 托管与自动重启

`mwi-update.service` 是唯一的进程管理者，不再使用 pidfile，不要再手工后台启动 `mwi_http.py`。

- `Restart=always`、`RestartSec=2`、`StartLimitIntervalSec=0`：进程退出/被杀后约 2 秒内自动拉起；即使反复启动失败也不会进入 failed 停止重试。
- `WantedBy=default.target` + `loginctl enable-linger lgz`：无需登录，用户级 systemd 在开机时启动该单元；SSH 退出后继续运行。
- 标准输出/错误追加到 `server.log`；systemd 的启停/重启记录在 `journalctl --user -u mwi-update`。
- 安装、启用、重启、崩溃自启均不需要 root/sudo。

运维命令（本地执行）：

```bash
ssh lgz '/home/lgz/mwi-update/ctl.sh status'
ssh lgz '/home/lgz/mwi-update/restart.sh'
ssh lgz '/home/lgz/mwi-update/stop.sh'       # 显式停止不会被自动拉起
ssh lgz '/home/lgz/mwi-update/start.sh'
ssh lgz '/home/lgz/mwi-update/healthcheck.sh'

# 最近访问/错误日志与 systemd 重启记录
ssh lgz 'tail -n 50 /home/lgz/mwi-update/server.log'
ssh lgz 'journalctl --user -u mwi-update -n 50 --no-pager'
```

`ctl.sh` 会自动补全 `XDG_RUNTIME_DIR` / `DBUS_SESSION_BUS_ADDRESS`，可直接在非交互 SSH 中执行。`healthcheck.sh` 检查：systemd active、unit enabled、`Linger=yes`、监听 18080、原更新接口契约、`/logs/` 可访问、未认证日志 API 返回 401、带 view token 列表返回 200、配置与数据目录权限。全部通过输出 `HEALTH: OK`。

### 部署与迁移

```bash
bash server/deploy.sh            # 目标默认 ssh 别名 lgz
```

脚本是幂等的：

1. 若当前仍是旧的手工 `mwi_http.py` 进程（pidfile + `nohup`），先通过旧 `ctl.sh`/精确匹配 cmdline 停止，确认 18080 已释放；若是未知进程占用端口则中止，不杀未知进程。若服务已在 systemd 下运行则保持在线，复制完成后重启。
2. 复制服务文件，**不触碰** `mwi/`、`server.log`、`logs/` 和已有令牌配置。
3. 仅在缺失时调用 `mint_config.py` 生成 `mwi-log-config.json`（0600）；建立 `logs/sessions/`（0700）；安装单元到 `~/.config/systemd/user/`，开启 linger，`daemon-reload`、`enable`，启动或重启单元。
4. 等待 18080 就绪，并在远端运行 `healthcheck.sh`。

## 令牌获取与 App 配置

两个令牌只在首次部署时生成，权限 0600。**不要提交到仓库、写进网址或发到聊天里**。

```bash
# 查看页令牌（浏览器中手动输入，不入 APK）
ssh lgz 'python3 -c "import json;print(json.load(open(\"/home/lgz/mwi-update/mwi-log-config.json\"))[\"viewToken\"])"'

# 上报令牌：写入本机仓库根 log.properties（已被 .gitignore 忽略，权限 600）
umask 077
printf 'uploadUrl=http://101.133.156.172:18080/logs/api/sessions\nuploadToken=%s\n' \
  "$(ssh lgz 'python3 -c "import json;print(json.load(open(\"/home/lgz/mwi-update/mwi-log-config.json\"))[\"ingestToken\"])"')" \
  > log.properties
```

`log.properties` 示例见仓库根 `log.properties.example`。`app/build.gradle.kts` 在构建时读取并写入 `BuildConfig.STARTUP_LOG_UPLOAD_URL` / `STARTUP_LOG_UPLOAD_TOKEN`；文件缺失或值为空/`CHANGE_ME` 时，App 关闭上报（仅 logcat 提示一次），不影响启动。修改 `log.properties` 后需要重新构建并安装 APK。更换令牌时：替换远端 `mwi-log-config.json`、`restart.sh`，同时更新 `log.properties` 并重装 App。

浏览器打开 `http://101.133.156.172:18080/logs/`，输入 view token 即可查看；令牌只保存在当前标签页的 `sessionStorage`，不写入 URL/服务端日志。

## HTTP 契约

### 更新通道（行为保持不变）

- `GET/HEAD /mwi/update.json` → `application/json; charset=utf-8`
- `GET/HEAD /mwi/<name>.apk`，`<name>` 匹配 `[A-Za-z0-9][A-Za-z0-9._-]*` → `application/vnd.android.package-archive`
- 仅白名单路径；`/mwi/` 及其它路径 404，目录穿越/编码斜杠 403，非 GET/HEAD（含 `POST /mwi/update.json`）405 且 `Allow: GET, HEAD`；不列目录、不跟随符号链接。
- 日志目录在 `/mwi/` 之外，静态更新通道无法读取。

### 启动日志接口

鉴权统一使用 `Authorization: Bearer <token>`；缺失/错误/用错令牌均为 `401`。日志 API 的响应均为 JSON（UTF-8，`Cache-Control: no-store`）。

| 方法 | 路径 | 令牌 | 说明 |
| --- | --- | --- | --- |
| `POST` | `/logs/api/sessions/<uuid>/events` | `ingestToken` | 追加一条启动快照事件 |
| `GET` | `/logs/api/sessions` | `viewToken` | 会话摘要列表（按最近接收时间倒序） |
| `GET` | `/logs/api/sessions/<uuid>` | `viewToken` | 会话摘要 + 最新快照 |
| `GET` | `/logs/`、`/logs/app.js`、`/logs/style.css` | 无 | 静态查看页；`GET /logs` 302 到 `/logs/` |

`POST` 成功新建事件返回 `202`，重复/旧 `seq` 返回 `200`（`duplicate:true`，不重复落盘）：

```json
{"ok": true, "duplicate": false, "seq": 12}
```

错误响应形如 `{"ok":false,"error":"invalid_payload","message":"..."}`：

- `400` 非法 JSON / 字段校验失败 / 路径与 `sessionId` 不一致 / `Content-Length` 非法
- `401` 令牌缺失或无效
- `404` 未知会话或非法路径
- `405` 方法不允许（带 `Allow`）
- `409` 单会话达到 200 条事件上限
- `411` 缺少 `Content-Length` 或使用 `Transfer-Encoding`
- `413` 请求体超过 64 KiB
- `415` `Content-Type` 不是 `application/json`
- `429` 单 IP 上报频率超限（默认 240 次/分钟、突发 60，带 `Retry-After: 10`）
- `500` 存储写入失败；`503` 令牌配置/日志存储不可用；`507` 全局存储配额（清理旧会话后仍放不下）

`POST` 必须带固定长度 `Content-Length`（不支持 chunked）。请求体 ≤ 64 KiB。

#### 事件 schema

每个请求自包含完整会话元数据与当前快照，客户端丢失前一条事件时后续事件仍可还原状态。字段必须**恰好**为下列内容（拒绝未知字段、重复 JSON 键、`NaN`/`Infinity`、用 bool/float 冒充整数、控制字符、非法 Unicode 代理项）：

```json
{
  "schemaVersion": 1,
  "sessionId": "0f4b1a8c-2d3e-4f5a-8b6c-7d8e9f0a1b2c",
  "seq": 1,
  "kind": "session",
  "sentAtEpochMs": 1767000000000,
  "reason": "cold_start",
  "app": {"versionName": "1.5.0", "versionCode": 17},
  "device": {
    "manufacturer": "Google",
    "model": "sdk_gphone64_x86_64",
    "androidRelease": "15",
    "sdkInt": 35
  },
  "trace": {
    "startedAtEpochMs": 1767000000000,
    "startedAtMs": 12345,
    "finishedAtMs": 0,
    "completed": false,
    "totalMs": 1000,
    "steps": [
      {
        "id": "app.init",
        "label": "应用初始化",
        "background": false,
        "status": "DONE",
        "startedAtMs": 12345,
        "endedAtMs": 12360,
        "detail": "主题 / 配置 / 通知渠道"
      }
    ]
  }
}
```

- `sessionId`：小写 UUID v4，必须与路径一致。
- `seq`：正整数（1..2147483647），每会话递增；允许跳号（客户端合并快照时会跳号）；≤ 已存最大值的请求视为重复。
- `kind`：`session`（首个事件）、`snapshot`（运行中/完成后补充更新）、`complete`（首次完成）。
- `reason`：`cold_start`、`activity_recreated`、`reload`、`renderer_rebuild`、`restart`。
- `trace.steps[].status`：`PENDING`、`RUNNING`、`DONE`、`FAILED`、`SKIPPED`；`background=true` 表示后台步骤（不阻塞启动）。
- 限制：`steps` ≤ 64；step `id` ≤ 64（`[A-Za-z0-9_.:-]`）、`label` ≤ 160、`detail` ≤ 256（可为空）；设备/版本字段 ≤ 64；时间戳为毫秒整数；`totalMs`/`startedAtMs`/`endedAtMs` ≤ 10^12。
- 日志只包含启动步骤、失败详情、App 版本与设备型号/Android 版本；**不包含**游戏 URL/角色 ID、账号、页面内容、Android ID 或 logcat。

#### 查看 API 响应

`GET /logs/api/sessions`：

```json
{
  "ok": true,
  "serverNowEpochMs": 1767000001234,
  "sessions": [
    {
      "sessionId": "0f4b1a8c-2d3e-4f5a-8b6c-7d8e9f0a1b2c",
      "reason": "cold_start",
      "app": {"versionName": "1.5.0", "versionCode": 17},
      "device": {"manufacturer": "Google", "model": "...", "androidRelease": "15", "sdkInt": 35},
      "startedAtEpochMs": 1767000000000,
      "startedAtMs": 12345,
      "lastSentAtEpochMs": 1767000000100,
      "lastReceivedAtEpochMs": 1767000000105,
      "lastSeq": 12,
      "eventCount": 12,
      "kind": "snapshot",
      "completed": true,
      "totalMs": 1000,
      "stepCount": 12,
      "failedStepCount": 0,
      "runningStepCount": 0
    }
  ]
}
```

`GET /logs/api/sessions/<uuid>` 返回 `{"ok":true,"session":{...摘要...},"latest":{"receivedAtEpochMs":...,"event":{...完整事件...}},"serverNowEpochMs":...}`。查看页以 `lastReceivedAtEpochMs` 与服务器时间判断“进行中/未完成”（超过 90 秒无更新显示未完成），`trace.completed=true` 显示已完成。

`/logs` 查看页不返回任何日志数据（公开静态资源）；数据 API 必须带 view token。页面用 `textContent` 构建 DOM，不使用 `innerHTML`，并带 `Content-Security-Policy`（仅 self）、`X-Frame-Options: DENY`、`Referrer-Policy: no-referrer`、`nosniff`。

## 存储、配额与清理

- 每个会话一个 `/home/lgz/mwi-update/logs/sessions/<uuid>.ndjson`，目录 0700、文件 0600；每行是 `{"receivedAtEpochMs": <服务端接收时间>, "event": <校验后事件>}`，逐条写入并 `fsync`，新文件创建后 `fsync` 目录。
- 启动时加载所有合法会话；崩溃留下的半截尾行会被截断丢弃并记录 `WARN log-store truncated ...`，空/损坏文件被移除。损坏不会影响后续追加。
- 默认配额：单会话 200 条事件；最多 200 个会话；所有会话合计 64 MiB；保留 14 天。初始加载、每次追加时按最后接收时间清理过期/超限的最旧会话；当前正在追加的会话不会被自己清理。
- 单 IP 限流：240 次/分钟、突发 60，内存令牌桶有上限。
- 会话 `seq` 去重和容量判断在进程内加锁完成；服务重启后从磁盘恢复 `lastSeq`。重复请求不落盘。
- 日志不自动轮转；`server.log` 只追加记录 `ACCESS`/`START`/`STOP`/`SIGNAL`/`ERROR`/`LOG`，不记录请求体、Authorization 或令牌；`/logs` 路径的查询串不会进入访问日志。清理低峰期可 `: > server.log`（服务以追加方式打开）。

## 安全边界与已知限制

- 仍是明文 HTTP（沿用现有 IP + 端口，无域名/证书）。令牌用于阻止未授权访问，但**不能防止链路窃听**；不要在日志中写入凭据。
- 两个令牌随机生成、常量时间比较、权限 0600；view token 只用于浏览器/API，不下发到 App；ingest token 会编进 APK，可能被逆向提取，但只具备受限追加能力（鉴权、限流、配额、schema 校验）。
- 更新通道只读且与日志存储物理隔离；日志目录不在静态白名单内。
- 没有跨站脚本注入面：查看页只用 `textContent`；CSP 禁止内联脚本。API 需要 Authorization，浏览器页面没有日志数据。
- 无 TLS 终止、无访问审计后台、无删除/搜索/导出 UI；会话超过配额后只能等待过期或被新会话挤出。
- 查看页每 2 秒轮询；App 端实时上报失败重试与合并策略见仓库 `docs/ARCHITECTURE.md`。

## 测试与故障排查

本地运行服务端测试（仅标准库，兼容 Python 3.9 与远端 3.14）：

```bash
python3 -m unittest discover -s server/tests -p 'test_*.py'
```

`tools/build.sh test` 在运行 Android/Node 测试后也会运行上述测试（无 `python3` 时跳过）。

故障排查：

1. `healthcheck.sh` 报 `systemd FAIL`：`journalctl --user -u mwi-update -n 80 --no-pager` 查看绑定失败/配置错误；确认 18080 未被未知进程占用。
2. `log-config FAIL` 或接口 503：检查 `mwi-log-config.json` 是否存在且为合法 JSON、权限 600；可重新运行 `deploy.sh`（不会覆盖已有配置）。
3. App 上报 401：`log.properties` 的 `uploadToken` 与远端 `ingestToken` 不一致或未重新构建 APK。
4. App 收到 409：该次启动事件超过 200 条，后续事件不再发送；正常启动远低于该值。
5. 429：同 IP 上报过频；正常情况下启动期间每秒数条，远低于限流。
6. 查看页 401：重新输入当前 `viewToken`；“更换令牌”按钮只清当前标签页。
7. 崩溃自动重启验证：
   ```bash
   ssh lgz 'systemctl --user show -p MainPID --value mwi-update.service'
   ssh lgz 'kill -9 "$(systemctl --user show -p MainPID --value mwi-update.service)"'
   sleep 4
   ssh lgz '/home/lgz/mwi-update/healthcheck.sh'
   ```
   `systemctl --user show -p NRestarts --value mwi-update.service` 应递增，PID 应变化。

主机重启未在部署脚本中验证（避免重启生产主机）；开机自启依赖 `Linger=yes`、`is-enabled` 与 `WantedBy=default.target`，由 `healthcheck.sh` 检查。
