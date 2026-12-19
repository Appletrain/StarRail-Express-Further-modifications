# Appletrain 角色注册表 v3

角色 ID 来自服务端数据包。Fabric 入口提供可执行行为，客户端资源包控制显示。可以从 [可编译的医护员示例](../src/roleExample) 开始。

## 最小接入

1. 在 `fabric.mod.json` 的 `entrypoints` 内声明 `sre:role_bootstrap`。实现 `io.wifi.starrailexpress.api.registry.RoleBootstrap`，在回调期间注册组件、技能或胜利判定。需要 Core 状态、动作、钩子、语音或受管角色对象时，可实现子接口 `com.habitrain.core.api.role.v3.RoleBehaviorBootstrap`。每个提供方只能使用本次回调的 `RoleBindings`。在 `onCommitted()` 中安装依赖本批次的监听器。
2. 在 `data/example/sre_roles/medic.json` 中声明阵营和能力。该路径确定 ID 为 `example:medic`。使用 `primary_g` 和 `secondary_shift_g` 绑定主动技能，使用 `passive_tick`、`on_kill`、`on_death`、`on_task_complete` 绑定事件处理器。每一项的 `handler` 必须存在于启动时的静态注册表。
3. 在 `assets/example/sre_roles/medic.json` 中声明表现。为 `role.example.medic.name`、`role.example.medic.intro` 和 `announcement.sre.role.example.medic` 添加翻译。客户端代码使用 `sre:role_client_bootstrap`，实现 `RoleClientBootstrap` 或 `RoleClientBehaviorBootstrap`。公共类应能在专用服加载。
4. SRE 的 `:api` 提供启动接口，`:role-api` 提供原生角色类型。Core 的 `:api` 提供受管服务。实际运行使用完整模组。执行 `./gradlew build --no-daemon` 验证。工作区的角色包还会执行 `roleV3BoundaryTest`。

地图能力补丁的 `RolePatch.SpecialMapPatch.map()` 返回 SRE 的 `SRERole.SpecialMapRoleMap`。可参考[只用三个接口包的编译样例](../src/roleExample/java/example/MinimalRoleMapProbe.java)。若出现 `cannot access SpecialMapRoleMap`，先核对同版本的 SRE `:role-api` 是否包含 `SRERole$SpecialMapRoleMap.class`，再按工作区顺序重新发布到本地 Maven 并刷新 Loom 映射。无需给附属包引入 `:dev`。Core 的 `verifyRoleExample` 同时检查样例能编译且没有进入发布包。

## 复用已有客户端入口

提供方声明需要客户端扩展时，普通 Fabric `client` 入口并不会出现在 Core 已提交的提供方清单中。若已有 `onInitializeClient()`，可将原入口类改为实现 `io.wifi.starrailexpress.api.registry.RoleClientBootstrap.Initializer`，保留初始化方法体。将该类从 `client` 移至 `sre:role_client_bootstrap`，只注册一次。

```json
{
  "entrypoints": {
    "sre:role_client_bootstrap": ["example.MedicClient"]
  }
}
```

需要绑定 Core 界面或 HUD 声明时直接使用 `RoleClientBehaviorBootstrap`。初始化失败不得吞掉异常并假报成功。客户端提交后由 Core 验证所需提供方和版本，再比较声明摘要。技能公告模式和排序后的状态重置原因可跨 JVM 比较，回调对象身份不参与。服务端和客户端需一起更新。

状态声明会把 Minecraft 类型映射为 Fabric 正式包使用的 `intermediary` 名称。Java 类型和模组自己的类型保留原名，数组维数也参与比较。以 1.21.1 的 `CompoundTag` 为例，两端写入的都是 `net.minecraft.class_2487`。遇到定义不匹配时，先逐行比对双方的排序声明，保留提供方、版本与状态类型校验。

## 调整和重载

`load_mode` 缺省为 `replace`。用 `merge` 按字段更新 `spawn`，按组件 ID 整项更新 `components`。组件值设为 `null` 可移除该项，列表按整表替换。用 `disabled` 将角色移出目录。下例移除商店并调整最低人数。

```json
{
  "load_mode": "merge",
  "spawn": { "min_players": 8 },
  "components": { "starrailexpress:shop_catalog": null }
}
```

`spawn.weight` 是相对抽取权重，默认 100。旧生成配置的启用概率仍独立生效。绑定稀疏状态时声明 `state_slot`，用 `peekState` 查询，用 `editState` 写入并同步。服务器的 `/reload` 在大厅切换目录并广播给客户端。进行中的对局和结算沿用原目录，返回大厅后才应用新版本。新增 Java 处理器需要重启。

## 定位失败

- 若 Fabric 在登录阶段报告缺少 `ratatouille:test_armor_*`，请先确认服务器使用正式包启动。Ratatouille 1.4.3 只在开发模式下注册四件测试护甲，正式客户端无法接受这种开发服的物品注册表。更改角色配置无法修复该错误。

- `/sre role inspect example:medic` 显示来源、合并后的定义、处理器和快照摘要。
- `/sre role list --status INVALID` 列出解析和启动错误。可任意组合 `--mod example`、`--faction starrailexpress:civilian` 和 `--status ACTIVE` 筛选结果。
- `/sre role dump` 在服务器的 `logs/` 生成 `sre-role-registry-report.json` 和 `sre-role-registry-report.md`。只有单人游戏或权限等级至少为 2 的命令源可以执行。

## 升级已有模组

- Core 角色 API 版本为 `3.0`。定义、补丁、状态、动作和客户端类型都位于 `com.habitrain.core.api.role.v3` 及其子包。使用 `CoreApi.supports("role.v3")` 和 `CoreApi.supports("role.v3.override")` 查询装配情况。
- 仅在 SRE 的回调内使用 `RoleBindings` 或 `client.RoleClientBindings`。全局服务只提供查询与运行时操作。创建 Java 对象或调用构建器不会发布角色。详见[受管行为手册](role-behavior-v3.md)。
- 所有引用旧角色类型的附属模组都要重新编译，与 SRE 和 Core 同批更新双端。没有旧包转发类。服务器原有的 `config/habitrain_role_v2.json` 是配置存储格式，继续保存启用开关和冲突裁决，不提供注册入口。
