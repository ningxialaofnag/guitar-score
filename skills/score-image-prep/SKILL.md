---
name: score-image-prep
description: v2.1 S1 五线谱修图技能：把 PDF/PNG/JPEG 做质量门禁、小角度去斜、五线谱分系统、padding 裁图，输出 PageManifest 与确定性无损 PNG。用于大模型读谱前的准备；不调用模型、不改原图、不识别音符。
---

# score-image-prep · S1 修图技能（v21-s1-0.1）

## 何时用

拿到 PDF、PNG、JPEG 原始扫描/导出页，要在进入 S2 模型识别前判定「能不能读、切出哪些五线谱系统、每个系统对应原页什么位置」。只做确定性的图像几何与质量工作；**不读音符、不猜调号、不调用模型、不改原文件、不写产品曲库**。

## 一条命令

在仓库根目录：

```bash
python3 skills/score-image-prep/scripts/prepare_page.py \
  --input /abs/path/score.pdf \
  --output-dir /abs/path/out/s1-run1 \
  --page 1 --dpi 600
```

- PDF 可用 `--all-pages` 处理全书（与 `--page` 互斥）；单张 PNG/JPEG 只有第 1 页。
- JVM 宿主首次会自动 `./gradlew :tools:recognition-cli:installDist`；需要 JDK 17+。可用 `RECOGNITION_CLI` 指向已安装的 `recognition-cli`。
- Python 只做参数转发，不复制算法。唯一实现是 `core/recognition/.../preprocess/S1PagePreprocessor.kt`。
- 默认按 600dpi 渲染 PDF；降低 DPI 会改变 `render_dpi`，不能仍称 600dpi。图片的 `source.dpi` 仅在 PNG pHYs 或显式 `--dpi` 时给出，否则为 `null`。

## 产物与编号

```
<output-dir>/
  manifests/v21-s1-0.1/pNNN.manifest.json
  derived/v21-s1-0.1/pNNN/pNNN-sNN.png
```

- `page_index` 0 起，`page_id=pNNN`（三位）；系统 `system_id=pNNN-sNN`（从 s01 起），按从上到下 `order=1..N`。
- 每个裁图是 8-bit 灰度、无损 PNG（固定 stored-deflate，确定性字节）；`crop_sha256` 是对**最终写入的 PNG 字节**的 SHA-256。
- `source.file_hash` 是**输入原文件原始字节**的 SHA-256；`original_preserved` 恒 true。PDF 每页共用原 PDF 的哈希，`page_index` 指出页。
- 同版本旧产物已存在且字节相同 → 幂等返回；不同 → 拒绝覆盖。重处理请换输出目录或提升 `preprocess_version`，不覆盖旧证据。
- `stage_versions` 记录 `s1-page-geometry` 的版本与全量参数哈希、PNG 编码器版本。

## 固定步骤（参数集中在 `PreprocessConfig`）

1. **宿主解码**：PDF 按指定 dpi 渲染（PDFBox，灰度）；PNG/JPEG 解码后转 8-bit 灰度，透明像素合成到白底。原字节不动。
2. **质量度量**：亮度均值、暗/亮极值对比范围（max−min，初版）、拉普拉斯方差（清晰度），不破坏性二值化、不重压 JPEG。
3. **小角度估斜**：把暗像素投到行方向，粗/细搜索使行直方图尖峰最强的角度 θ；`|θ|<0.1°` 不重采样；`|θ|≤0.6°` 才允许去斜。
4. **行带检测**：去斜坐标中，每行墨迹覆盖 ≥ 页宽 12% 视为候选行带；相邻间隔在 6–40px 且偏离首间隔 ≤18% 的连续组才成谱表。
5. **只留五线谱**：恰好 5 行为五线谱系统；恰好 6 行为 TAB/六线谱，整组跳过并写 warning，绝不送进 S2；其他长度不成系统。
6. **裁系统**：横向按五条线共同墨迹范围加 `horizontal_padding_px=28`。纵向先从最上/最下谱线向上下做**有界内容扩展**：逐行看谱线横向范围内的墨迹，遇到连续空白（容忍约 0.75 个线距）停，最多扩 `max(4×padding, 8×线距)`；这样符头、符干、加线一并纳入，又不会吞掉相隔较远的标题/歌词/邻系统。最后上下再加 `system_padding_px=28`，夹在页内。裁图已经是去斜后的正立图。
7. **回投与留证**：`transform` 把裁图像素回投到原始页像素，公式见 `contracts/recognition/README.md`；`bbox_in_page` 是裁图四角回投后的外接框。写出 manifest 与 PNG。

## 配置初值（v21-s1-0.1，**待真实页标定，不是已测得门限**）

| 参数 | 初值 | 说明 |
|---|---|---|
| `target_render_dpi` | 600 | PDF 默认渲染 dpi |
| `min_page_width_px` / `min_page_height_px` | 600 / 800 | 低于则 `resolution` fail |
| `min_mean_luminance` | 40 | 更暗 → 过暗 reject |
| `min_contrast_range` / `blank_contrast_range` | 28 / 3 | max−min；≤3 属空白，3…27 过曝/低对比 reject |
| `min_sharpness_variance` | 40 | 拉普拉斯方差；低于 → 模糊/重影 reject |
| `ink_threshold` | 180 | 暗于该灰度算墨迹 |
| `staff_row_ink_coverage` | 0.12 | 候选行带最少墨迹覆盖 |
| `min_line_spacing_px` / `max_line_spacing_px` | 6 / 40 | 相邻谱线中心距范围 |
| `staff_gap_tolerance_ratio` | 0.18 | 间隔相对首间隔的允许偏差 |
| `system_padding_px` / `horizontal_padding_px` | 28 / 28 | 上下、左右 padding |
| `deskew_skip_below_deg` / `max_deskew_deg` | 0.1 / 0.6 | 不重采样阈值 / 可修正上限 |
| `angle_search_max_deg` / coarse / fine / final step | 3.0 / 0.08 / 0.02 / 0.005 | 估斜网格 |
| `max_systems_per_page` | 12 | 超出直接 reject |
| `min_system_height_px` | 40 | 保留参数（初版以线距与 padding 约束为主） |

> `backgroundNormalize` 是骨架预留字段：**0.1 初版未执行背景归一**；不得把本版说成已实现温和背景归一/对比。该能力与上表阈值在 V21-103 用真实清晰页做同图 A/B 后修订，并同步提升 `preprocessVersion`。

## 结果怎么读/下一步

- `quality.status="pass"`：`systems` 至少 1 个；只有这时把每个 `pass` 系统裁图和 manifest 交给 S2。`no_staff=false`。
- `quality.status="skipped"` 且 `no_staff=true`：空白页或找不到五线谱（或只有 TAB）；跳过不算失败，不送 S2，也不调用模型。
- `quality.status="reject"`：不下发 S2。读 `quality.checks[]` 里 `status="fail"` 项及 `warnings[]` 给用户白话原因：分辨不足、过暗、过对比不足/过曝、模糊/重影、倾斜超限、系统数超限。不得绕过 reject 直接把原图丢给模型。
- 调用方要检查 CLI 退出码与 stdout JSON `pages[].status`；退出码非 0 表示输入/宿主错误，不是质量 reject。
- 下游只能消费 manifest 中的 `crop_ref`、`crop_sha256`、`crop_size_px`、`transform`；不要自己重新估坐标。S2 行内 bbox 必须经 `PageGeometry.lineBoxToPage`（或其契约等价实现）回原页。

## A/B 与局限

- 当前只在合成谱（清晰双系统、0.4° 斜页、0.4°–3° 估斜、TAB 混排、空白/过暗/过曝/模糊）上单元测试；**真实清晰谱 15 页全部 pass、逐行坐标对原页、TAB 不混入的真实标定尚未完成（V21-103 待开）**。不得引用此版声称 15 页全通过。
- 初版限制：未做背景归一；只做小角度旋转，不做透视矫正；JPEG EXIF 方向未自动校正（请先导出已转正图片）；不自动检测缺角/遮挡；不把六线谱转成五线谱；只裁系统，不是最终 S2 证据裁图。
- 若要改阈值/算法：改 `PreprocessConfig` 与版本，重跑单测与固定页 A/B，记录前后 `crop_sha256`、系统数、失败项与参数哈希；不得只改文档让 threshold 看起来通过。
