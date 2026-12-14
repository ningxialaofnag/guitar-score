# homr 接入验证（T-0008 P1）——外部 CLI → MusicXML → 内部 Score

> 角色 A6 · 2026-12-14/15 · 机器同 `omr-engine-benchmark.md`
> 结论：**P1 验证模块已跑通。** homr 仍然是外部 Python 进程（不拷代码、不进业务模块）；
> 用现有 `MusicXmlScoreParser` 把 homr 输出解析进内部 `Score`，并在修正后的 20 页 OSMD 语料上
> 复现 P0 数字：清晰 10 页 F1 **1.000**、合成退化 10 页 **0.995**、合计 **0.998**（小节级 0.993）；
> 4 个 JVM 单元测试通过；`--library` 可按 ADR-006 的 `<score_id>.musicxml` 落盘，供现有
> 用户曲库扫描/看谱/校对链路读取。
>
> 2026-12-15 修正：P0 早期 OSMD 语料因 OSMD 3.0.0 对 8vb 谱号的排版位移而高了一个八度
> （详见 `omr-engine-benchmark.md` §3.2）；修正渲染后重跑得到上面的数字。另外实测发现 homr
> 对 `clef-octave-change` 会把八度折进 `<pitch>`，适配器在解析前先还原为标准 MusicXML 书写音高
> （`normalizeHomrClefOctaves`，与 Python 侧同一规则），否则现有解析器会多降一个八度。

## 1. 边界

- 接入位置：在现有纯 JVM 验证/装配模块 `tools/omr-corpus` 里新增 `homr` 子命令（仍**不是业务模块**；`core/` 不变）。原计划建议另开 `tools/omr-homr`；实际复用 `omr-corpus` 是为守住 A6 写权边界、不改 `settings.gradle.kts`，验证职责相同。
- 本模块（`homr` 子命令）只调用 homr 官方 CLI，**没有拷贝 homr 代码**。作者 2026-12-15 已接受
  「主体 Apache-2.0 + 从 homr 移植的部分保持 AGPL-3.0 并写声明」的混排方案，P2 端上移植可以开始；
  移植文件必须保留 AGPL-3.0 + homr app permission 头，并在产品 About/许可页加声明，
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
                    │  适配器先还原 clef-octave-change 折进音高的那个八度（标准书写音高）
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

`./gradlew :tools:omr-corpus:test` 中 4 个 homr 用例全过：

| 用例 | 验证内容 |
|---|---|
| `runsHomrAndParsesMusicXmlIntoInternalScore` | 假 homr 脚本按真实 homr 语义输出含 8vb 谱号的 MusicXML（E2/B3，已折八度）→ 适配器还原为 E3/B4 → 解析成内部 Score → TSV 音高为发声音高（40/59）→ 输出与 `--library` 都是标准书写 MusicXML 且保留 8vb 谱号 |
| `normalizationLeavesPlainClefUntouched` | 无八度谱号的 MusicXML 原样返回字节 |
| `reportsHomrFailureWithLogTail` | homr 退出码非 0 时命令返回 1 并带日志尾部 |
| `timeoutKillsHomr` | 超时（1 s）强制结束 homr 并报 `HomrException` |

### 4.2 20 页 OSMD 语料全量

`/tmp/p1-out-fixed` 由本模块每页实际调用 homr 生成（修正后的 OSMD 页），再交给 `compare.py`，
与 P0 的 `homr_musicxml_to_tsv.py` 口径结果逐项一致（时值可判率 0.937 vs 0.940，是 TSV 导出把
半拍记成 `EIGHTH_OR_SHORTER` 的归类差异，不影响 F1 与小节级）：

| 汇总 | 真值音符 | OMR 音符 | 命中 | P | R | F1 | 小节级 | 命中音时值正确率 |
|---|---:|---:|---:|---:|---:|---:|---:|---:|
| 清晰 10 页 | 429 | 429 | 429 | 1.000 | 1.000 | 1.000 | 1.000 | 0.981 |
| 合成退化 10 页 | 204 | 204 | 203 | 0.995 | 0.995 | 0.995 | 0.980 | 0.847 |
| 合计 20 页 | 633 | 633 | 632 | 0.998 | 0.998 | 0.998 | 0.993 | 0.938 |

耗时（含 Java 启停、homr 进程启停、解析）：本轮在 3 路并发、同时有其他识别跑批时 8–25 s/页
（中位 10.5 s）；空载口径以 P0 的 homr 2.7–4.0 s/页 + JVM/进程开销为准，P2 需在端上重新实测。
实际单页示例：`p01` 修正后 16 小节、64 音、`score_id=mx-915451014953a22a93bfcc1d9f57c249`。

### 4.3 进入内部模型/曲库格式

- `MusicXmlScoreParser` 解析 homr 的 16 小节 p02 成功；八度谱号、调号、拍号等由既有解析器
  按内部口径处理，不需要在工具里再手工移调（P0 的 converter 需要 -12 是因为它绕过了解析器）。
- `--library` 写出的 `<score_id>.musicxml` 与 `UserLibrary` 的文件约定一致（`Library/<score_id>.musicxml`，
  原样 MusicXML 即单曲文件）。桌面/模拟器上把该目录挂到 `Documents/Library` 后，现有曲库扫描、
  整页看谱链路可直接打开（App 端的交互式识别入口/进度 UI 尚未接，本模块不冒充完成）。


### 4.4 现有校验链路的交叉验证

把 20 页（修正语料）homr 输出 MusicXML 交给现有 `score-lint check`（解析 → 展开 → 乐理校验）：

- 18/20 页校验通过（0 问题）；
- 2 页报 `MEASURE_DURATION_MISMATCH`：p19（2 处：第 1/2 小节 3360/2880 tick，4/4 应为 1920）、
  p20（1 处：第 3 小节 480 tick）。这是 homr 在连音/复调小节写出的小节时值问题，正好由现有校验器
  拦住，**不是 P1 链路失败**，说明「识别结果 → 既有校验 → 校对」这条路是通的；同时说明音高多集
  完全正确≠小节时值/节奏完全正确（时值正确率 0.938 里也包含八分/更短不计的部分）。

### 4.5 下游链路（求解/导出/复检）

`score-lint solve` 对 homr 输出 `p01.musicxml` 实测跑通：16 小节、64 事件全部求解（解析 49 ms +
求解 147 ms，共 201 ms），写回 64/64 指法，硬约束 0 违反，导出后可重新导入（64 事件/64 标记）。
说明「homr MusicXML → 内部 Score → 既有展开/指法求解/导出」这条链路可用；App 内按钮/进度/校对
界面尚未接线（P2/P3）。

## 5. 未做 / 留给后续

- **P2 端上推理移植**：本模块仍是 Python 进程调用，不能在 iOS/Android 上运行。作者 2026-12-15
  已同意混合许可方案并批准开始 P2；需按模块对照（segnet → staff_relations → encoder/decoder →
  序列解码 → MusicXML），移植文件保留 AGPL-3.0 + homr app permission 头与产品声明。
- **App 内识别入口**：后台任务、进度、取消、结果预览、校对界面接线属于 P3/P2。
- **吉他专用后处理**：8vb 谱号交叉校验、和弦/声部、指法圈号挂接、原图区域定位（P3）。实测 homr
  输出已折进谱号八度，适配器已归一化；真实吉他页若用不带 8vb 的普通 G2 谱号，还需按吉他惯例判断。
- **真实扫描件**：作者已提供 `~/Downloads/曲谱`（25 份 PDF，1888 页，23 份去重、1644 页）；全量
  自动扫描进行中，结果见 `omr-real-corpus.md`（无人工真值，先看跑通率/结构统计）。P0/P1 的
  有真值数字仍只在 OSMD 20 页（清晰 10 + 合成退化 10）上成立。
