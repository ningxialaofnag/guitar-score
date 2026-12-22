# 路线 v2.3 · 第九轮：新曲目独立测试 + 调号 / 还原号 / 降号 / 全音符

2026-12-22。研究原型，**不是 K1–K6、不是产品端验收**。固定 15 页 / 3151 音 / r218 真值的原账不变；v8 的重渲染账仍单独保留（v9 未改变它）。本轮第一次把同一原型用到**原 15 页之外的曲目**：5 首巴赫吉他曲、8 页、50 个系统、**1747 个印刷有音高符头**（真值由 PDF 内嵌 Sibelius Opus 字形位置重建，不是 r218，也不是模型输出）。

## 1. 结果（独立曲目）

每首新曲都先用 PyMuPDF 4× 重新栅格化整页 → `render_and_cut_v9.py` 自动切系统 → v9 全新检测、读数、后处理和落盘；不沿用 r218 的图或检测。计时是 Mac CPU 的 PDF→系统 PNG→候选音高原型链路，不含产品 UI、导出、全字段或 iPad。

| 曲目 | 角色 | 页 / 系统 | 真值 | 候选 | 命中 | 召回 | 精确率 | 逐页端到端 s |
|---|---|---:|---:|---:|---:|---:|---:|---:|
| Bourree（Bach） | 诊断评估 | 1 / 7 | 248 | 248 | 248 | 100.000% | 100.000% | 11.913 |
| Gavotte I in E（Bach） | 诊断评估 | 1 / 8 | 316 | 315 | 315 | 99.684% | 100.000% | 11.151 |
| Gavotte II in E（Bach） | 诊断评估 | 1 / 8 | 271 | 271 | 271 | 100.000% | 100.000% | 10.846 |
| Prelude in D, BWV 1007（Bach） | 诊断评估 | 4 / 21 | 714 | 714 | 714 | 100.000% | 100.000% | 9.457–13.455（中位 11.853） |
| Menuet I in G（Bach） | **最终 v9 的未见盲测** | 1 / 6 | 198 | 198 | 197 | 99.495% | 99.495% | 13.367 |
| **合计** |  | **8 / 50** | **1747** | **1746** | **1745** | **99.886%** | **99.943%** | **9.457–13.455；中位 11.857；8/8 页 <60 s** |

- 召回 = 顺序命中 / 真值；精确率 = 顺序命中 / 候选。**8/8 页两项均 ≥99%**；其中 6/8 页两项 100%。
- **四首诊断评估曲**（7 页 / 1549 音）：命中 **1548/1549 = 99.935%**，候选 1548，精确率 **100.000%**。这里的“诊断评估”指：它们在原 r218 固定 15 页之外，但本轮用其结果发现并修正了 v9 的记谱状态缺口，不能再算完全没见过结果的盲测。
- **Menuet I 盲测**：最终 v9 代码定稿后才第一次运行，看到结果后没有再改 v9。**197/198，两项 99.495%**。唯一错音是第 5 系统中 `C#5 → C5`：根因是自适应检测器在该处没有给出 `accid_sharp`，raw-hi 只把该升号低置信判成 `keySig_2s`（0.441）；v9 没改阈值、没有为此加特判，留作下一轮样本。
- **Gavotte I 唯一漏音**：第 6 系统 x≈1085 y≈152 的空心 B4；自适应/高分辨检测均无 note 类框，raw-hi 只有 0.121 的 `beam`。没有为这一例补规则。
- 复核标红合计 **98/1746 = 5.61%**（Bourree 34、Gavotte I 11、Gavotte II 1、Prelude D 48、Menuet I 4）。这是工程复核建议，不是错误率/错误召回率，也没有校准成“人工只需要看 98 处”。

## 2. v9 的记谱状态修正（从 v7 复制后只改后处理）

原 v7 在 r218 固定 15 页上 3151/3151，但该谱面基本不印调号；移到新曲目后 39 个错全是记谱状态，不是符头位置：34 个调号 F# 未应用、5 个前一小节/前一同音高的升号未在还原号处取消。另有 Prelude D 的 1 个降号。v9 只做以下通用语义修复：

1. **调号**：读取 detector 已有的 `keySig_Ns`（高置信；本标准回退读 `keySig_Nf`，但独立样本只验证了升号调）。按 `F C G D A E B` 的前 N 个音级给该系统的默认音高加 `#`；实测覆盖 1、2、4 个升号的曲目。v9 标记 `key_signature_applied`（不改变原 v7 的复核旗标集合）。
2. **小节内临时记号**：读取已有 `accid_sharp` / `accid_natural` / `accid_flat`（conf≥0.5，sharp 仍过原形检）。每个记号先绑定到其右侧同小节的第一枚音符（按 x / y 相对位置，不直接信任字形框中心）；其作用为该 `字母+八度` 到下一个 `barLine_*`。`natural` 取消调号或本小节先前的升/降，`sharp` +1 半音，`flat` −1。
   - 本批 `accidental_natural_cancelled`：Bourree 8、Gavotte I 1、Gavotte II 1、Prelude D 13（合计 23 个还原号取消，含本小节先前升号）；Prelude D 另有 1 个降号通过 `accid_flat` 应用（p2 的 B♭5）。
   - 降号字形框比符头高，框中心约高 9 px；v9 不按框中心推音名，而是先按相对位置绑定到右侧目标音，再用目标的自然音名传播。这消除了 `B♭5→B5` 的错音。
3. **检测器/证据模型/分数定义/阈值不动**：还是 `copista-28m`（adaptive + 4096 两尺度）与本地 evidence-2m 读数；没有用大模型重读或加逐音 LLM。没有改 v7 的基础/高分辨候选阈值、形状门、分组。v9 只读取 detector 已有但 v7 未使用的调号与还原/降号类别。
4. **切系统工具的泛化**：`render_and_cut_v9.py` 把 v8 的谱线覆盖阈值从固定 0.80 改为参数 `--staff-line-frac`，本批用 0.68。原因：这些新 PDF 的谱线只占页宽约 79%，v8 固定 0.80 会漏首个系统；识别/评分部分未跟着改。仍完全不使用产品链路。

## 3. 真值生成与证据强度

`extract_vector_truth_v9.py` 只用 PDF 的矢量字形位置和五线谱线几何，**不调用模型**：

- Sibelius 该版本 Opus 字形：`OpusSpecial f066/f046` 是实心/空心带干符头，`Opus f077` 是无干全音符；`f023` 升号、`f06e` 还原号、`f062` 降号（仅 Prelude D 使用这个 flat code）。
- 根据五线谱线求谱位 → 自然音名；应用 PDF 级调号/小节内临时记号状态；按系统、x、再按同列 y 排序。Prelude D 中 3 个 D#5 在两个声部完全重合：PDF 文本层有两个同坐标字形，视觉上只画了一枚符头，v9 真值按**一个印刷符头**计，并记录丢弃 3 个重画字形（`overlay glyph draws`）。
- 用同目录配对 MIDI（仅用于核对，不是真值）作 LCS 检查：Bourree **248/248**、Gavotte I **316/316**、Gavotte II **271/271** 印刷符头全部按序在 MIDI 中找到；Prelude D **712/714**，未在 MIDI 单独重新起音的 2 枚已做视觉核验：p2s5 的 A5 延音线终点、p3s6 的 A3 全音符延音线终点（图见 `/tmp` 会话记录，脚本与 truth 中留存位置）。MIDI 也含重复奏出的同音声部、repeat 展开重复与末尾额外和声；因此不做强一对一断言。
- 源 PDF / MIDI 的 SHA-256、每首/每页指标与文件哈希见 `holdout-summary.json`，各曲真值和预测在对应子目录。源文件在 `~/Downloads/古典吉他谱全集/BACH/`，不进仓库。
- **边界**：5 首都是同一 Sibelius 矢量出版版本（Bach 吉他曲），不是扫描件、不是 r218 所用印刷版，也不是多出版商/手写/照片样本；真值仍是“印刷音高符头序列”口径，不含时值/声部/奏法/文字/full K1–K6。

## 4. 原固定 15 页回归（未改产品）

用缓存的双尺度原始检测重跑 v9 后处理：

| 账 | 真值 | 候选 | 命中 | 召回 | 精确率 |
|---|---:|---:|---:|---:|---:|
| 原 15 页 / 原整页图（r218 真值） | 3151 | 3151 | 3151 | 100.000% | 100.000% |
| 原 15 页 / v8 重渲染 PDF 图 | 3151 | 3154 | 3149 | 99.937% | 99.841% |

第一行保持原 3151/3151 不回归；第二行保持 v8 的 3149/3151，**v8 已登记的 3 个 p11 `morph` 误检、p14 `morph`/hi 小号空格问题与 2 个 hi 低阈值漏检尚未修**；v9 不拿新曲回调这些阈值。回归只重跑后处理（原始检测缓存相同），`regression/` 存两份 summary。

## 5. 本轮判断与下一轮

- 现在已有独立曲目证据：同一小型本地检测器 + 确定性程序，**不靠大模型逐音直读**，在 8 页/50 系统/1747 个印刷音高符头上得到 **99.886% 召回 / 99.943% 精确率**；8/8 页两项≥99%，整页原型端到端 **9.457–13.455 s/页、中位 11.857 s、全部 <60 s**。已超过用户 >95% 门槛，并在本批达到 >99% 目标口径；但这是音高符头序列子集、Mac CPU 原型，不写成产品 K1–K6、全字段、iPad 或印刷版泛化保证。
- 新发现并修掉的根因是 **detector 已有符号的记谱状态没被程序消费**（调号、还原号取消、降号绑定），以及真值生成漏了全音符字形/重复重合符头——不是调阈值，更不是再让大模型猜。
- 仍未证：不同扫描/印刷出版商、照片/倾斜、手写/文字/指法、节奏/时值/声部/全曲衔接、产品导出与 iPad 性能；Menuet I 的 1 个漏升号、Gavotte I 的 1 个漏空心符头、v8 的 morph/hi 残差留作下一轮，不在本批结果上继续调。
- 下一轮计划：保留本 5 首为已见验证集，找**没参与任何诊断的新印刷版/扫描件**做真盲测；扩多样本/噪声；有证据后再把最稳的本地检测+几何后处理接入正式链路，不动冻结契约与既有产品功能。

## 6. 复现

环境：`/tmp/r210-candidates/venv-oemer/bin/python`（PyMuPDF/OpenCV/numpy/PIL/fontTools）、`~/Documents/musvit-eval/copisteria/.venv/bin/python`（Copisteria 权重）、`PYTHONPATH=/tmp/holdout-tools`（mido，真值核对）。运行目录为仓库根。

```bash
V9=docs/recognition-v2.1/evidence/route-detector-2026-12-22-v9
# 1) 真值：以 Prelude D 为例；其余曲目不加 --flat-code
PYTHONPATH=/tmp/holdout-tools /tmp/r210-candidates/venv-oemer/bin/python \
  $V9/extract_vector_truth_v9.py \
  "$HOME/Downloads/古典吉他谱全集/BACH/prelude_in_D_suite_1_bach/prelude_in_D_suite_1_bach.pdf" \
  "$HOME/Downloads/古典吉他谱全集/BACH/prelude_in_D_suite_1_bach/prelude_in_D_suite_1_bach.mid" \
  --out-prefix /tmp/holdout-preludeD --truth /tmp/holdout-preludeD-truth.json \
  --meta /tmp/holdout-preludeD-vector-meta.json --flat-code 0xf062

# 2) PDF→整页 4× PNG→系统切图（新曲目用 0.68）
/tmp/r210-candidates/venv-oemer/bin/python $V9/render_and_cut_v9.py \
  --pdf "$HOME/Downloads/古典吉他谱全集/BACH/prelude_in_D_suite_1_bach/prelude_in_D_suite_1_bach.pdf" \
  --pages-dir /tmp/holdout-preludeD-pages --systems-dir /tmp/holdout-preludeD-systems \
  --timing-out /tmp/holdout-preludeD-prep.json --staff-line-frac 0.68

# 3) v9 全新检测 + 后处理
/Users/kevin/Documents/musvit-eval/copisteria/.venv/bin/python $V9/run_v9.py \
  --systems /tmp/holdout-preludeD-systems --truth /tmp/holdout-preludeD-truth.json \
  --out /tmp/v9-final-preludeD-out --raw-dir /tmp/v9-final-preludeD-raw \
  --copisteria /Users/kevin/Documents/musvit-eval/copisteria --pages 1-4
```

其他四首同法，`pages 1`（Bourree/Gavotte I/Gavotte II/Menuet I），对应 `holdout-<id>` 目录与 `holdout-summary.json` 的 `pdf_sha256/midi_sha256`。汇总指标见 `holdout-summary.json`；页面与逐候选结果见 `<id>/summary.json`、`<id>/predictions.json`、`<id>/truth.json`、`<id>/timing.json`。

## 7. 本轮收尾

- 计划出处：`ROUTE-v2.3-SYMBOL-DETECTOR.md` 第 13 节 v8 的下一轮“以其他印刷页/渲染器变体作真正留出集；先固定样本之外验证，再决定改进（先处理 morph 形状门与 hi 置信抖动）”；按用户“继续按既定路线推进”的授权，本轮先扩到新曲目验证，同时暴露并修正记谱状态缺口。
- 完成项：v9 检测状态修复、泛化切系统参数、矢量真值生成器、5 首/8 页/1747 音独立测试与完整计时；原始 15 页 3151/3151 回归、v8 重渲染 3149/3151 回归；证据提交。
- 新登记问题：无新产品缺陷；研究原型登记 2 个未修盲区（Gavotte I 漏空心 B4；Menuet I 升号未被 detector 给出）及 v8 morph/hi 残差，只留档，未顺手调阈值。
- 下一轮计划项：先做未参与诊断的全新样本真盲测，扩印刷版/扫描样本；再按证据决定产品化/正式链路接入，不改变“全阶段闭环后统一测试修缺陷”的顺序。
