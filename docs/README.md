# 文档索引

本目录保存项目的使用、构建与维护文档；产品说明在根 [README.md](../README.md)，各版本的变更记录与
QA 验收在 `releases/`（最新为 [1.5.1 发布文档](releases/1.5.1.md)；当前已发布版本为 1.5.1 /
versionCode 18），
[CHANGELOG.md](../CHANGELOG.md) 为版本索引。设计依据在 [designs/](designs/README.md)，QA 验收
计划与辅助脚本在 [qa/](qa/README.md)。

## 文档

| 文件 | 内容 |
|---|---|
| [README.md](../README.md) | 产品说明、安装与首次使用、启动日志实时上传、内置脚本、已知限制和从源码构建 |
| [ARCHITECTURE.md](ARCHITECTURE.md) | 架构、Engine API、运行时约定、启动日志上传/`lgz` 托管、内置脚本与 seed |
| [CONTINUE.md](CONTINUE.md) | 新电脑环境准备、克隆后验证与 release 签名恢复 |
| [BUILD.md](BUILD.md) | 原始开发机工具链、构建命令、产物与校验 |
| [SIGNING.md](SIGNING.md) | release 签名、私有备份恢复与验证 |
| [EMULATOR.md](EMULATOR.md) | AVD 创建、无头模拟器、安装调试与 WebView DevTools |
| [TESTING.md](TESTING.md) | Node bootstrap 测试、JUnit 测试与 server Python 测试覆盖 |
| [DPS-ATTRIBUTION.md](DPS-ATTRIBUTION.md) | 无法归属伤害的归因规则、边界、合成测试与未验证风险 |
| [designs/README.md](designs/README.md) | 下拉操作区设计稿 v1：设计板、单图、可编辑 HTML 与重渲染 |
| [designs/TOP-SAFE-AREA.md](designs/TOP-SAFE-AREA.md) | 顶部安全区设计稿 v1：三态、设置面板与重渲染 |
| [releases/1.5.1.md](releases/1.5.1.md) | 1.5.1 发布文档：变更记录、发布与推送、QA 验收（移除 app 层脚本更新检查，已发布，PASS） |
| [releases/1.5.0.md](releases/1.5.0.md) | 1.5.0 发布文档：变更记录与 QA 验收（启动日志实时上传与 `lgz` 托管，历史，PASS）；各版本发布文档在 `releases/` |
| [qa/README.md](qa/README.md) | QA 验收计划、辅助脚本与本地证据说明 |
| [CHANGELOG.md](../CHANGELOG.md) | 版本索引（各版本发布文档见 `releases/`） |

## 仓库工具与配置

- [tools/android-env.sh](../tools/android-env.sh)：JDK、Android SDK 与模拟器环境
- [tools/build.sh](../tools/build.sh)：release / debug 构建、JUnit + Node + server Python 测试与清理入口
- [tools/verify.sh](../tools/verify.sh)：校验 `dist/` 中 APK 的签名、zipalign、包信息与 SHA-256
- [tools/emulator.sh](../tools/emulator.sh)：无头模拟器启停、等待启动与 logcat
- [keystore.properties.example](../keystore.properties.example)：签名配置字段示例（实际文件不入库）
- [log.properties.example](../log.properties.example)：启动日志上传 URL 与 ingest token 配置示例（实际文件不入库）

## 服务端

- [server/README.md](../server/README.md)：`lgz` 上的更新 + 启动日志服务、HTTP 接口与 schema、令牌获取、限额、systemd 托管、崩溃自动重启、部署与运维
- `server/`：`mwi_http.py` / `log_store.py` / `viewer/` / `mwi-update.service` / `ctl.sh` / `healthcheck.sh` / `deploy.sh` / `tests/`
