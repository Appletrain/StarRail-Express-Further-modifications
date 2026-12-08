# AGENTS.md — 哈比列车核心 (HabiTrain Core)

> 工作区级通用规范（跨平台构建、多仓拓扑、依赖解析与 `.trellis/spec/habitrain-core/` 分层规范）见顶层 `AGENTS.md`。本文件仅保留 `habitrain-core` 仓库特有的构建、架构与开发约定。

## 项目概要

Fabric 1.21.1 模组（Appletrain L2 核心层，Mod ID `habitrain_core`，`provides: habitrain_taskapi`，Public API `2.5` / Role API `2.0`），为星穹列车 (SRE `5.0.0`) 提供可扩展的任务系统、角色扩展 API v2、游戏模式桥接、投票/移动场景与对局回放功能。

## 本模块构建与验证

使用仓库自带 Gradle Wrapper 并始终携带 `--no-daemon`（Linux/macOS 用 `./gradlew`，Windows 用 `.\gradlew.bat`，Windows 偶发文件监听报错时可加 `--no-watch-fs`）：

```bash
# 完整构建 + 全部隔离测试 + 本地 Maven 发布（改动公开 API 后供下游联调）
./gradlew build publishToMavenLocal --no-daemon

# 离线缓存已就绪时 settings.gradle 会默认离线；需拉取新远程依赖时加 -Ponline
./gradlew build -Ponline --no-daemon

# 启动开发客户端
./gradlew runClient --no-daemon

# 生产重映射 Mixin 字节码校验（需先从隔离运行目录导出 .mixin.out/class）
./gradlew verifyProductionMixins -Ps0RuntimeDir=<isolated-run-dir> -Ps0Dedicated=false --no-daemon
```

- **依赖来源**：`libs/` 不跟踪二进制 JAR；上游 `org.agmas:star_rail_express:5.0.0:dev` 通过 Maven 解析，第三方依赖自动从工作区 `../../shared-libs/` 解析（可用 `-PappletrainSharedLibs=<dir>` 或 `APPLETRAIN_SHARED_LIBS` 覆盖，回退 `libs/`）。
- **构建产物**：`assemble` 自动执行 `copyReleaseJar`（输出到 `build/release/`）与 `copyDistJar`（存在工作区 `../../dist/` 时自动归集，可用 `-PappletrainDistDir=<dir>` 覆盖）。
- **测试隔离**：`test` / `build` 自动运行 `stageTestRuntime` 与四组隔离 JVM 测试任务（`test`、`greedPouchTest`、`replacementRoleBootstrapTest`、`apiRuntimeRegressionTest`）；凡触发真实 Minecraft `Bootstrap` 的测试必须放入独立 JVM 任务。
- **文档入口**：`README.md`、`docs/API参考手册.md`、`docs/使用教程.md`、`docs/角色扩展API-v2使用教程.md`、`docs/移动场景API使用教程.md`、`docs/配置提交协议.md`、`docs/版本与安装依赖.md`。

## 模块架构

- **资源根**：`src/main/resources/assets/habitrain_core/`；仓库根目录 `assets/starrailexpress/lang/` 由 `processResources` 显式打入 JAR，配合内置强制资源包 `resourcepacks/language_fixes` 覆写上游文本。
- **包结构**：`com.habitrain.core.api/`（公开 API，严禁反向依赖实现层，`api.spi/` 仅供内部桥接）；实现层分为 `task/`、`game/sre/`、`role/`、`scene/`、`vote/`、`network/`、`config/`、`client/`、`mixin/`、`internal/`、`persist/`、`misc/`。
- **入口点**（`fabric.mod.json`）：`HabiTrainCore`（`main`）、`HabiTrainCoreClient`（`client`）、`ModMenuIntegration`（`modmenu`）、`HabiComponents`（`cardinal-components`）、3 个 `voicechat` 插件与 `CoreRoleExtensionProvider`（`habitrain:role_extensions`）。
- **核心注册中心**：`GameModeRegistry`（模式桥接）、`TaskRegistry`（`TaskDefinition.Builder` 任务注册）、角色扩展 API v2（`habitrain:role_extensions`）。
- **服务端权威配置**：主配置 `config/habitrain_core.json`（`ConfigManager`，草稿提交协议见 `docs/配置提交协议.md`），另有 `habitrain_menu_gate.json`、`habitrain_role_v2.json`；纯客户端本机偏好独立存于 `config/habitrain_core-client.json`。

## 命令

- `/habi_group [range]` — OP 将范围内玩家加入临时语音群组（仅安装 `voicechat` 时注册）
- `/habi_api <list|vote|mappool|repair|menugate|scene|replay_cold>` — OP/控制台管理与诊断入口
- `/habitrain roleapi ...` — 角色扩展 API v2 诊断与配置管理
- `/rest` — 玩家切换淘汰休息区

## 关键约定

- **Mixin 边界**：四份 Mixin 清单（`habitrain_core.mixins.json`、`guards`、`rest_area`、`client`）全部 `required: true`，位于 `game.sre.mixin`、`mixin.rest`、`client.mixin` 并由 `HabiMixinPlugin` 统一管理；Mixin 插件与早加载 Mixin 严禁引用 `HabiTrainCore`。
- **API 契约**：公开 API 颜色统一使用 `int ARGB`（`instinctColor(r, g, b, a)` 辅助方法，禁止 `java.awt.Color`）；`CoreApi.API_VERSION` / `ROLE_API_VERSION` 与 `fabric.mod.json` 必须一致（`ApiLayerDependencyGuardTest` 与 `VersionConstantsConsistencyTest` 守卫）。
- **网络层**：统一采用 Fabric API `CustomPacketPayload` + `StreamCodec`（UTF-8）；全部注册集中在 `NetworkRegistrar` 与模块初始化器，C2S 处理器集中在 `C2SReceiverRegistrar` 并强制服务端主线程、限流与权限校验（完整通道与权限矩阵见工作区 `.trellis/spec/habitrain-core/common/network-config-task-vote.md`）。
- **Iris 兼容**：光影检测纯反射实现，禁止引入 Iris 编译期依赖。
- **任务生命周期**：`TaskInstance.tick(player)` → `onTick` → 完成判定 → `onComplete` / 失败结算。
