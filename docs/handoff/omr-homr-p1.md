# homr 接入验证（T-0008 P1）——外部 CLI → MusicXML → 内部 Score

> 角色 A6 · 2026-12-14/15 · 机器同 `omr-engine-benchmark.md`
> 结论：**P1 验证模块已跑通。** homr 仍然是外部 Python 进程（不拷代码、不进业务模块）；
> 用现有 `MusicXmlScoreParser` 把 homr 输出解析进内部 `Score`，并在 20 页 OSMD 语料上
> 复现 P0 数字：清晰 10 页 F1 **0.977**、合成退化 10 页 **0.894**、合计 **0.950**；
> 3 个 JVM 单元测试通过；`--library` 可按 ADR-006 的 `<score_id>.musicxml` 落盘，供现有
> 用户曲库扫描/看谱/校对链路读取。

## 1. 边界

- 接入位置：在现有纯 JVM 验证/装配模块 `tools/omr-corpus` 里新增 `homr` 子命令（仍**不是业务模块**；`core/` 不变）。原计划建议另开 `tools/omr-homr`；实际复用 `omr-corpus` 是为守住 A6 写权边界、不改 `settings.gradle.kts`，验证职责相同。
- 本模块（`homr` 子命令）只调用 homr 官方 CLI，**没有拷贝 homr 代码**。若以后按 P2 把 homr 的推理代码
  翻译/移植到 JVM，移植文件必须单独保留 AGPL-3.0 + homr app permission，并加产品声明，
  见 `docs/handoff/omr-homr-license.md`。
- homr venv 与 6 个 ONNX 模型仍在 `~/.cache/`，不进仓库。
- 识别红线不变：只接收五线谱页；本工具不做 TAB 识别，也不把 TAB 当输入（输入页里的 TAB
  是否先涂白由上游决定：目前实测 homr 原始整页在带 TAB 的吉他页上也能只产出五线谱音符，
  P1 保留两种输入方式，见 P0 报告 §3.1）。

## 2. 流程

```
PNG/JPEG 页
   │  (外部进程；--no-title --gpu no)
   ▼
homr CLI ──► <page>.musicxml
                    │  MusicXmlScoreParser（现有 core/musicxml）
                    ▼
                内部 Score（measures / voices / events，八度谱号已折算成发音 MIDI）
                    ├─► --tsv：compare.py 同口径 PAGE+NOTE TSV（用于准确率回归）
                    └─► --library：<score_id>.musicxml 写入曲库目录（ADR-006 文件格式）
```

过程调用：临时目录复制图片 → `ProcessBuilder` 运行 homr（合并 stdout/stderr 到日志、
超时强制结束）→ 读回 MusicXML → 解析 → 清理临时目录。不修改源图片所在目录。

## 3. 用法

```bash
export JAVA_HOME=$(bash _ci/jdk-home.sh)
./gradlew :tools:omr-corpus:installDist
BIN=tools/omr-corpus/build/install/omr-corpus/bin/omr-corpus

HOMR_BIN=$HOME/.cache/homr-venv/bin/homr "$BIN" homr \
  --page /tmp/osmd-corpus/clear/p02.png \
  --out /tmp/p1-out/p02.musicxml \
  --tsv /tmp/p1-out/p02.tsv \
  --library /tmp/p1-out/library \
  --id p02
```

参数：`--page`（必填）、`--out`（必填，MusicXML 输出路径）、`--id`（默认取文件名）、
`--tsv`（可选，compare.py 口径）、`--library`（可选，曲库目录）、`--homr`/环境变量 `HOMR_BIN`
（默认 PATH 中 `homr`）、`--timeout-sec`（默认 300）。
退出码：0 成功；1 homr 执行失败/超时；2 用法/解析/内部错误。

## 4. 验证结果

### 4.1 单元测试（不依赖真实模型）

`./gradlew :tools:omr-corpus:test` 中新增的 3 个 homr 用例全过：

| 用例 | 验证内容 |
|---|---|
| `runsHomrAndParsesMusicXmlIntoInternalScore` | 假 homr 脚本产出含 8vb 谱号 MusicXML → 解析成内部 Score → TSV 音高为发声音高（E3→40、B4→59）→ `--library` 写入 `<score_id>.musicxml` |
| `reportsHomrFailureWithLogTail` | homr 退出码非 0 时命令返回 1 并带日志尾部 |
| `timeoutKillsHomr` | 超时（1 s）强制结束 homr 并报 `HomrException` |

### 4.2 20 页 OSMD 语料全量

`/tmp/p1-out/osmd-tsv` 由本模块每页实际调用 homr 生成，再交给 `compare.py`，与 P0 的
`homr_musicxml_to_tsv.py` 口径结果逐项一致（差异仅「时值可判率」0.764 vs 0.754，原因是 TSV
导出把半拍记成 `EIGHTH_OR_SHORTER` 的归类差异，不影响 F1 与小节级）：

| 汇总 | 真值音符 | OMR 音符 | 命中 | P | R | F1 | 小节级 | 命中音时值正确率 |
|---|---:|---:|---:|---:|---:|---:|---:|---:|
| 清晰 10 页 | 429 | 425 | 417 | 0.981 | 0.972 | 0.977 | 0.867 | 0.986 |
| 合成退化 10 页 | 204 | 203 | 182 | 0.897 | 0.892 | 0.894 | 0.735 | 0.835 |
| 合计 20 页 | 633 | 628 | 599 | 0.954 | 0.946 | 0.950 | 0.820 | 0.940 |

耗时（含 Java 启停、homr 进程启停、解析）：**1.6–3.8 s/页**（本机 M4 Pro，CPU）。
实际单页示例：`p02` 3744 ms，16 小节、67 音，`score_id=mx-e3dcd9494500679fe897b9ddb2538554`。

### 4.3 进入内部模型/曲库格式

- `MusicXmlScoreParser` 解析 homr 的 16 小节 p02 成功；八度谱号、调号、拍号等由既有解析器
  按内部口径处理，不需要在工具里再手工移调（P0 的 converter 需要 -12 是因为它绕过了解析器）。
- `--library` 写出的 `<score_id>.musicxml` 与 `UserLibrary` 的文件约定一致（`Library/<score_id>.musicxml`，
  原样 MusicXML 即单曲文件）。桌面/模拟器上把该目录挂到 `Documents/Library` 后，现有曲库扫描、
  整页看谱链路可直接打开（App 端的交互式识别入口/进度 UI 尚未接，本模块不冒充完成）。


### 4.4 现有校验链路的交叉验证

把 20 页 homr 输出 MusicXML 交给现有 `score-lint check`（解析 → 展开 → 乐理校验）：

- 15/20 页校验通过（0 问题）；
- 5 页报 `MEASURE_DURATION_MISMATCH`：p02（2 处）、p04（1 处）、p18（1 处）、p19（2 处）、p20（1 处）——
  homr 写出的小节时值合计与拍号不符（例如 p02 第 1/2 小节只有 960 tick，3/4 应为 1440 tick）。
  这是真实的质量信号：homr 在个别小节漏音/漏休止，正好由现有校验器拦住，**不是 P1 链路失败**，
  说明「识别结果 → 既有校验 → 校对」这条路是通的。

### 4.5 下游链路（求解/导出/复检）

`score-lint solve` 对 homr 输出 `p01.musicxml` 实测跑通：16 小节、64 事件全部求解（解析 49 ms +
求解 147 ms，共 201 ms），写回 64/64 指法，硬约束 0 违反，导出后可重新导入（64 事件/64 标记）。
说明「homr MusicXML → 内部 Score → 既有展开/指法求解/导出」这条链路可用；App 内按钮/进度/校对
界面尚未接线（P2/P3）。

## 5. 未做 / 留给后续

- **P2 端上推理移植**：本模块仍是 Python 进程调用，不能在 iOS/Android 上运行。要把 homr 的
  推理链移植到 KMP，工作量很大，需按 P2 逐模块对照（segnet → staff_relations → encoder/
  decoder → 序列解码 → MusicXML），并按依赖/许可放独立 AGPL 模块。
- **App 内识别入口**：后台任务、进度、取消、结果预览、校对界面接线属于 P3/P2。
- **吉他专用后处理**：8vb 谱号交叉校验、和弦/声部、指法圈号挂接、原图区域定位（P3）。
- **真实扫描件**：仍待用户提供；P0/P1 数字只在 OSMD 20 页（清晰 10 + 合成退化 10）上成立。
