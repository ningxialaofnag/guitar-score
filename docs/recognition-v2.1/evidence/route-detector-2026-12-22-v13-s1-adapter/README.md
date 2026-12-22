# v2.3 · S1 → 本地符号检测适配器（仍非产品 S2）

2026-12-22。范围：把 **S1 真正产出的 PageManifest/系统裁图** 接到本地检测器，并投影为冻结 `LineResult`；证明「S1 → 本地检测 → 严格契约」有可执行路径。仍是研究宿主适配器，**不是**置信度已标定的产品 S2，不是 S3/S4/S5 产品闭环，也不是 K1–K6。

## 1. 本轮新增

`run_s1_local_adapter.py` 只读 S1 CLI 输出目录：

- 核对每个系统的 `system_id`、`crop_size_px`、`crop_sha256`；不改原图或原清单。
- 从 S1 裁图找五条连续谱线，取 `lineSpacingPx` 约束的最优五线组合，不沿用页外坐标。
- 为检测器生成 **2380px 宽、INTER_AREA** 的派生裁图与 `meta.json`；调用现有 `v12/run_v12.py`。真值只在调用者提供时用于 v12 的页级汇总，**不进候选投影输入**。
- 把 v12 候选按原顺序投影为冻结 `LineResult`，每个文件绑定**原始 S1 裁图 SHA-256**；bbox 归一化；`review=true` 写为每事件 `Uncertainty(kind="ambiguous")`。
- 未识别字段不伪造：只给音高子集；`clef/key/time` 与单桶 `measure.number=0` 是 schema 必填占位，warnings 明写 `key_time_clef_placeholders_not_claims`；节奏/声部/文字等可为空字段保持 null/占位；`confidence` 取检测器局部 `det_conf`（无分数为 0），**不是已标定的“音高正确概率”**。

## 2. 关键发现：检测器对输入像素尺度敏感

同一页 `p000`（《彝族舞曲》第 1 页）、同一套 S1 裁图和同一 v12 检测/后处理，只改检测器输入宽度：

| 检测器输入 | 真值 | 候选 | 命中 | 召回 | 精确率 | review |
|---|---:|---:|---:|---:|---:|---:|
| 直接喂 S1 600dpi 原始宽 4885px | 173 | 165 | 165 | 95.376% | 100.000% | 0 |
| **2380px INTER_AREA 派生图（适配器采用）** | 173 | 173 | 173 | **100.000%** | **100.000%** | 0 |

直接喂宽图时第 3 系统密集三连音段丢了 8 个音（都在谱内部，不是被裁图边界切掉）；仅做 2380px 派生缩放即恢复 173/173。控制记录见 `artifacts/normalization-control.json`。这只证明**该检测器要在其研究输入的像素尺度上运行**，不是对任意输入都成立的通用规则；不许把这张已见页的 100% 当泛化。

## 3. 全 15 页实跑（《彝族舞曲》，已见页）

S1 `prepare --all-pages`：**15/15 pass、63 个系统**，与 V21-103 标定账一致（`artifacts/s1-prepare-summary.json`）。

适配器：**63 份 LineResult、3159 个音高事件、79 个 review 不确定**。冻结 JSON Schema draft 2020-12：63/63 通过（`artifacts/schema-validation.json`）。

v12 自己的页级音高序列统计（S1 派生检测，非新盲测）：

| 页 | 真值 | 候选 | 命中 | 召回 | 精确率 |
|---|---:|---:|---:|---:|---:|
| 全部 15 页 | 3151 | 3159 | 3145 | **99.810%** | **99.557%** |

未达每页 100% 的页：p2 召回100%/精确率99.248%；p3 99.605%/99.605%；p6 99.301%/100%；p11 100%/96.212%；p12 99.573%/98.729%；p13 99.424%/99.711%；p14 99.749%/99.749%；p15 100%/99.432%；其余 7 页双100%。仍**不是**产品端到端。

严格契约口径（现有 `recognition-cli score-pitch`，把 `<0.6` 或 review 事件单列，不能与上面页级序列分互换）：

- **第 1 页 4 系统**：4/4 严格可读，invalid 0、未跑 0；`matched=164, wrong=0, missing=0, extra=0, uncertain=9`，`exact_definite_systems=2/4`。这 173 音序列在页级是 173/173，但 9 个事件检测置信低于冻结 0.6 门限，所以不是 173 个“确定正确”。证据 `artifacts/page1-strict-parser-score.json`、`artifacts/line-results/`。
- 本轮没有给全 63 系统造一份新真值拆分；63 份的是 schema/严格解析形状校验，不能把页级 99.810%/99.557% 写成严格确定正确率。

**时间**（`artifacts/timing.json`：预切 S1 派生 PNG→v12 检测/读数/后处理页循环）：逐页 **3.586–6.701s、中位 4.617s、15 页合计 69.050s、15/15 <60s**；不含 S1 PDF 栅格化/切行、模型首次加载/预热，也不是 UI/MusicXML/产品耗时。3 页级 review 数等见 `summary.json`；时间不是 iPad 性能验收。

## 4. Sor 六页诊断：暴露 S1 默认 DPI 适配缺口

把已见 Sor 六页切片 PDF（原书 13,14,15,17,18,19）交给当前 S1 CLI：

- **默认 600dpi：6/6 页 `skipped, systems=0`，0 个系统进 S2**（`/tmp` 诊断未入正式账；见缺陷 D-046）。500dpi 诊断下 S1 正常切出 **6/6 pass、35 个系统**，实际 `lineSpacingPx=34.50–34.75`；按同页等比到 600dpi 约 41.4–41.7px，超过 S1 `PreprocessConfig.maxLineSpacingPx=40`。这解释了默认 600dpi 的拒收；本轮**不改 S1 阈值/配置**。
- **500dpi 仅作诊断，不是产品通过路径**：适配器 35/35 系统、1104 个音高事件、79 个 review 不确定；冻结 `score-pitch` 35/35 严格可读，invalid 0、未跑 0；页级音高序列 **1101/1107=99.458% 召回、1101/1104=99.728% 精确率**；严格契约 `matched=1005, missing=3, wrong=3, uncertain=96, exact_definite_systems=5/35`。这些页在 v12 已经看过，**不是新盲测**；严格确定正确没有提高，不能把 99.458% 当 K1/K6 通过。摘要见 `artifacts/sor-500dpi-diagnostic/`。

## 5. 边界与下一步

- 这是**本地研究宿主**适配器：依赖仓库外的 Copisteria/copista-28m + evidence-2m 权重/运行时和 Python/OpenCV；尚未变成三端可携带的 `SystemRecognizer`，未改 `core/recognition`、契约、产品识别开关或 KMP 依赖。
- 置信度仍是 detector-local 分数；79 review 和 strict `uncertain` 不等价；未做错误概率标定，也未证明“少量人工修正”的工作量。未接真实 S3 全字段/规则路由；占位 clef/key/time/小节/空时值不能当作 S3 有效输入。
- **本轮新登记**：D-046（S1 600dpi 默认流程拒收紧密排版的 Sor 六页；只登记未修）。输入尺度敏感是适配器必须保留的归一化步骤，记在本报告与 `normalization-control.json`，未改检测器/阈值。
- **下一轮计划项**：把该适配器收敛成正式宿主组件边界（本地检测调用契约、版本/哈希、失败/缓存键），在**未用印刷版或真实扫描**上验证；先与用户确认 S1 600dpi 适配缺口的处理顺序/阈值方案，期间只做不越界的接入与证据工作，不改路线或宣称验收。

## 6. 复现

```bash
export JAVA_HOME=/Users/kevin/tools/jdk-21.0.2.jdk/Contents/Home
PDF="$HOME/Downloads/古典吉他谱全集/彝族舞曲（杨雪霏版）.pdf"
rm -rf /tmp/r5-s1-all /tmp/r5-adapter-work
tools/recognition-cli/build/install/recognition-cli/bin/recognition-cli prepare \
  --input "$PDF" --all-pages --output-dir /tmp/r5-s1-all > /tmp/r5-s1-all-summary.json

V13=docs/recognition-v2.1/evidence/route-detector-2026-12-22-v13-s1-adapter
/Users/kevin/Documents/musvit-eval/copisteria/.venv/bin/python "$V13/run_s1_local_adapter.py" \
  --s1-dir /tmp/r5-s1-all --work-dir /tmp/r5-adapter-work \
  --out-dir /tmp/r5-adapter-out \
  --detector-runner docs/recognition-v2.1/evidence/route-detector-2026-12-22-v12/run_v12.py \
  --truth "$HOME/Documents/彝族舞曲逐音终稿-r218/final-notes.json"
```

省略 `--truth` 时适配器传不存在的临时 truth 给 v12（v12 只在文件存在时打分），不把真值用于候选投影。第 1 页严格评分：

```bash
mkdir -p /tmp/r5-p1-results
cp "$V13/artifacts/line-results"/p000-s*.json /tmp/r5-p1-results/
tools/recognition-cli/build/install/recognition-cli/bin/recognition-cli score-pitch \
  --truth docs/recognition-v2.1/evidence/v21-202/truth-p001.json \
  --results-dir /tmp/r5-p1-results
```

## 7. 收尾

- 计划出处：`ROUTE-v2.3-SYMBOL-DETECTOR.md` §18 下一轮“宿主侧本地检测适配器”；`IMPLEMENTATION-PLAN.md` 2026-12-22 v12→冻结桥接后的下一项。
- 完成项：可运行 S1→本地检测→冻结 LineResult 适配器；15 页 63 系统全跑；输入尺度单变量控制；63/63 schema、第 1 页严格解析、Sor 35 系统诊断与 S1 600dpi 拒收定位。
- 新登记的问题：D-046；另记录输入尺度敏感和置信度未标定（非新功能声明）。
- 下一轮计划项：正式宿主组件边界 + 未用样本复核；S1 600dpi 适配缺口待用户决定处理顺序，不擅自改路线/阈值。
