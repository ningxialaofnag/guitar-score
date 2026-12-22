# v2.3 · 未用印刷版 / 真实扫描的宿主边界复核（发现 4 个硬缺口；仍非产品验收）

2026-12-22。计划出处：`ROUTE-v2.3-SYMBOL-DETECTOR.md` §20 的下一轮「未用印刷版或真实扫描复核宿主边界」。

本轮只做验证和证据入库，**不改检测器/适配器/宿主/阈值/依赖，不修缺陷**。使用 v14 已入库的 `recognition-cli local-detect` 和 `tools/local-pitch-detector/worker.py`；`--print-identity` 与 `lock.json` 逐项相等（见 `artifacts/worker-identity.json`）。样本来自本机原有 PDF，PDF 本身不入库，只记路径、SHA-256、页面与派生清单。

## 1. 样本与边界

本轮前 v2.3 证据只使用《彝族舞曲》15 页、Bach 5 首和 Sor 原书；下面的样本未出现在此前 v2.3 路由/证据中。样本是**便利样本**，不是随机抽样或代表性整本统计。

| 标记 | 本机来源（外部，不入库） | PDF SHA-256 | 页数 / 扫描类型 | 本轮测试 |
|---|---|---|---|---:|
| `leyenda` | `~/Downloads/【精品】《阿斯图利亚传奇》古典吉他谱.pdf`（Guitar Pro 导出，矢量五线谱 + 六线谱 TAB） | `66ca2647…b4be77ef` | 14 页，数字印刷版 | 先看 1、3 页；仅第 1 页继续跑宿主 |
| `scan72` | `~/Downloads/吉他独奏曲合集精编72首第二集沈学朋.pdf`（扫描全能王扫描件，五线谱 + TAB + 简谱） | `2f4eaac2…c4f2b`（全 64 位见 JSON） | 153 页，真实扫描 | 筛选 13 页；第 3、4 页 S1 pass 后继续跑宿主 |
| `duxiu80` | `~/Downloads/吉他之王一生必弹的80首古典吉他名曲 (杨永喜主编, 杨永喜主编, 杨永喜) .pdf`（超星扫描书） | `332a3052…d76f4d2fb` | 258 页，真实扫描 | 查 7 页（含 `/JBIG2Decode` 页） |
| `scan82` | `~/Downloads/吉他独奏曲合集精选82首沈学朋第一集.pdf` | `c1d5b806…ae427235` | 195 页，真实扫描 | 仅筛 8 页 S1，未进入宿主，不计成绩 |

完整来源 SHA、全部探过页号、默认 S1 的状态/系统数/质量检查见 [`artifacts/sample-screening.json`](artifacts/sample-screening.json)。

S1 使用通过 v14 的已安装 CLI，默认 600 dpi、默认配置，没有改输入 DPI、阈值或参数。例如：

```bash
export JAVA_HOME=/Users/kevin/tools/jdk-21.0.2.jdk/Contents/Home
CLI=tools/recognition-cli/build/install/recognition-cli/bin/recognition-cli
PY=/Users/kevin/Documents/musvit-eval/copisteria/.venv/bin/python

"$CLI" prepare --input "$HOME/Downloads/【精品】《阿斯图利亚传奇》古典吉他谱.pdf" \
  --page 1 --output-dir /tmp/v15-s1-leyenda-p1 > /tmp/v15-leyenda-s1-prepare.json

"$CLI" local-detect \
  --manifest /tmp/v15-s1-leyenda-p1/manifests/v21-s1-0.2/p000.manifest.json \
  --s1-dir /tmp/v15-s1-leyenda-p1 --lock tools/local-pitch-detector/lock.json \
  --worker "$PY" --worker-arg "$PWD/tools/local-pitch-detector/worker.py" \
  --out-dir /tmp/v15-host-out --timeout-ms 300000
```

## 2. 未用数字印刷版：S1 全切出，但第 1 系统在检测器内崩溃

`leyenda` 第 1 页原 PDF（600 dpi）S1 结果：**`pass`，5 个五线谱系统**，警告 5 个 TAB 区域已排除。实际 manifest 与裁图尺寸/线距见 [`artifacts/leyenda-p1/p000.manifest.json`](artifacts/leyenda-p1/p000.manifest.json)（线距 `36.499559 px`，5 个系统宽 4460–4528 px）。

**整页一次运行失败**：`local-detect` 退出码 **2**，无任何 LineResult 产出，报

```text
检测器拒绝请求 [INFERENCE_FAILED]: detector subprocess failed (exit 1): ...
IndexError: index 136 is out of bounds for axis 0 with size 136
```

定位到既有 v12 检测器 `run_v12.py:440 build_system → :114 refined_cy` 的 `im[y, ...]`，此时图像高度 136、y=136；是检测器边界越界，不是宿主协议解析错误。为了确认不是只有新宿主触发，**绕过宿主直接运行 v13 适配器**也退出 1，同一 traceback（[`artifacts/leyenda-p1/direct-v13.stderr.txt`](artifacts/leyenda-p1/direct-v13.stderr.txt)）。因此登记 **D-047**。

宿主本身的行为符合既定失败语义：将子进程异常映射为类型化 `INFERENCE_FAILED`，不返回半成品；整页失败留痕见 `artifacts/leyenda-p1/full-page.*`。逐系统单跑（每系统只请求一个 system）得到：

| 系统 | 宿主退出 | 严格 LineResult | 音高事件 | uncertainties | 与 manifest/锁的字段绑定 | 独立 draft 2020-12 校验 |
|---|---:|---|---:|---:|---|---|
| p000-s01 | 2 | 无（D-047） | — | — | — | — |
| p000-s02 | 0 | 1 份 | 36 | 2 | pass | pass |
| p000-s03 | 0 | 1 份 | 36 | 2 | pass | pass |
| p000-s04 | 0 | 1 份 | 36 | 3 | pass | pass |
| p000-s05 | 0 | 1 份 | 36 | 2 | pass | pass |

逐系统只能证明 **s02–s05 这 4 个系统**在真实宿主上可经严格解析并绑定，不能说整页通过；s01 失败、整页入口在首个系统即中止。成功系统耗时约 3.86–4.07 s/系统（本机进程含重新起适配器/加载模型，非 iPad/K6）。

**没有独立真值，本轮不对这两本新样本报告音高召回/精确率，更不称准确率或 K1–K6。** 4 份 LineResult 只是冻结格式可读、字段/哈希绑定正确；其音乐正确性未评分。

## 3. 真实扫描：S1 漏检多数系统，剩余系统也有宿主适配失败

`scan72` 第 3、4 页是 600 dpi 的扫描谱页，肉眼各有 **3 / 4 个五线谱系统**，并各带对应 TAB/简谱。默认 S1 对两页都是 `pass`，但都只切出 **1 个系统**：

- 第 3 页 `p002-s01`（线距 38.37 px，裁图 4311×625）虽有五条谱线，进入宿主后 **退出 2 / `INFERENCE_FAILED`**：worker 在既有 v13 适配器 `run_s1_local_adapter.py:221 prepare_norm_inputs → find_five_staff_lines` 抛 `ValueError: cannot find five regularly spaced staff lines; hint=38.372625, long-dark-row centers=[]`。未产出 LineResult，登记 **D-050**。
- 第 4 页 `p003-s01`（线距 38.60 px，裁图 4351×667）经真实 JVM 宿主 + worker 成功：**1 份严格 LineResult，37 个音高事件，0 uncertainties**；schema 与 manifest/锁绑定通过。它只覆盖 S1 实际切出的那一个系统（页面其余系统在 S1 阶段已丢失），不能代表该扫描页整页可读。登记 **D-049**（S1 默认流程在真实扫描五线谱/TAB 混排页严重漏系统却仍返回 pass）。

对应摘要、失败日志、原始 manifest 与 p4 的 LineResult 见 `artifacts/scan72-p3/`、`artifacts/scan72-p4/`。`sample-screening.json` 还保留筛选过程的默认 S1 结果：`scan72` 13 页中只有上述 2 页返回 pass 且各仅 1 系统，其余 11 页 `skipped, systems=0`；`scan82` 8 页全部 `skipped, systems=0`。这些是现有 S1 对真实扫描/水印等的适配缺口，不据此调阈值。

## 4. 扫描 PDF 的 JBIG2 页经当前 CLI 渲染成全白

`duxiu80` 第 25、35、50 页由 PyMuPDF 可正常渲染为清晰五线谱（左侧目录缩略图可见这些页有多行谱），但经 v14 所用的 `recognition-cli prepare`（PDFBox 3.0.5）默认 600 dpi 渲染后：

- 3/3 页 S1 均 `skipped, systems=0`；质量记录 `exposure mean=255.0 / contrast range=0 / sharpness lapVar=0.0`，即整页纯白；
- 同一书第 1 页（JPEG/DCTDecode）和第 2 页可渲染出非白图像（mean 53.132 / 43.634；但也因 no_staff 被跳过，这两页可能是封面/前言，不另登记）；
- PyMuPDF 读到第 25/35/50 页的图像为 `/Subtype /Image`、`/BitsPerComponent 1`、`/DeviceGray`、**`/Filter /JBIG2Decode`**；当前 `tools/recognition-cli/build.gradle.kts` 只声明 `org.apache.pdfbox:pdfbox:3.0.5`，没有单独的 JBIG2 解码依赖。具体根因待统一梳理时确认，本轮不改依赖/渲染器，登记 **D-048**。

这不是说该扫描书整本不可用；只说本轮实际测到的这些页没法经当前 S1 PDF 入口进入任何识别阶段。外层输入文件哈希和页面渲染质量记录在 [`artifacts/sample-screening.json`](artifacts/sample-screening.json) 的 `duxiu80` 项。

## 5. 独立校验与汇总

- `artifacts/schema-validation.json`：对上述 **5 份成功产物**（Leyenda 4 份 + 扫描 p4 1 份）用仓库冻结的 `contracts/recognition/schema/line-result.schema.json` 做独立 draft 2020-12 校验，**errors=0，5/5 通过**；同时核对 `system_id`、原始 S1 `crop_sha256`、模型/版本/提示词均与 lock/manifest 相等。仅证明格式与身份绑定，**不是**音高正确率、置信度标定或产品验收。
- `artifacts/verification-summary.json`：本轮失败/成功、退出码、事件数、不确定数、结果 SHA-256 的机器可读汇总。
- 所有运行使用 v14 已安装构建；`source_sha256=bdd34463…59b1`、`weights_sha256=0d62838e…22cd`、`params_hash=20a813f4…b55` 与 `tools/local-pitch-detector/lock.json` 相同；没有改代码或 lock。

## 6. 新登记缺陷（只登记，未修）

| 编号 | 阶段/组件 | 现象与最小定位 | 证据 | 状态 |
|---|---|---|---|---|
| D-047 | ROUTE-v2.3 v15 / 本地检测 v12 | 未用 Guitar Pro 印刷版第 1 页 s01 经宿主和直接 v13 均失败：`run_v12.py:114 refined_cy` 对 h=136 图像访问 y=136，`IndexError`；宿主正确报 `INFERENCE_FAILED`，无结果。该页其余 4 系统单独跑可产出严格结果。 | 本报告 §2；`artifacts/leyenda-p1/per-system/p000-s01.stderr.txt`、`full-page.stderr.txt`、`direct-v13.stderr.txt` | 已登记（未修） |
| D-048 | ROUTE-v2.3 v15 / S1 PDF 入口 | 扫描书 `duxiu80` 的 JBIG2 页（PDF 页码 25/35/50）经当前 PDFBox CLI 渲染全白，S1 skipped；PyMuPDF 可读同页，图像 Filter 为 `/JBIG2Decode`。当前依赖仅 pdfbox 3.0.5，根因待统一梳理。 | 本报告 §4；`artifacts/sample-screening.json` | 已登记（未修） |
| D-049 | ROUTE-v2.3 v15 / S1 真实扫描 | 真实扫描 `scan72` PDF 第 3/4 页各可见 3/4 个五线谱系统，默认 600dpi S1 均只切出 1 个系统且 `quality=pass`；其余系统未进入 S2，形成静默漏识别而非失败。 | 本报告 §3；`artifacts/scan72-p3/p002.manifest.json`、`artifacts/scan72-p4/p003.manifest.json`、`sample-screening.json` | 已登记（未修） |
| D-050 | ROUTE-v2.3 v15 / v13 S1 适配器 | 真实扫描 `scan72` 第 3 页 S1 唯一留出的 `p002-s01` 进入宿主后失败：v13 `find_five_staff_lines` 找不到等距五线，`hint=38.372625, long-dark-row centers=[]`，即使裁图肉眼有五线；当前契约只能把它归为 worker `INFERENCE_FAILED`。 | 本报告 §3；`artifacts/scan72-p3/host.stderr.txt`、`p002.manifest.json` | 已登记（未修） |

D-046 仍未关闭；D-043/D-044/D-045 不变。**本轮没有修 D-046–D-050 中任何一条，也没有调阈值、换模型或改用非默认 DPI。**

## 7. 结论、边界与收尾

- **边界**：仍是 JVM 研究宿主，不是三端可携带产品 S2；没改 KMP、`core/recognition`、冻结契约、产品开关、旧 OMR/homr、模型网关或依赖。未做置信度标定、未接真实 S3 全字段/S4/S5，不称产品验收。新样本没有独立音高真值，所以只报结构/绑定/退出语义，不报新准确率，不把 4+1 份格式可读写成识别达标。
- **计划出处**：`ROUTE-v2.3-SYMBOL-DETECTOR.md` §20 下一轮；`IMPLEMENTATION-PLAN.md` v14 后下一项「未用印刷版或真实扫描复核宿主边界」。
- **完成项**：在未用的数字印刷版与两种真实扫描输入上进行有界复核；得到 4 份 Leyenda 严格结果 + 1 份真实扫描系统严格结果（5/5 schema/绑定通过）；整页级三条输入路径暴露 4 个新硬缺口并完整留证（D-047–D-050）；无代码/阈值改动。
- **新登记的问题**：D-047、D-048、D-049、D-050；D-046 仍在，未修复。
- **下一轮计划项**：对未用样本复核作结论并向用户报告处理顺序；在此之前保持缺陷只登记、不改阈值/不放宽验收，也不将本轮结构验证写成通用边界已通过。
