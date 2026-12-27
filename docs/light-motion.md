# F6 简洁模式逐页审查与验收

## 审查结论

原代码把降低渲染负担和立即跳到动画终点放在了同一个分支。开场票直接落定、结算票直接出现，背包去掉了纸边和投影，弹窗又省略了开关过程。画面因此同时失去了前后层次和动作过程。

现在把渲染开销主要留给玩家能感知到的几个瞬间。打开、切换与收起时按时间改变透明度和少量位置，停稳后复用票面几何。交互密集的局内背包保持槽位原位，开场和结算允许整张票轻移。完整模式沿用原有运动，原版画面效果最低档仍能关掉新增过渡。

## 玩家会看到什么

打开车票背包，纸张从下方轻移到位。票面保留蓝色渐变、黄铜折边和接触阴影，静态头像与物品栏始终可辨。进入对局时，背景先压暗，一张登车凭证浮起，确认开局后盖章。主票向上淡出，原有职业报幕接续出现。结算时纪念票滑入，到位即盖章。战绩和人像依次显现，阅读期间票下的金色标记缓缓移动，随后整张票向上淡出。

这次覆盖本地 F6 偏好及其间接调用的页面。游戏启动标题、进服加载、空间背包的独立偏好、装饰商店样式、皮肤衣柜的独立原版动画设置和回放视频编码各自保留原有控制。联机协议、服务端配置和计分规则未变。

| 本机选项 | 页面处理 | 持续性效果 |
|---|---|---|
| F6 关，画面效果大于 1% | 完整模式，保留原有分层与弹簧 | 按各页原设置 |
| F6 开，画面效果大于 1% | 短淡入、单方向滑动、静态明暗和折边 | 不恢复飞票堆、火星、摇镜、粒子、扫光和逐卡弹跳 |
| 画面效果不高于 1% | 停用本次新增过渡，保留必要的旧遮罩和信息交接 | 不会因 F6 新增镜头运动 |

旧版背包按钮只写 `lightweightInventory`，其他界面读取它与 `lightweightRoleArchive` 的逻辑或。现在背包入口和档案、乘客名册、通用弹窗都按同一规则读取。两个旧字段只要一个开启就视作开启，下次切换会一起写入本机 `config/habitrain_core-client.json`，无需清空配置。长按 F6 的重复事件沿用原先防重处理。原版“画面效果”优先级更高。

## 逐页改动

以下时间以毫秒计，位移单位为 Minecraft GUI 像素。过渡用经过时间计算。表中的时间为实现参数，帧率和耗时需在设备上实测。

### 一局游戏的开始与结束

| 页面和实现 | 原先的问题 | 当前方案与验收重点 |
|---|---|---|
| 地图／模式投票 OptionVoteScreen | 顶部面板瞬间展开或消失 | 200 滑入、160 收回，无回弹。卡片只过渡选中颜色。票数即时更新，自动选图、信封交接和倒计时不变 |
| 地图重置 MapResetProgressHud | 进度牌与投票页切换生硬 | 共用顶部轨迹，投票尚在时错开 160。进度直接反映服务端值，不闪烁 |
| 登车 VoteLaunchTransitionScreen | F6 把飞入时钟直接换成终值，仍创建 16 或 20 张散票的数据 | 底色 140 压暗，主票再用 280 上移 12 并显现。400 内上移 9 并淡出。缓存主票几何，跳过散票构建。异常重开保险遮罩首帧直接覆盖，防止提前看到地图 |
| 职业报幕 RoundWelcomeHudRenderer | 已有角色和职责分段淡入，若重复接力会双绘 | 复用原有的退出第 400 毫秒交接与后续 650 毫秒揭幕。保留分段透明度、原词条和时钟，继续禁用缩放和扫光 |
| 胜负结算 GameEndTransitionScreen | 主票立即处于静止姿态，仍走纸张燃烧着色器 | 底色 240，主票从第 60 开始用 340 上移 12 并淡入。复用票纸底纹、折边和黄铜角的网格，跳过纸面燃烧着色器。复用原有画布，整票只用一个四边形合成。影子与票面同步 |
| 有 MVP、无 MVP、迟到数据 | 低动效完整行直接跳出 | 第 400 开始盖章，850 开始显示模式与徽章。MVP 从 1300 或数据到达时刻中较晚者开始，每行淡入 170，间隔 240 开始下一行。人像用 1100 显现。无 MVP 时直接展示胜方、明细和感谢语 |
| 结算退出与跳过 | 低动效仍沿用 4000 的燃烧尾段 | 服务端已就绪且数据齐全时，有 MVP 最早在 4750、无 MVP 在 3000 退出。最后 1200 的阅读时间用票下方的金色标记提示，延迟放行时标记折返。沿用原有服务器超时保护。退出即开始上移并淡出，纸面 580，底幕 650。ESC 提前退出，再按立即跳过。无燃烧与火星 |
| 会议 MeetingHud、剧情 ChatDialogueScreen、字幕 SubtitleHUD | 字幕、对话框和会议提示硬切 | 会议标题和副标题同现，保留短淡入。对话框用 160 过渡。字幕保留原文字淡入淡出。关闭逐字打字、抖动、镜头对焦和光标闪烁 |

### 背包和信息查阅

| 页面和实现 | 处理与交互要求 |
|---|---|
| 候车车票 TicketInventoryLayer、SpatialInventoryController | 190 内上移 7，透明度从 42% 起步。按 E 或 ESC 从当前姿态下移并在 130 内淡出，快捷栏物品向槽中心收起，再按立即关闭。上下不同的暗蓝背景、右侧厚度、底影和黄铜角复用票面缓存。悬停邮票只抽出 3。物品绘制和命中共用实时坐标，关闭空间相机与动态星空 |
| 局内背包 TicketInventoryScreen、InGameInventoryChoreography | 金币、快捷栏、乘客栏、商店、信笺和邮票册用同一个 155 淡入。目标槽位不位移，无逐件延迟。E 或 ESC 收起 130，再按立即关，移动键继续转交 |
| 乘客栏 AppleInventoryPlayerStrip | 与背包一起淡入，保留无结果提示和筛选徽标。滚动、搜索结果即时响应，不摇晃 |
| 信笺 AppleInventoryCrewDocket | 已固定的纸页随背包淡入。手动展开约 160，收起约 125，保留置顶偏好和商店避让，不启用阅读灯着色器 |
| 邮票册 TicketMenuTray | 整组 155 展开、115 收拢，只有 5 的短位移。翻页淡入，不逐枚弹出。检查 Tab、多页、OP 限制与取消待执行动作 |
| 票券商店 TicketShopRenderer | 整组随背包显现，悬停渐变，价格、购买、库存和拒绝提示即时。关闭撕裂、飞溅及余额震动 |
| 乘客名册 ApplePassengerManifestView、ApplePassengerManifestScreen | 速览和交互态共用 185 淡入、160 淡出。原有无缝升级保留，搜索框、滚动与可点击区不滑动 |
| 职业档案 AppleRoleArchiveScreen | 打开及关闭各 190，切职业用 180 过渡旧、新正文。保留纸张和夹具，禁用跟随灯、尘埃及连续相机插值，搜索提示按输入框宽度截断，检查筛选、章节跳转与详情回退 |
| 地图介绍 MapIntroduceScreen、对局记录 MatchRecordsScreen／VoyageLedgerArt | 恢复底幕渐入，列表滚动仍紧跟输入。附近回放桌条 MatchRecordsNearbyTableBar 保持静态指示灯 |
| 配置中心 ConfigMenuScreen、SubTabBar、PillToggle | 导航、页签指示器和开关用短插值，无弹簧超调。所有子页沿用这一套。滚轮精确定位，保存、权限和冲突重载流程不延迟 |
| 职业操作 RoleScreen、复活决策 LustRevivalScreen、本机特效 IdiotVisualScreen | 160 整体显现，退出沿用各自的关闭时钟。不恢复心跳、摇摆和卡片错峰。职业会话必须仅交付一次，复活选择发包与视觉退场分开 |

### 通用弹窗的 31 个调用页面

`SleeperModalChrome` 和 `NocturnalUiMotion.ModalTransition` 统一做 160 的整窗淡入。支持延迟关闭的页面走 135 的原位淡出，快速关闭从当前透明度开始。原有直接交还父页面、强制关闭或购买成功的分支仍直接交还。滚动列表、选项和输入框不增加逐项等待。以下按交互相同的页面归组。

| 类别 | 具体页面 | 重点核对 |
|---|---|---|
| 玩家管理与配置 | ClientUtilScreen、SettingMenuScreen、GameManagementScreen、FilterSelectionScreen | 权限、筛选、焦点与 ESC 返回 |
| 地图与命令 | AreaMapScreen、WaypointManageScreen、CommandMacroScreen、CommandMacroEditorScreen | 地图坐标、滚动和文本保存 |
| 物品与消费 | BackpackScreen、TicketOfficeShopScreen、SupplyCrateGui、VendingMachinesGui | 发包一次、拒绝反馈和可立即领取的物品，保留库存与余额即时显示 |
| 统计与选角 | PlayerStatsScreen、RoleDraftScreen | GeneralStatsPanel 和 RoleStatsPanel 随父页显现，回合时限和选择判定即时 |
| 投票与推理 | VoteScreen、FoolTarotVoteScreen、DeductionBookScreen、ReasonerCompassScreen | 投票状态、方向、列表裁剪和时限 |
| 职业选择 | ConspiratorScreen、GuessRoleScreen、RecorderScreen、GodfatherRecruitScreen、MercenaryContractScreen | 搜索、乘员卡及职业卡选择、确认、回退和二次关闭 |
| 通信与笔记 | BroadcasterScreen、TelegrapherScreen、NoteScreen、CourierScreen、CourierMailReceiveScreen、CourierPlayerSelectScreen | 输入焦点、收件人、提交和取消互斥 |
| 其他职业面板 | GamblerScreen、DoomedSinnerFateScreen | 结果保持、重复点击和关闭一次 |

### HUD、小游戏与回放

| 范围 | 处理 |
|---|---|
| 暂停 NocturnalPauseConsole | 共享淡入，ESC 使用暂停页专有关闭时钟。无追光、逐行飞入、按压位移 |
| 维修小游戏 KeyForgeGameScreen、KeyMakingMinigameScreen、MathMinigameScreen、LockpickMinigameScreen | 共享仪表底幕 140 渐入。操作区不滑动。其他使用 MinigameUI 的烹饪、撬锁、解题和体力任务保留静态按钮与低成本阴影 |
| 观战 SpectatorRoleFactionHud、视距提示 SceneViewDistanceWarningHud | 换目标时阵营标识短淡入，视距警告首尾各 4 tick 过渡，警告内容和总时长不变 |
| 回放历史 ReplayHistoryScreen、名单、ReplayAudioSettingsOverlay | 页面遮色逐渐退去，名单和音量抽屉用透明度过渡，保持回放画面与时间轴原坐标 |
| 回放控制 ReplayBoardControlsScreen、展板设置 ReplayBoardSettingsScreen、导出 ReplayExportScreen、存档设置 ReplayArchiveSettingsScreen | 面框用相同轻插值。禁用横移、整体缩放。导出进度 ReplayExportClient 保持直接显示，导出内容、音轨和时间轴不改 |
| 战斗与常驻 HUD | 计时、钱币、三种体力条、心情、任务、地图状态、技能、路标、手雷、挂机、暴怒锅炉、小游戏通知保留即时读数。无人机 FPV、停电、相机、服饰与灯光继续遵守原低动效规则，不新增持续动画 |
| 仅复用静态绘制的页面 | 画板、管理员图案、侦探查验、邮差容器传入固定底幕透明度，不随 F6 改变开关时序。保留原交互。皮肤衣柜 WardrobeChrome 只读原版画面效果，不接管专属预览 |

### 复用控件与常驻绘制

从 F6 按键、两个旧偏好、低动效判定与通用弹窗入口回查，`starrailexpress`、`habitrain_core` 和 `habitrain_lottery` 的主 Java 源码中分别命中 66、38、3 个文件。它们包含页面、控件、渲染器和测试入口。上表另补了由父页面传入动效状态、自己不读开关的组件。下面列出容易漏查的共用实现。

| 页面或入口 | 关联实现 | 取舍 |
|---|---|---|
| 背包邮票、全局 F6 | TicketPerformanceButton、ClientVisualPreferences、SleeperModalChrome | 复用本地配置。统一开关，保留保存失败提示 |
| 职业档案自测 | RoleArchiveScreenshotSelfTest | 截图测试开始时保存两个旧字段，结束分别恢复，避免改写原有偏好 |
| 玩家分页、地图详情、通用按钮 | PlayerPaginationHelper、MapDetailsRenderer、ModernButton | 沿用父级透明度和控件原有状态。关闭独立的逐项运动 |
| 选人、选职业 | ConspiratorPlayerWidget、ConspiratorRoleWidget、GuessPlayerWidget、MercenaryContractPlayerWidget、RecorderPlayerWidget、RecorderRoleWidget | 维持原有低动效反馈。卡片无独立弹入，点击坐标稳定 |
| 配置中心子页 | MenuTheme、ScrollArea | 共用导航和开关过渡，滚动不增加惯性 |
| 计时、心情、体力 | TrainHudChrome、TimeRenderer、HudMoodRenderer、StaminaMCStyleRenderer、StaminaOldRenderer、StaminaSplitStyleRenderer | 数字与条形长度即时更新，继续跳过持续装饰动画 |
| 职业与危险提示 | SkillHudPanel、TimedGrenadeHUD、AFKRenderer、MiniGameHudRenderer、WrathBoilerHudRenderer | 不延迟技能、引信和状态提示 |
| 地图状态与导航 | MapStatusBarHudRenderer、WaypointHUD | 沿用原有定位与静态提示 |
| 停电、无人机、外观 | NocturnalBlackoutLighting、BlackoutChoreographyController、DroneFpvHudRenderer、DroneShaders、BuiltinCosmetics | 保留低开销绘制，避免重新打开持续后处理 |
| 结算和衣柜的边界 | TicketFire、SkinWardrobeScreen、WardrobeChrome | 结算关闭火星。衣柜同名方法只检查原版选项，本次不改 |

## 本次验证结果

### 候车背包与结算的实录复查

在同一单人测试车厢内，以每秒 60 帧的游戏时间逐帧采集。程序对两次关闭均检查了退场中间帧及关闭后的屏幕状态。

| 场景 | 视频位置 | 实测结果 |
|---|---|---|
| 候车背包正常按 E | 1.80 秒 | 第 108 帧按键，到第 116 帧回到车厢。邮票和票身同步下移、渐隐 |
| 打开途中按 Esc | 2.48 秒 | 第 144 帧打开，第 149 帧按键，第 157 帧关闭。未跳回完全打开的状态 |
| 乘客获胜，有 MVP | 3.25 至 8.65 秒 | 在 1280 × 720 的原始帧中，对比左上角为 (120, 150)、尺寸为 780 × 460 的主票区域。入场至印章出现之间，连续像素相同的帧数从 203 帧降到 2 帧。整段从 13.0 秒缩短到 5.4 秒 |
| 杀手获胜，无 MVP | 9.35 秒起 | 第 741 帧到达最早退出时间。此后等待期间金色标记折返，第 813 帧收到模拟的就绪通知，第 855 帧返回车厢 |

### 构建和画面检查

| 验证范围 | 结果 | 说明 |
|---|---|---|
| 基础模组 starrailexpress 5.1.0 | 构建通过，505 通过 | 常规 504，独立初始化 1。已把本轮开发包发布到本机 Maven 供核心模组联调 |
| 核心模组 habitrain_core 2.2.0 | 构建通过，2311 通过，2 跳过 | 常规通过 2258，API 运行时 36，贪婪袋与绑定物品 8，职业注册 8，独立初始化 1。两项真实场景压缩基准缺少 HABITRAIN_SCENE_SAMPLES，按测试自身条件跳过 |
| 动效回归 | 三组共 25 项通过，已计入上方统计 | NocturnalUiMotionTest 8，NocturnalMotionTest 8，LightMotionTest 9。验证半途关闭、重复关闭、开关和偏好重载、20 与 60 FPS 等时插值、时间边界、背包各组件同步和槽位坐标稳定 |
| 开场和结算 | 8 张关键帧 | 1920 × 1080，GUI 缩放 3 和 4。登车第 220、3200 毫秒和离场后第 120 毫秒。结算入场第 180 毫秒、第 2200 毫秒的乘客胜利、带 MVP 数据的杀手胜利、紧凑版明细和离场后第 150 毫秒。5 张结算帧均检查到 0 个火星粒子 |
| 职业档案 | F6 前后对照通过 | 首轮巡检输出 15 张截图，发现紧凑布局下的中文搜索提示超出输入框。修正后在同一“卖花女”详情页、同一缩放下再次截图。两种模式提示均在框内，列表、选中项和正文一致。程序检查两个旧开关同步开启，再按 F6 同步关闭，结束后已恢复测试前的值 |
| 静态检查 | 通过 | 两个仓库执行 git diff --check，中英文资源可解析，发布包可解压。逐页清单覆盖源码和调用链核对 |

**画面位移实测**　在 1920 × 1080、GUI 缩放 3 的截图上，沿横坐标 525 从上往下，取红色通道与同一行左侧背景相差超过 21 的首个像素作为纸张顶边。登车票入场与离场样本的顶边分别在第 220 和 187 像素。结算票从入场样本的第 101 像素到停稳后的第 86 像素，再到离场样本的第 74 像素。票面确实出现了肉眼可见的位移，文字随整票移动。这里使用的是截图像素，在该缩放下 3 个截图像素对应 1 个 GUI 像素。

并行构建期间，原有 40 人碰撞性能基准有一次测得 1.45 倍，低于该项 1.5 倍阈值。停止其他重负载任务后按原阈值重跑为 7.19 倍。该项检验实体碰撞，与本次 UI 帧率无关。

**验证边界**　开发客户端以软件渲染运行。关键帧截图采用固定时间点和模拟背景，档案使用开发客户端实际加载的职业。另在独立单人存档的车厢中用测试数据触发两种结算和候车背包，按游戏时间采集静音视频。截图可以核对文字、层次和过渡中间态。它们不覆盖真实地图、真人 MVP 模型、音画同步、所有职业联机交互或低配显卡的帧耗时。下方真机与联机项目是建议复验项。

## 回归与发布

- 已安装上一版简洁模式的玩家只需替换核心模组 habitrain_core。首次使用这组改动时同时替换两个模组的同版本旧文件，避免同一 Mod ID 加载两份。旧配置可保留。回滚时一起换回原来两个 JAR。
- 按顺序在 `star-rail-express` 执行 `./gradlew build publishToMavenLocal --no-daemon`，在核心仓库 `StarRail-Express-Further-modifications`（工作区名 `habitrain-core`）执行 `./gradlew build --no-daemon`。新增 `NocturnalUiMotionTest` 和 `LightMotionTest` 用例覆盖中途关闭、重复回调、不同帧率、时间边界、背包同步显现与禁用动效。
- 截图自测使用独立开发客户端，设本机 F6 开启、画面效果非零、`HABITRAIN_MATCH_ANIM_SCREENSHOT_DIR` 为输出目录，给客户端 JVM 添加 `-Dhabitrain.lightMotionAudit=true`。该路径不打开存档，用渐变底色模拟明亮场景，审查登车和结算的 8 个关键帧。完整实景和 MVP 模型测试仍需有玩家的世界。
- 职业档案的对照测试另启一次客户端，只设 `HABITRAIN_ARCHIVE_SCREENSHOT_DIR` 和同一个 JVM 开关。程序在同一职业上截图、按 F6、再次截图，检查背包与档案是否同时变更，再按 F6 切回，恢复测试前偏好。移除 JVM 开关后，保留原有多页面档案巡检。
- 真机复验建议在同一场景、同一分辨率和 GUI 缩放下对比改动前后。各预热 2 次，连续打开背包和档案各 20 次，记录空闲与过渡帧耗时的中位数和第 95 百分位、最大帧间隔、显存变化。再以 20／30／60 FPS 限帧查看短过渡，确认低帧率仍有中间帧。验收目标为空闲帧耗时无持续上升，切换 20 次后无缓存持续增长。软件渲染截图无法代替这一项。
- 特别检查旧字段一开一关、跨页关开及重启，连续快速按键，20 个以上邮票分页，低分辨率长中文名，服务端中止开局、延迟 MVP、无 MVP、提前 ESC、断线和新局重入。避免旧屏幕重复投票、扣费、交付结果或遮住新局。
