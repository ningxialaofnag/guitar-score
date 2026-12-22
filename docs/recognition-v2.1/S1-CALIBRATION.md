# S1 阈值标定与 A/B（V21-103）

> 2026-12-22 · 版本 `v21-s1-0.2` · 状态：**V21-103 完成（限本报告样本与口径）**
> 本报告只说明 S1「清晰印刷谱、裁出五线谱系统、排除 TAB」这一阶段；不表示 S2–S5、K1–K6 或整本验收通过。

## 1. 样本与可复现命令

- 样本：`~/Downloads/古典吉他谱全集/彝族舞曲（杨雪霏版）.pdf`，共 15 页，全部纳入，未挑选页。
- 原 PDF SHA-256：`36f29a89b7d1cbfb741156110353855701d40c02a328da0f703181042bf370b1`。
- 每一页是「一行五线谱 + 下方六线 TAB」的古典吉他谱；顶部有标题/速度，谱间有力度、踏板线、P.M.、左右手指法等。

正式证据是 **原 PDF 直接经产品 CLI（PDFBox 600dpi 灰度）** 一次跑完 15 页：

```bash
export JAVA_HOME=/Users/kevin/tools/jdk-21.0.2.jdk/Contents/Home
./gradlew :tools:recognition-cli:installDist
tools/recognition-cli/build/install/recognition-cli/bin/recognition-cli prepare \
  --input "$HOME/Downloads/古典吉他谱全集/彝族舞曲（杨雪霏版）.pdf" \
  --all-pages --dpi 600 --output-dir <输出目录>
```

另用 PyMuPDF 独立渲染 600dpi 灰度 PNG（4959×7017）逐页再跑一遍，用于叠加图目检与逐张裁图哈希核对。两路结果的系统数/顺序/TAB 数相同，bbox 边界仅相差 ≤1px（两个光栅引擎的取整差）：

```python
import fitz
d = fitz.open(pdf_path)
for i, page in enumerate(d):
    page.get_pixmap(dpi=600, colorspace=fitz.csGRAY, alpha=False).save(f"p{i+1:03d}-gray.png")
```

## 2. A/B 结果（同一 15 页）

| 轮次 | 处理口径 | pass 页 | skipped | 系统数 | TAB 隔离 | 结论 |
|---|---|---:|---:|---:|---|---|
| A：基线 `v21-s1-0.1` | 整行墨迹覆盖 ≥12%、线距容差 18%；无 TAB 护栏 | 6 | 9 | 7 | 未实现 | 真实密集符杠/短线干扰行带，漏掉多数系统，不能用于真实谱 |
| B：候选（未入库中间态，仅调行带投影） | 只累计长连续墨迹段 + 高覆盖候选 + 容差 25% | 15 | 0 | 63 | 9 张裁图含 TAB 标注，其中 8 张含 TAB 顶线及以下 | 切行数量对了，但下沿延伸被左侧括线桥接到 TAB，不合格 |
| C：终版 `v21-s1-0.2` | B 的行带检测 + TAB 等距长线护栏 + TAB 标注簇边界 | **15** | **0** | **63** | **63 个 TAB 区域全部从系统图下沿排除** | 本样本通过 |

A 中 pass 的 6 页是 PDF 第 4、7、8、12、13、14 页（系统数 1、2、1、1、1、1）。B 只是同一候选版本内的调试中间态，从未提交/发布；只作对照，不把其输出当结果。C 的 15 页全部为 `quality.status="pass"`、`no_staff=false`，无 reject。

### 逐页（终版 C，直接 PDF 路）

| PDF 页 | manifest page_id | 状态 | 五线谱系统 | 检出 TAB 区域 |
|---:|---|---|---:|---:|
| 1 | p000 | pass | 4 | 4 |
| 2 | p001 | pass | 4 | 4 |
| 3 | p002 | pass | 4 | 4 |
| 4 | p003 | pass | 4 | 4 |
| 5 | p004 | pass | 4 | 4 |
| 6 | p005 | pass | 4 | 4 |
| 7 | p006 | pass | 4 | 4 |
| 8 | p007 | pass | 4 | 4 |
| 9 | p008 | pass | 4 | 4 |
| 10 | p009 | pass | 4 | 4 |
| 11 | p010 | pass | 5 | 5 |
| 12 | p011 | pass | 5 | 5 |
| 13 | p012 | pass | 4 | 4 |
| 14 | p013 | pass | 5 | 5 |
| 15 | p014 | pass | 4 | 4 |

合计 63 个系统，与逐页检出的 63 个 TAB 区域一一对应（每个五线谱系统下方各有一组 TAB）。

## 3. 相对 0.1 的改动

| 参数/行为 | 0.1 | 0.2 终版 | 依据 |
|---|---:|---:|---|
| `preprocessVersion` | v21-s1-0.1 | **v21-s1-0.2** | 输出几何变化，旧版本产物不覆盖 |
| `backgroundNormalize` 默认 | true（但未实现） | **false** | 未实现就不默认宣称执行；保留字段 |
| `staffRowInkCoverage` | 0.12 | **0.70** | 0.2 改为统计行内 ≥`staffLineMinRunRatio` 页宽的长连续墨迹，过滤短符杠/符干；真实谱线约 97% 页宽 |
| `staffGapToleranceRatio` | 0.18 | **0.25** | 600dpi 整数栅格让真实同谱表线距在 29/30/33px 间交替，18% 会拆散 |
| `staffLineMinRunRatio` | 无 | **0.10** | 长连续墨迹最短占页宽比例；短横块不参与谱线行候选 |
| `tabGuardRowInkCoverage` / 线距范围 / 容差 | 无 | **0.55 / 38–60px / 0.22** | 真实 TAB 线距约 41–46px@600dpi，6 条等距长横线 |
| `tabGuardMinLines` / `tabGuardTopWeakCoverage` | 无 | **4 条 / 0.35** | 顶线可能被品位数字打断，弱阈值保留候选；至少 4 条即形成 TAB 护栏，正常为 6 条 |
| `tabArtifactTouchGapPx` / `tabArtifactJoinGapPx` | 无 | **2 / 18px** | 以 TAB 顶线为锚向上聚合品位数字/扫弦箭头标注簇；更远的力度/踏板/P.M. 不误碰 |
| 参数哈希 `stage_versions[].params_hash` | — | `71bf771705cb87b6c7e820398d347d5c0ce5423c1eeaef70e199783570a6219b` | 同一份 `PreprocessConfig` 的 SHA-256，写入每份 manifest 的 `stage_versions` |

未改动并沿用 0.1 的阈值：`inkThreshold=180`、`minLineSpacingPx/maxLineSpacingPx=6/40`、`systemPaddingPx/horizontalPaddingPx=28`、`minMeanLuminance=40`、`minContrastRange=28`、`blankContrastRange=3`、`minSharpnessVariance=40`、`minPageWidth/Height=600/800`、去斜阈值/网格、`maxSystemsPerPage=12`。**这 15 页都是清晰、正立、无遮挡印刷页，所以只证明了切行/阈值候选集在这批图上成立；并未用真实过暗、模糊、倾斜、拍照透视样张重新标定质量门。**

## 4. 0.2 的两段关键修正

1. **行带投影只认长连续墨迹**：`lineProfile` 不再累计整行所有暗像素，而是只累计长度 ≥ 页宽 10% 的连续墨迹段，再要求覆盖 ≥70%。真实拨弦谱中密集符杠/符干造成整行暗像素很多，0.1 把短横块误作谱线或令阈值失真；过滤后 15 页都能分出 4/4/…/5 个系统。
2. **TAB 护栏不靠线距分组**：真实 TAB 线距约 46px，大于五线谱线距上限 40px，旧 `classifyRuns` 的「6 行组」认不出它。新增独立的 TAB 候选：整页墨迹投影中找 ≥4 条、线距 38–60px 且相对首距偏差 ≤22% 的等距长横线。以顶线为锚向上聚类被品位数字/扫弦箭头打断的行段，得到「TAB 标注簇首行」；裁图下沿取 `min(簇首行, 五线谱本体最末墨迹 + padding)`。同时，判断五线谱本体内容时跳过左端约 1.3 个线距的括线带，避免括线把上下谱表连成一片、把下沿一路拖进 TAB。

## 5. 证据与校验

证据目录：`docs/recognition-v2.1/evidence/v21-103/`

| 文件 | 内容 |
|---|---|
| `pages.tsv` | 15 页：状态、系统数、渲染灰度 PNG 哈希、参数哈希、检出 TAB 区域数 |
| `systems.tsv` | 63 个系统：逐张 bbox、裁图宽高、线距、`crop_sha256` |
| `page-manifests/pNNN.manifest.json` | 终版 15 份 manifest（逐页 PNG 路；页内 `page_id=p000`，对应样品第 N 页） |
| `direct-pdf-pages.tsv` | 原 PDF 直接经 CLI 的 15 页结果（`page_id=p000..p014`） |
| `overview-1.jpg` ~ `overview-3.jpg` | 15 页原图叠加红色系统框的逐页缩略图（目检用） |
| `tab-boundaries.jpg` | 下沿收紧的系统裁图底边条（踏板线、P.M.、力度、符杠等保留，TAB 数字/顶线/箭头排除） |

校验（2026-12-22 实跑）：

- `Draft202012Validator` 校验 15 份终版 manifest：**0 错误**。
- 63/63：`source.file_hash` 等于原 PDF/PNG 字节 SHA-256；`crop_sha256` 等于磁盘 PNG 字节；PNG 尺寸等于 `crop_size_px`；`bbox_in_page` 与 `transform`、裁图宽高一致。
- 63/63：裁图下沿严格位于对应 TAB 标注簇首行之前（每份 manifest 有「已识别 N 个 TAB 区域并从系统图下沿排除」警告）；逐张底边条目检未发现 TAB 线、品位数字或扫弦箭头残留，同时保留踏板线、P.M.、力度、左右手指法、加线/符干等五线谱本体内容。
- 单元测试：`:core:recognition:jvmTest` **28 tests / 0 failed / 0 skipped**（新增 1 项 TAB 夹逼：含贯穿括线、踏板线、六条 TAB 线、紧贴顶线的品位数字块，断言踏板线保留、TAB 数字/线被排除）；`:tools:recognition-cli:test` **1/1**（新增 600dpi 页坐标 JSON 舍入回归，修 `roundToInt` 在 >2147 饱和的问题）。
- 编译：`:core:recognition:compileKotlinIosArm64`、`:core:recognition:compileKotlinIosSimulatorArm64`、`:core:recognition:compileAndroidMain`、根任务 `checkCoreDependencies` 均通过。

复跑校验要点：`prepare` 的成功看退出码 0 与 stdout JSON `ok=true/pages[].status`；`reject`/`skipped` 不是宿主错误；同版本同输出目录不可覆盖旧产物，重跑请换目录。

## 6. 如实保留的局限（不得外推）

- 只标定了这一本 15 页、600dpi、清晰正立印刷谱；**没有**覆盖拍照透视、阴影、倾斜、模糊、缺角、低对比真实样张，也没有做多种 DPI/扫描仪的泛化矩阵。表中未改质量门阈值仍属初始值，不能称为「已全场景标定」。
- 样本每页都是「五线谱一行 + TAB 六行」；没有独立五线谱、纯 TAB 页、多声部多谱表、简谱混排、歌词/和弦图等真实样本。合成单元测试仍承担这些边界的功能覆盖，不等于真实标定。
- 未实现背景归一/对比增强（默认关闭）、透视矫正、EXIF 方向自动校正、遮挡检测；本版只做无损 PNG 与确定性几何裁切，不调模型、不算音高、不声称 K1–K6 或整本准确率。
- 目检是助手对 15 页叠加图与裁图底边条的逐页查看 + 程序边界核对，不是外部专家标注或独立 OCR 真值。若后续 S2 在校对中发现裁切问题，按缺陷台账登记，不在本阶段改路线。
