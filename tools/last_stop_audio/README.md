# 《夜车终站》原创结算音频

`render.cjs` 用合成乐器与程序化拟音生成 48 kHz 立体声 WAV，无外部音源。序奏和盖章后的八种编配保留压低的钢琴与站钟，不把胜利段写成凯旋乐。七个独立音效由结算屏跟随动画触发，不烘入音乐。游戏内通过主音量控制，不需要 Node.js 或编码器。

- 有 MVP 时，人影开始浮现才交叉淡入 `sfx_bell`。低钟、次低频和铁轨摩擦在显形的 2.2 秒内升高；完全显形及其后 300 毫秒的红脉冲，各触发一次 `sfx_heartbeat`。没有 MVP 时跳过这一段。
- 退场开始时淡出前一段配乐，点燃时强制停止剩余配乐。`sfx_ember` 是不足 0.6 秒的短促干声，只有票纸点燃时的噼啪，不加持续气声、低音或混响；点火声结束后，燃尽和余灰阶段留白。

重新生成时，从模组目录运行 `node tools/last_stop_audio/render.cjs build/last-stop-audio`。用带 Vorbis 编码支持的 `oggenc` 或 FFmpeg 编码所有 WAV；例如单条：

```sh
oggenc -q 4.5 -o src/main/resources/assets/habitrain_core/sounds/last_stop/intro.ogg build/last-stop-audio/intro.wav
```

保留对应文件名（`intro`、`theme_*`、`sfx_*`），只分发 `.ogg`。修改素材后检查削波、声道和结尾，进游戏确认印章处衔接与音效时序。
