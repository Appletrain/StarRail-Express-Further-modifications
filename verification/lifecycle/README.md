# Core 与 SRE 原生开局联调

从工作区的 `mods/star-rail-express` 运行。要求 Java 21、同级的 `habitrain-core` 源码、SRE 的 `-PlifecycleGameTest` 入口和已准备好的共享依赖。Windows PowerShell 下将 `./gradlew` 替换为 `.\gradlew.bat`。

```bash
./gradlew build publishToMavenLocal --no-daemon --offline --max-workers=1
cd ../habitrain-core
./gradlew build jar --no-daemon --offline --max-workers=1
cd ../star-rail-express
./gradlew runServer -PlifecycleGameTest -Pcca_version=6.1.3 -I ../habitrain-core/verification/lifecycle/core.init.gradle --no-daemon --offline --max-workers=1 --console=plain
```

`-I` 仅为这次联调加载 Core 的 named 开发包、同一 Loom 缓存中的 Player Animator 和本目录的测试入口。不添加 SRE 生产依赖。修改 Core 后必须重新生成 `build/devlibs/` 下的开发包。测试会创建模拟玩家、测试地图及场景资产，只用隔离目录 `build/lifecycle-core-world/`，不要指向玩家存档。

检查 `build/lifecycle-core-world/reports/core-lifecycle.xml`，应同时出现 SRE 的 `lifecyclegametest.*`、`rolerecoverygametest.*`、十三个 `corevoteprobe.*` 用例和一个 `corerestareagametest.*` 用例，且没有失败或跳过。仅跑 SRE 默认套件不会加载 Core 探针。`bad_probe`、`vote_broken` 和 `vote_preflight` 用例会故意损坏地图文件。

| 场景 | 必须观察到 |
| --- | --- |
| `restingCivilianCannotPreventKillerWin` | 已淘汰平民实际执行 `/rest` 并留在同一世界时，杀手胜利提案仍为 `KILLERS`。 |
| `voteColdResetProgressMonotonicAndCancelRetry` | 冷启动时重置进度单调，取消后能重试。 |
| `voteResolvedMapAbortsOnce` | 通过 `ModeMapVoteOrchestrator` 选图。未决票取消不发开局中止，两次读图失败各发一次。修复地图后移交给 SRE 不发中止，取消重置时只发一次。 |
| `voteMaps`、`voteCancelTasks`、`voteInsufficient` | 确认前拒绝、三种任务取消及旧回调不污染重试，无确认包。 |
| `voteLeaveDuringFade`、`voteStopDuringFade`、`voteException`、`voteLateInitializationFailure` | 确认后取消、早期与后段异常各清理一次，保留原异常；不发结算或迟到转场。 |
| `voteLateJoinAfterAbort` | 不相关维度收尾不影响加载。用临时场景验证等待期间加入会收到预取、进度和确认，中止后加入不再收到。 |
| `voteTwiceThenStart`、`voteEndBeforeFirstTick` | 连续两次回滚后能正常转场和结算；刚进入 ACTIVE 即正常结束时不误报中止，也不滞留转场。 |
| `voteFinalizeFailureBeforeEndEvent` | 初始化已完成、首次 tick 前，在桥接的上游回调注入异常，保留原异常并清理一次，不发结算、中止或转场。 |

独立服通过内存连接统计出站包。除 `voteResolvedMapAbortsOnce` 外，投票开局探针均从选图后的 `beginLoad` 进入。

## 客户端投票和重试

在有图形显示的环境中，按前面的步骤生成开发包后回到 `mods/star-rail-express` 运行。

```bash
./gradlew runClient -PlifecycleClientTest -Pcca_version=6.1.3 -I ../habitrain-core/verification/lifecycle/core.init.gradle --no-daemon --offline --max-workers=1 --console=plain
```

脚本只为本次 `runClient` 加载 [CoreVoteClientProbe](client/java/com/habitrain/core/client/CoreVoteClientProbe.java)，用 `-Dmax.bg.threads=1` 避免开发环境并发加载字体时出现的 FreeType 崩溃。每次在 `build/lifecycle-core-client/` 新建随机命名的超平坦测试档。Gradle 启动前将 `vote-cycle.txt` 重置为 `STARTED`，仅在客户端写入 `PASS` 且任务成功后验收。失败时查看该文件和同目录的 `logs/latest.log`。省略 `-I` 和 `-Pcca_version` 则运行 SRE 换档测试，使用独立的 `build/lifecycle-client/world-cycle.txt`。

投票开始前先在新建的测试档中验证第一人称会话。测试直接调用 `MatchVisualRecorder`，实际传送玩家并通过 Fabric 发送会话包。依次确认主世界录制、下界暂停、同局回主世界恢复、结束停传。该探针不要求先完成整局回放归档。

九轮均从实际投票界面按回车提交一票。前六轮用原生普通模式和最小地图配置，自动跳过唯一候选的模式投票。投票期间移走或损坏候选文件，接着分别取消完整复制、局部重置和延时确认任务，最后让单人名单触发最低人数检查。预期每轮都能回到大厅并再次投票。

后三轮从地图投票结果接入单人测试模式，依次在淡入时停止、让初始化抛错、正常启动并结算。前两次在看到 `VoteLaunchTransitionScreen` 后才触发中止。检查会话、相机和环境音屏蔽立即清除。最后一次要求收到环境就绪和 `ACTIVE`，进度达到 100%，动画退出时保留相机宽限期，服务端只结算一次。测试不涉及外部多人连接、生产地图规模、逐帧图像或音频输出质量。
