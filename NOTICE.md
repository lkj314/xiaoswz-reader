# 第三方与许可说明

## 冲浪阅读（xiaoswz-reader）

本项目以 **GPL-2.0** 发布，完整许可证见根目录 `LICENSE`。

## 立体书架的视觉与几何参考

`app/src/main/java/com/xiaoswz/reader/ui/shelf/ShelfLabScreen.kt` 的立体书架效果，
参考了开源项目：

- **Wenku8_Flutter**（轻小说文库 Flutter 客户端）
  https://github.com/mikufoxxx/Wenku8_Flutter
  许可证：GPL-2.0

其中沿用了该项目的以下**几何与排版思路**（在 Kotlin/Compose 上重新实现）：

- 统一的深度向量投影（`depthX = 0.66`, `depthY = -0.30`）；
- 书脊厚度 `spineFor(width) = clamp(width * 0.043, 14, 18)`、步距 `spine + 11`；
- 书页深度 `coverFor(width) = clamp(width * 0.32, 100, 128)`、书体高度公式；
- 竖向弧形排布 `railY(d) = d * 2.5 + d² * 0.45`，以及聚焦书本的抽出位移 `origin(cover, height, weight)`；
- 「封面 / 书脊 / 顶面」三面体绘制与明暗分层。

代码为独立重写，未逐行复制其 Dart 实现；但因思路与常量直接来自上述项目，
本项目因此沿用 **GPL-2.0** 许可。
