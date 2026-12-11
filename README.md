# Tetris

一个 Android 俄罗斯方块游戏，原生 Java 实现，无第三方依赖，APK 约 60KB。

界面为深色霓虹风格，七种方块各自配色。图标全部是矢量图，音效实时合成，不使用任何外部素材。

## 功能

- 标准 10×20 棋盘，7-bag 随机，幽灵落点
- 单点移动、长按连续移动；下键直接快速落底
- 速度快慢可调（1–15 档），速度越高消行得分越高
- 消行时迸发彩色粒子
- 历史最高分、局数、行数统计并持久化
- 音效与震动，各自可独立开关

## 构建

需要 JDK 11 与 Android SDK。

```bash
./gradlew :app:assembleRelease
```

产物在 `app/build/outputs/apk/release/`。

## 结构

```
app/src/main/java/com/tetris/classic/
├── TetrisGame.java     游戏逻辑：棋盘、方块、消行、计分
├── BoardView.java      棋盘绘制：方块、网格、消行粒子
├── NextView.java       下一个方块预览
├── SoundManager.java   音效合成与震动
└── MainActivity.java   界面与交互
```

游戏逻辑与绘制完全分离，`TetrisGame` 不依赖任何 Android View，可单独测试。

## 实现说明

音效通过 `AudioTrack` 用正弦/方波/三角/锯齿/噪声叠加低通滤波实时合成，没有音频文件，因此 APK 体积很小。粒子系统是简单的物理模拟，碎片带初速度、重力和旋转。

## License

MIT
