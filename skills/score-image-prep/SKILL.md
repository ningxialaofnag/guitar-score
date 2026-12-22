---
name: score-image-prep
description: v2.1 S1 五线谱修图技能（v21-s1-0.2）：把 PDF/PNG/JPEG 做质量门禁、小角度去斜、五线谱分系统与 TAB 排除、padding 裁图，输出 PageManifest 与确定性无损 PNG。用于大模型读谱前的准备；不调用模型、不改原图、不识别音符。
---

# score-image-prep · S1 修图技能（v21-s1-0.2）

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
  manifests/v21-s1-0.2/pNNN.manifest.json
  derived/v21-s1-0.2/pNNN/pNNN-sNN.png
```

- `page_index` 0 起，`page_id=pNNN`（三位）；系统 `system_id=pNNN-sNN`（从 s01 起），按从上到下 `order=1..N`。
- 每个裁图是 8-bit 灰度、无损 PNG（固定 stored-deflate，确定性字节）；`crop_sha256` 是对**最终写入的 PNG 字节**的 SHA-256。
- `source.file_hash` 是**输入原文件原始字节**的 SHA-256；`original_preserved` 恒 true。PDF 每页共用原 PDF 的哈希，`page_index` 指出页。
- 同版本旧产物已存在且字节相同 → 幂等返回；不同 → 拒绝覆盖。重处理请换输出目录或提升 `preprocess_version`，不覆盖旧证据。
- `stage_versions` 记录 `s1-page-geometry` 的版本与全量参数哈希、PNG 编码器版本。v0.2 默认参数哈希为 `71bf771705cb87b6c7e820398d347d5c0ce5423c1eeaef70e199783570a6219b`（改任何阈值都会变）。

## 固定步骤（参数集中在 `PreprocessConfig`）

1. **宿主解码**：PDF 按指定 dpi 渲染（PDFBox，灰度）；PNG/JPEG 解码后转 8-bit 灰度，透明像素合成到白底。原字节不动。
2. **质量度量**：亮度均值、暗/亮极值对比范围（max−min）、拉普拉斯方差（清晰度），不破坏性二值化、不重压 JPEG。
3. **小角度估斜**：把暗像素投到行方向，粗/细搜索使行直方图尖峰最强的角度 θ；`|θ|<0.1°` 不重采样；`|θ|≤0.6°` 才允许去斜。
4. **谱线行带（v0.2 标定）**：去斜坐标中，每行只累计**长度 ≥ 页宽 10% 的连续墨迹**（过滤密集符杠/符干短横）；覆盖 ≥70% 页宽的才算候选线。相邻线距 6–40px、且相对首线距偏差 ≤25% 的连续组才成谱表（真实印刷 600dpi 有 29/30/33px 的整数栅格差）。
5. **只留五线谱**：候选组恰好 5 行 → 五线谱系统；恰好 6 行 → 旧口径 TAB 整组跳过并写 warning；其他长度不成系统。
6. **TAB 下沿护栏（v0.2 标定）**：
   - 整页原始墨迹投影中，找 ≥4 条线距 38–60px、相对首距偏差 ≤22% 的等距长横线（TAB 线距约 46px，大于五线谱上限 40，不会进第 4 步）；候选带用 0.35 弱覆盖，强线覆盖门槛 0.55。
   - 以检出的 TAB 顶线为锚向上走墨迹行段：与顶线相隔 ≤2px 视为相接，同一「TAB 标注簇」内行段间空白 ≤18px 继续上卷，得到品位数字/扫弦箭头等标注的簇首行。
   - 裁图下沿 = `min(TAB 标注簇首行, 五线谱本体最末墨迹 + system_padding_px)`；本体内容（力度、踏板线、P.M.、低音/符干/符杠等）保留到该上限，TAB 六线、品位数字、扫弦箭头不进系统图。
   - 判断五线谱本体最末墨迹时跳过左端约 1.3 个线距的括线带，否则左下括线从五线谱连到 TAB，会把下沿一路拖进 TAB。
7. **裁系统**：横向按五条线共同墨迹范围加 `horizontal_padding_px=28`。上沿从最上谱线向上做有界内容扩展：逐行看谱线横向范围内的墨迹，遇到连续空白（容忍约 0.75 线距）停，最多扩 `max(4×padding, 8×线距)`，加 padding 后纳入上方符头/加线/文字。裁图已经是去斜后的正立图。
8. **回投与留证**：`transform` 把裁图像素回投到原始页像素，公式见 `contracts/recognition/README.md`；`bbox_in_page` 是裁图四角回投后的外接框。写出 manifest 与 PNG。600dpi 整页坐标用 Double/Long 舍入，禁止 Int 舍入（会饱和到 2147.483647）。

## 配置（v21-s1-0.2，按真实 15 页清晰样本标定）

| 参数 | 值 | 说明 |
|---|---|---|
| `target_render_dpi` | 600 | PDF 默认渲染 dpi |
| `min_page_width_px` / `min_page_height_px` | 600 / 800 | 低于则 `resolution` fail（沿用初值，真实坏样本未标定） |
| `min_mean_luminance` | 40 | 更暗 → 过暗 reject |
| `min_contrast_range` / `blank_contrast_range` | 28 / 3 | max−min；≤3 属空白，3…27 过曝/低对比 reject |
| `min_sharpness_variance` | 40 | 拉普拉斯方差；低于 → 模糊/重影 reject |
| `ink_threshold` | 180 | 暗于该灰度算墨迹 |
| `staff_row_ink_coverage` | **0.70** | 只对长连续墨迹的行投影；候选谱线行最少覆盖 |
| `staff_line_min_run_ratio` | **0.10** | 连续墨迹最短长度 / 页宽 |
| `min_line_spacing_px` / `max_line_spacing_px` | 6 / 40 | 五线谱相邻线中心距 |
| `staff_gap_tolerance_ratio` | **0.25** | 相对首间隔的允许偏差 |
| `tab_guard_row_ink_coverage` | **0.55** | TAB 强线覆盖门槛 |
| `tab_guard_line_spacing_min_px` / `max_px` | **38 / 60** | TAB 线距范围（600dpi） |
| `tab_guard_spacing_tolerance_ratio` | **0.22** | TAB 等距容差 |
| `tab_guard_min_lines` | **4** | 至少几条等距长横线才认 TAB |
| `tab_guard_top_weak_coverage` | **0.35** | 顶线被数字打断时的候选弱阈值 |
| `tab_artifact_touch_gap_px` / `join_gap_px` | **2 / 18** | 标注簇与顶线相接 / 簇内行段合并的空白容差 |
| `system_padding_px` / `horizontal_padding_px` | 28 / 28 | 上下、左右 padding |
| `deskew_skip_below_deg` / `max_deskew_deg` | 0.1 / 0.6 | 不重采样阈值 / 可修正上限 |
| `angle_search_max_deg` / coarse / fine / final step | 3.0 / 0.08 / 0.02 / 0.005 | 估斜网格 |
| `max_systems_per_page` | 12 | 超出直接 reject |
| `min_system_height_px` | 40 | 保留参数（当前以线距与 padding 约束为主） |
| `background_normalize` | **false** | 未实现，保留字段并显式关闭 |

> v0.1 → v0.2 只改了行带投影/线距容差/新增 TAB 护栏，并把未实现的 `backgroundNormalize` 默认关闭。**未实现温和背景归一/对比增强、透视矫正、EXIF 方向自动校正、遮挡/缺角检测、JPG 重采样**；不得宣称已实现。

## 结果怎么读/下一步

- `quality.status="pass"`：`systems` 至少 1 个；只有这时把每个 `pass` 系统裁图和 manifest 交给 S2。`no_staff=false`。
- `quality.status="skipped"` 且 `no_staff=true`：空白页或找不到五线谱（或只有 TAB）；跳过不算失败，不送 S2，也不调用模型。
- `quality.status="reject"`：不下发 S2。读 `quality.checks[]` 里 `status="fail"` 项及 `warnings[]` 给用户白话原因：分辨不足、过暗、对比不足/过曝、模糊/重影、倾斜超限、系统数超限。不得绕过 reject 直接把原图丢给模型。
- 调用方要检查 CLI 退出码与 stdout JSON `pages[].status`；退出码非 0 表示输入/宿主错误，不是质量 reject。
- 下游只能消费 manifest 中的 `crop_ref`、`crop_sha256`、`crop_size_px`、`transform`；不要自己重新估坐标。S2 行内 bbox 必须经 `PageGeometry.lineBoxToPage`（或其契约等价实现）回原页。

## A/B 与局限

- 真实 15 页 A/B（清晰印刷、600dpi，原 PDF 经 CLI 直接跑）：v0.1 仅 pass 6/15、切出 7 个系统；v0.2 终版 pass **15/15**、切出 **63 个系统**、检出并排除 **63 个 TAB 区域**；15 份 manifest 经 draft 2020-12 校验 0 错误，63 张裁图哈希/尺寸/回投一致。完整口径、中间态对照与逐页表见 `docs/recognition-v2.1/S1-CALIBRATION.md` 与 `evidence/v21-103/`。
- 标定只覆盖这一本 15 页、清晰正立印刷谱。**没有**覆盖拍照透视、阴影、倾斜、模糊、低对比真实样张，也没有纯五线谱、纯 TAB、多声部多谱表、歌词/和弦图的真实样本；合成单元测试仍承担这些边界的功能覆盖。质量门阈值未在坏样本上重标，不能称全场景已标定。
- 当前只裁五线谱系统，不是最终 S2 证据局部裁图；不调用模型、不识别音高，不声称 K1–K6 或整本通过。
- 若要改阈值/算法：改 `PreprocessConfig` 与 `preprocessVersion`，重跑单测、跨平台编译与固定真实页 A/B，记录前后 `crop_sha256`、系统数、失败项与参数哈希；不得只改文档让 threshold 看起来通过。
