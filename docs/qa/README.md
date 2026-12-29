# QA 文档与本地证据

本目录（`docs/qa/`）保存各版本的 QA 验收计划与辅助脚本，随仓库保留；各版本 QA 验收记录已合并到
`docs/releases/<版本>.md`（版本索引见根 [CHANGELOG.md](../../CHANGELOG.md)），工程整体结构见
[docs/README.md](../README.md)。验收过程中的截图、日志和数据库放在 `docs/qa/evidence/`，
仅本机保留、被 `.gitignore` 忽略，不入库。

下文命令与发布文档中历史验收记录的路径均以仓库根为当前目录（例如 `docs/qa/apk_static_check.mjs`、`dist/...`）。

## 文档

| 文件 | 内容 |
|---|---|
| [PLAN.md](PLAN.md) | 最初的 QA 计划与验收清单 |
| [PLAN-1.1.4.md](PLAN-1.1.4.md)、[PLAN-1.2.0.md](PLAN-1.2.0.md) | 对应版本的验收准备 |

各版本 QA 验收记录已合并到 `docs/releases/<版本>.md`（1.0.0–1.5.1，版本索引见根
[CHANGELOG.md](../../CHANGELOG.md)）；当前验收结论以 [1.5.1 发布文档](../releases/1.5.1.md) 为准
（PASS：移除 app 层脚本更新检查，已发布，含 1.5.0 → 1.5.1 应用内更新 e2e；1.5.0、1.4.1、1.4.0 为
历史版本，结论同为 PASS；1.5.0 发布前验收时为 debug 构建，10,079,021 字节 / SHA-256
`a15247b7…9fb2f`，后续曾作为发布版本，现由 1.5.1 取代）。

## 脚本

| 脚本 | 用途 |
|---|---|
| [apk_static_check.mjs](apk_static_check.mjs) | 只读检查 APK：解包扫描 assets 与内置脚本指纹、aapt2 包信息、apksigner 签名（`--apk <path>`） |
| [source_audit.mjs](source_audit.mjs) | 对源码做静态需求审计，逐条输出 PASS/FAIL |
| [wrapper_compile_check.mjs](wrapper_compile_check.mjs) | 按 `mwi-bootstrap.js` 的包装参数表编译 6 个真实脚本与 `@require` 正文（只编译，不执行） |
| [cdp_probe.mjs](cdp_probe.mjs) | 经 Chrome DevTools Protocol 查看 debug 构建的页面状态与页面内计时器 |
| [ui_helpers.py](ui_helpers.py) | adb uiautomator 辅助：dump 文本、按文本或 content-desc 点击 |
| [png_sample.py](png_sample.py) | 无 Pillow 依赖的截图取色与行扫描工具 |

## 本地证据

`docs/qa/evidence/` 是验收时采集的本地证据（截图、日志、数据库等），被 `.gitignore` 忽略，不随仓库分发。
克隆仓库后该目录不存在；发布文档中引用的 `docs/qa/evidence/...` 路径（以及其下的
`01_hashes.txt` 等文件名）在克隆仓库中无法打开，需要时按对应发布文档中的命令在本机重新采集。

1.4.0 / 1.4.1 的验收证据在本机 `docs/qa/evidence/app-update/`：`00`–`12` 为 1.2.1 准备，`20`–`40`
为 1.4.0 基线（[40-1.4.0-baseline-report.md](evidence/app-update/40-1.4.0-baseline-report.md)），
`50`–`74`、`99` 为 1.4.1 端到端（[50-e2e-update-report.md](evidence/app-update/50-e2e-update-report.md)、
校验清单 `99-sha256sums.txt`）。

1.5.0 的验收证据在本机分两轮，均被 gitignore、不随仓库分发：

- 合并前完整验收：`docs/qa/evidence/startup-log-hosting/`（45 个文件）。`SUMMARY.md` 为汇总，
  `00`–`14` 为测试 / 构建 / 安装 / API / systemd 重启 / 更新回归 / 令牌扫描，`run1-cold-start/`
  为启动中实时上报，`run2-server-down-then-up/` 为停机与恢复，`run3-browser-viewer/` 为查看页
  实测；使用合并前 debug 包（9,033,925 字节 / SHA-256 `421b6daa…e7823`）。
- 合并后最终回归：`docs/qa/evidence/startup-log-hosting-merge/`（35 个文件）。`SUMMARY.md` 为
  汇总，`00`–`09` 为基线 / 测试 / 构建 / 安装 / trace 对照 / 令牌 / 服务日志 / healthcheck，
  `run1-merged-cold-start/` 为最终冷启动、完成边界与后台补发，`run2-viewer-and-api/` 为查看页
  与 API 实测；使用最终 debug 包（10,079,021 字节 / SHA-256
  `a15247b70d4ef56d3aecd818f2cda9718cfa32f59804a1a4758ee893a849fb2f`）。

合并后回归未重测停机 / 恢复、systemd 自动重启与主机重启，相关覆盖仅来自合并前验收；
`reload` / `renderer_rebuild` reason 在两轮均未动态验证，仅有单测与静态审查覆盖。详见
[1.5.0 发布文档](../releases/1.5.0.md)。

1.5.1 的验收与发布证据在本机 `docs/qa/evidence/script-update-removal-1.5.1/`（均被 gitignore、不随
仓库分发）：`SUMMARY.md` 为验证汇总（`tests/`、`build/`、`apk/`、`source-audit/`、`emulator/`），
`publish/summary.md` 为推送与发布汇总（`publish/` 含旧/新 `update.json`、上传日志、公网 HEAD/GET/
下载校验、healthcheck、`server.log` 摘录与 1.5.0 → 1.5.1 应用内更新 e2e 截图/XML）；使用 release
包 `dist/mwi-shell-1.5.1.apk`（7,731,528 字节 / SHA-256
`73ae2eab6aa7a1e6a8447fdafffa3f859865cf3bc95dfcdb69193546cbace23d`）。详见
[1.5.1 发布文档](../releases/1.5.1.md)。
