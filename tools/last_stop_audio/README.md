# 对局钢琴与车票拟音

开场与结算取自巴赫《D 小调托卡塔与赋格》BWV 565 的钢琴改编。公版乐谱、钢琴单音出处和许可随模组分发，见 `src/main/resources/assets/habitrain_core/round_piano_credits.txt`。声音文件采用 48 kHz 立体声 Ogg Vorbis，均预加载。游戏使用主音量。

## 音轨与画面

| 文件（相对 `assets/habitrain_core/sounds/`） | 何时开始 | 时长 |
| --- | --- | --- |
| `round_boarding.ogg` | 开局触发 `UI_RISER` | 4.00 秒 |
| `last_stop/intro.ogg` | 结算屏首次打开 | 6.45 秒 |
| `last_stop/stamp.ogg` | 第 3.75 秒盖章 | 3.30 秒 |
| `last_stop/no_mvp.ogg` | 盖章时还没有 MVP 数据，与盖章和弦同时启动 | 3.40 秒 |
| `last_stop/mvp.ogg` | MVP 开始打字，最早在第 4.65 秒 | 7.70 秒 |

报幕的四次落键依次点亮黄铜扣、揭晓职业、展开职责、显示人数和跳跃规则。钢琴在第 4 秒结束，报幕文字保持到第 5.4 秒再淡出，装饰在第 6 秒收完。

结算各分轨保留自身的混响尾音，可以叠放。MVP 数据迟到时，打字和显影顺延，短尾奏在 120 毫秒内淡出。双心跳跟随显形脉冲，点火时停止所有先前声音，播放一次短纸火声，余灰阶段留白。

## 维护

- 各阵营的报幕事件共用 `round_boarding.ogg`，八个公开胜方事件共用 `stamp.ogg`。保留事件名供资源包单独覆盖。
- 分轨仅含钢琴。刹车、纸响、落定、盖章、心跳、点火六种拟音由结算屏单独触发。请勿将带拟音的整段试听混音用作分轨。
- `render.cjs` 是旧版工具，不能生成当前的钢琴分轨。维护已有拟音时仅取对应的 `sfx_*.ogg`，避免覆盖钢琴或恢复旧站钟。
- 修改后在模组目录运行 `./gradlew build --no-daemon`，检查 `RoundWelcomeHudRendererTest` 和 `GameEndAudioTest`。客户端应检查正常、无 MVP、MVP 晚到三种流程，以及提前关屏、新局接管时的声音清理。
