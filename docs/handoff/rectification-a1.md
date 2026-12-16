# 整改 A-1：相对线宽/字号基线（2026-12-16）

> 依据用户《古典吉他智能谱务系统·整改手册》A-1。范围只动 core/layout 规则与视觉基线；
> 不改 `contracts/`、不改 `UserLibrary`。计划与当前状态见
> [整改计划](../rectification/PLAN.md)、[执行手册](../rectification/README.md)。

## 落地值

| 项 | 整改前 | 整改后 | 说明 |
|---|---:|---:|---|
| 五线谱线宽 | 0.085 ss | **0.125 ss** | 1/8 ss |
| 符干宽 | 0.10 ss | **0.125 ss** | 1/8 ss |
| 小节线宽 | 0.12 ss | **0.125 ss** | 与谱线同宽 |
| 符梁厚 | 0.50 ss | 0.50 ss | 原值已达标 |
| 符头排版盒 | 0.95 × 1.18 ss | **1.00 × 1.20 ss** | 实际墨迹仍由 Bravura 4 ss em 绘制 |
| 附点直径 | 0.36 ss | **0.50 ss** | 半径 0.25 |
| 文字 em | 1.30 ss | **1.75 ss** | 品位数字/圈号/pima 共用；大写实际高约 1.2–1.26 ss |
| 文字字符估算宽 | 0.62 ss | **0.84 ss** | 随字号同比 |
| 六线谱弦距 | 2.00 ss | **2.40 ss** | ≥1.8 × 数字实际高（约 1.23） |
| system 下留白 | 2.0 ss | **2.5 ss** | 给 TAB 节奏/更大字形留出空间 |
| 演奏模式谱线间距 | 2.88 mm | 2.88 mm | 已满足 ≥2.5 mm |
| H/P/sl. 技法字母 em | 1.30 ss | 1.30 ss | 单独保留；放大到 1.75 会超出弧带 |

规则版本 `layout-rules/1.22.0`，引擎 `layout-engine/0.34.0`。

## 一起修掉的两个几何问题

1. **半线粗没算进中间带**：ABOVE_TAB 的上界是 `staff_bottom + staff_line/2`。A-1 把谱线
   从 0.085 加到 0.125 后，4 个标记（2 圈 + 2 pima）正好被这 0.0625 ss 挤掉一个。
   已在 `VerticalSpacing` 与 `SystemVerticalExtents` 的 gap 需求里加入半线粗。
2. **浮点边界被误判为重叠**：`top - height` 与音符头盒底可能差 1e-14，
   `VerticalAvoidance.overlaps` 因此把「正好错开一个字高」当成碰撞，再丢一个 pima。
   重叠判断现带 `EPSILON`，边界相接仍算不重叠。

## 影响

- 竖屏整页容量（1032×1282.4，200 小节/每行 8 小节）：A-1 前每页 6 行，现为 **5 行**。
  这是为了让数字/圈号/谱线真的看得清而主动接受的代价；整页变高、页数变多，横向断行
  与 `event_x` 不变。
- 旧视觉基线 **31 张全部重出**（0.085 线宽/0.95 符头/2.0 弦距的旧图已不适用）。
- `TabArcGlyphTest`/`LayoutAvoidanceTest`/`VerticalZonesTest` 的旧断言按新几何更新；
  其中垂直避让的拥挤列从「丢 1 个 pima」变为「2 圈 + 2 pima 全放下」。

## 证据

- 全仓 `jvmTest`：**1618 项 0 失败**（core/layout 291、core/musicxml 92、ui 104、
  ios/app 287）。
- 视觉回归：**31/31，0 px**；基线 692 → 828 KB（单张仍 ≤200 KB）。
- iOS arm64 `compileKotlinIosArm64` 通过；Android debug `assembleDebug` 通过
  （需 `ANDROID_HOME=$HOME/Library/Android/sdk`）。
- 前后对比：[A-1 前后对比图](assets/a1-typography-before-after-2026-12-16.png)。
- 视觉基线目录：[core-test/visual/baseline](../../core-test/visual/baseline/)。

## 已知限制 / 后续

- 符头实际墨迹没有额外超过 Bravura 标准 1 ss；本次改的是排版盒与线宽/数字/圈号。
  若仍嫌小，走 B-1 的整页/按宽/100% 缩放与演奏模式 2.88 mm。
- 圈号盒现与文字同高（1.75 ss）；按「圈内数字 em」算约 1.3 倍关系，按「品位数字实际
  高」算略大于 1.3 倍，取更易看清的一侧。
- 视觉基线仍按 **FULL** 标注生成，图中仍有左手圈号/pima；A-5 的默认显示策略（pima 默认
  关闭、左手圈号在中间带）在下一批处理。
- 本批没有 iPad 界面截图；`10-performance` 是渲染层基线图。B-2/B-3 做交互时补实机/
  模拟器截图。
- Android 只验证 debug 构建；未安装新包，未重新点验 Android 端。
