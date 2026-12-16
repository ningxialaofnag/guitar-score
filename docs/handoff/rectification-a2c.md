# 整改 A-2c：放大左手圈内的 1–4（2026-12-16 用户反馈）

> 用户看图指出：左手圈号 ①②③④ 的**圈大小可以，但圈里的数字太小、根本看不清**；
> 品位数字大小是好的。本批只改圈内数字，不放大圈、不改品位数字、不改布局。

![A-2c 改前/改后对比](assets/rectification-a2c-fingering-before-after.png)

## 原因

- Bravura 的 `fingering0..9`（U+E880..U+E889）墨迹高度实测只有 **372–383 / 1000 em**
  （`CTFontGetBoundingRectsForGlyphs`，em=1000）。
- 旧 `RenderRules.finger_ring_digit_em_ratio = 0.78`：数字字号只取盒高（1.75 space）
  的 0.78 倍，再乘 0.383 的墨迹比，圈内数字实际墨迹约 **0.52 space**，而圈直径
  1.75 space——所以数字看起来只有一圈的约 30%。

## 改动

- `finger_ring_digit_em_ratio` 默认 **0.78 → 1.75**（只用于 SMuFL 音乐字体数字）。
  现在圈内数字墨迹约 `0.383 × 1.75 × 1.75 space ≈ 1.17 space`，接近品位数字高度，
  圈内上下仍有留白；圆环半径、线宽与位置都不变。
- 新增 `finger_ring_fallback_digit_em_ratio = 0.78`：没有音乐字体、退回正文字体时
  继续用旧比例（正文字体数字大写高度约 0.7 em，若乘 1.75 会撑出圈）。
- `RenderRules` 版本 `render-rules/1.4.0 → 1.5.0`；`contracts/`、`LayoutRules`、
  `ENGINE_VERSION` 均未改（这只改渲染，不改排版坐标/行高/分页）。

## 验证

- 新增 ui 测试 2 例：SMuFL 数字按 1.75 倍字号绘制；正文字体回退按 0.78 倍。
  `ui/jvmTest` 108→110；主仓 `jvmTest` 1633→**1635 项 0 失败**；三个工具模块
  **35 项 0 失败**；合计 **1670 项 0 失败**。
- 视觉回归：**33/33、0 px**；28 张含左手圈号的基线重出（圈直径不变、只有圈内
  数字变大），`12-rhythm`/`15-rhythm-rests`/`25-beam-stubs`/`28-pure-staff`/
  `32-tab-only` 5 张不变；基线 934,876→954,823 字节（单张 ≤200 KB）。
- iOS arm64 `compileKotlinIosArm64` 与 Android debug `assembleDebug` 均通过；
  本批代码只改 `ui` 渲染层。
- G0：A3 `1f74250`（3 文件/66 行）通过；A7 `bb8d600`（28 文件/0 行，图片不计）通过。

## 已知限制

- 本批只改了**六线谱/五线谱上的左手圈号**；品位数字、右手 pima、把位号字号不变。
- 1x 预览里数字已经接近圈的内缘，真机 2x 渲染会更细腻；未上 iPad 实机确认。
- 圆环直径/线宽保持原样（用户确认「圈大小还凑合」）。
- 没有音乐字体时的正文回退比例仍是旧的 0.78，没有按新比例验证像素。
