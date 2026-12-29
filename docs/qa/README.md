# QA 文档与本地证据

本目录（`docs/qa/`）保存各版本的 QA 报告、验收计划与辅助脚本，随仓库保留；工程整体结构见
[docs/README.md](../README.md)。验收过程中的截图、日志和数据库放在 `docs/qa/evidence/`，
仅本机保留、被 `.gitignore` 忽略，不入库。

下文命令与历史报告中的路径均以仓库根为当前目录（例如 `docs/qa/apk_static_check.mjs`、`dist/...`）。

## 文档

| 文件 | 内容 |
|---|---|
| [REPORT.md](REPORT.md) | 最初的独立 QA 报告（1.0.0）：逐项验收、可重复命令与实测证据 |
| [ADDENDUM-1.5.0.md](ADDENDUM-1.5.0.md) | 当前最新验收（**PASS**，2026-12-29）：合并后最终回归（157 测试、7.18 s 完成边界、后台步骤完成后补发、查看页 / API、令牌扫描）+ 合并前完整验收（合并前查看页、停机不阻塞、用户级 systemd 自动重启与原更新通道回归）；debug 构建，Android 15 / API 35 模拟器 |
| [ADDENDUM-1.4.1.md](ADDENDUM-1.4.1.md) | 1.4.1 验收（**PASS**，2026-12-28）：1.4.0 → 1.4.1 应用内检查更新、远程下载校验、未知来源授权与系统安装器覆盖升级（Android 15 / API 35 模拟器） |
| [ADDENDUM-1.4.0.md](ADDENDUM-1.4.0.md) | 1.4.0 基线验收（**PASS**，2026-12-28）：1.2.1 同签名覆盖安装、九项菜单、18080 未放行时检查超时失败 / 重试 / 关闭（Android 15 / API 35 模拟器） |
| `ADDENDUM-*.md` | 更早版本验收补充：1.0.1、1.0.3、1.1.3、1.1.4、1.1.5、1.1.6、1.2.0、1.2.1、1.3.0（最近历史为 [ADDENDUM-1.3.0.md](ADDENDUM-1.3.0.md)，PASS，启动日志；1.2.0 是 FAIL 中间版） |
| [PLAN.md](PLAN.md) | 最初的 QA 计划与验收清单 |
| [PLAN-1.1.4.md](PLAN-1.1.4.md)、[PLAN-1.2.0.md](PLAN-1.2.0.md) | 对应版本的验收准备 |

旧版报告与 addendum 原样保留，作为历史记录；当前验收结论以 1.5.0 为准（1.4.1、1.4.0 历史
版本同为 PASS；1.5.0 合并后回归与合并前完整验收均为 PASS，仅验收 debug 构建，最终 debug 包
10,079,021 字节 / SHA-256 `a15247b7…9fb2f`；未构建 release、未发布到 `update.json`）。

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
克隆仓库后该目录不存在；报告与 addendum 中引用的 `docs/qa/evidence/...` 路径（以及其下的
`01_hashes.txt` 等文件名）在克隆仓库中无法打开，需要时按对应报告中的命令在本机重新采集。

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
[ADDENDUM-1.5.0.md](ADDENDUM-1.5.0.md)。
