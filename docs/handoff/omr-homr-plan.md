# 识别通道改造计划：以 homr 为参照实现（T-0008 / T-0507）

> 2026-12-14 · 依据：作者《详细方案（定稿版）v1.3》§6、§19.1、§20.3，《开发手册 v1.2》T-0008/T-0507，
> 以及 2026-12-14 讨论结论「先整体框架、再逐项精修；用成熟开源实现作参照，协议允许的直接搬，不允许的照做法重写」。
>
> 路线边界（作者文档已定，不改）：识别只处理五线谱；TAB 不识别、只由算法生成；
> 指法圈号是识别引擎之外的独立后处理；识别结果必须可校对、每个音符可定位回原图区域。
> 验收目标不变：清晰现代印刷谱音符级 ≥92%、小节结构 ≥98%、单页约 40 音修正 ≤3 分钟；
> 老谱/手写批注走「辅助录入 + 校对」，不承诺全自动。

## 1. 结论

**换掉「用 oemer 权重 + 自写简化后处理」这条路线，改为直接参照 homr 的完整实现。**

现状（T-0008 第 2 批，20 页自建语料）：合计 F1 **0.340**，时值命中 **0/221**，调号全部读成 0，
老教材退化 10 页中 8 页为空。这不是调参能补的差距：当前 `core/omr` 把 oemer 的两张分割网
拿来后，用自己写的符头/谱号/时值/小节后处理拼结果，核心语义识别（谱号、调号、时值、连线）
基本靠启发式，和成熟实现差了一整代。

### 1.1 候选对照（事实，不含推断）

| 引擎 | 形态/运行时 | 代码许可 | 权重许可 | 移动端证据 | 准确率公开事实 |
|---|---|---|---|---|---|
| **homr 1.0.0** | Python 参考实现；**全部模型为 ONNX**（segnet_308 + transformer encoder/decoder + staff_relations 2 个 + number_recognition） | AGPL-3.0，**附 homr app permission**：允许与闭源/其他许可应用组合，条件是 homr 代码及修改仍按 AGPL 公开源码 + 显著位置声明 "Uses homr ... AGPL-3.0"；训练代码不含此例外 | **CC BY-SA 4.0**：未修改权重可随应用分发（需署名），允许转格式；微调后的权重须同许可公开 | [Andromr](https://github.com/aicelen/Andromr)：Android 应用，分割+encoder 走 LiteRT、decoder 走 ONNX Runtime，Java 推理；近期手机约 30 s/页 | 官方 Benchmark OMR-NED：polish-scores **14.0%**（Transcoda 23.8%、copisteria 20.8%）；SMB **12.7%**；SMB 前 10 页 homr **16.9%** vs oemer **38.0%**；自带 1833–1929 公版扫描 + 手机照片评测集 sheet-music-photos |
| Audiveris 5.8.1 | Java 桌面程序，AGPL-3.0 | AGPL-3.0，无例外 | 同代码 | 无（iPad 无 JVM） | 印刷谱成熟、支持 6 线 TAB；作者方案 §19.1 点名为可评估对象；只适合做桌面评测对照/oracle |
| oemer 0.1.8 | Python/ONNX | MIT（代码可直接搬） | 第一个模型训练自 CVC-MUSCIMA（非商用/仅研究），MIT 不覆盖权重 | 仅研究页 | 当前基线；SMB 前 10 页 NED 38.0% |
| Transcoda（NeurIPS 2026） | Python | AGPL-3.0 | 社区转换版出现 CC BY-NC 声明，商用风险 | 无 | polish-scores 23.8%，不如 homr |

选 homr 的理由：
1. 公开指标明显高于 oemer/Transcoda，且是唯一带「老扫描件 + 照片」评测集的候选；
2. 它的第二阶段是**逐谱表 transformer 序列识别**（Polyphonic-TrOMR 路线），一次输出音高、时值、
   临时记号、连音/延音、表情记号等，正好覆盖我们现在最烂的谱号/调号/时值/连线；
3. 模型全部是 ONNX，已有 Android 本机推理（Andromr）和 Rust/WASM 移植（homr-rs）两个先例；
4. 代码许可有 app exception（可搬代码，只需保留 AGPL 并声明），权重是 CC BY-SA（可搬模型）；
   相比 oemer 的「代码 MIT、权重非商用」反而更清楚。

### 1.2 许可执行口径（照用户要求：能搬就搬，不能搬就学做法）

- **直接搬**：homr 的 `homr/` 参考实现可整段移植/调用到独立验证模块或 Kotlin 移植里；
  搬过来的文件和修改继续按 **AGPL-3.0 + app permission** 发布，仓库里保留许可头；
  应用最终加 About/许可页声明 "Uses homr (https://github.com/liebharc/homr), licensed under AGPL-3.0"，
  以及权重署名 "homr model weights by the homr contributors ... licensed under CC BY-SA 4.0"。
- **模型**：使用官方发布的未修改 ONNX（fp32/fp16）直接进发行包；如微调/量化后对外分发，
  按 CC BY-SA 4.0 公开权重。
- **照做法不搬代码**：Audiveris 只做对照，不嵌入、不拷代码；训练代码（`training/` 无 app exception）
  不搬进应用。
- **商用前待办**：homr 的 FAQ 明确提示训练数据许可要自己评估（DeepScoresV2 CC BY 4.0、OpenScore CC0、
  GrandStaff 在 HF 标 MIT、PDMX 公开领域子集、照片数据 CC BY-SA；ImageNet 预训练骨干条款未定）。
  这条列为对外发布前法务确认项，不阻塞本机研发评测。

## 2. 阶段计划（一项一项做，每项有交付和验收）

### P0 同台评测（1–2 天）

- 跑 homr 官方 CLI（1.0.0，CPU）在：
  - 自建 20 页 corpus（`clear/p01–p10` + `oldbook/p11–p20`）；
  - 真实样本：lagrima-p1、sor-op60-real（已有），再从 homr 的 `sheet-music-photos`
    取若干 1833–1929 公版扫描页（真实老教材）。
- 把 homr 输出的 MusicXML 用同一口径转 TSV，跑现有 `compare.py`，与我们 Kotlin 链并排：
  音符级 P/R/F1、小节级、时值、调号/拍号、按页/按类别错误表。同时记录耗时。
- 交付：`docs/handoff/omr-engine-benchmark.md` + 可复跑脚本。
- 验收：一张对比表 + 明确的「是否换 homr 内核」结论；许可结论写进文档（能用/风险项）。
- 当前阻碍：本机访问 GitHub release 下载 6 个模型太慢（约 60 KB/s）；用镜像预置模型后再跑。

### P1 JVM 接入 homr 完整链（3–5 天）

- 新增独立验证模块（建议 `tools/omr-homr`，不放 `core/omr`，保持 core 零平台依赖）：
  - 以 homr 参考实现为准，把「整页 → MusicXML」跑通；前置可选两条路径：
    (a) 整页直接喂 homr；(b) 先用现有 `LayoutDetector` 去掉 TAB 系统、裁出五线谱系统再喂，对比取优。
  - homr 输出 MusicXML → 现有 `MusicXML` 解析进内部模型；保留 TAB 不识别、不采用的红线。
  - 记录模型版本/hash、许可声明。
- 交付：单页命令；重复运行测试；在 20 页 corpus 上全量跑出数字。
- 验收：端到端进入现有曲库/看谱/校对链路；不要求本阶段达到准确率门槛，先保证链路和测量成立。

### P2 端上推理移植（1–2 周）

- 模型推理搬进 KMP 平台层：JVM 复用 `tools/omr-onnx` 的 ORT 适配器；Android 用 ORT Java；
  iOS 用 ORT Objective-C API；鸿蒙按 T-0601 走兼容层。分割网可选保留现成 ONNX ORT 实现。
- 推理链按 homr 拆模块移植，逐模块对照 Python 参考：
  segnet → staff 检测/去透视/关系模型（staff_relations 2 个 ONNX）→ transformer encoder/decoder
  → 序列解码 → MusicXML 生成；每个模块都要有与 Python 参考一致的对照测试（固定输入，结构/逐值比对）。
- 运行形态：后台导入任务 + 进度 + 取消 + 失败降级；单页目标 ≤60 秒（Andromr 约 30 秒/近期手机，
  平板实测校准）；不阻塞看谱。
- 许可落地：About/许可页声明 + AGPL 头 + 权重署名。
- 验收：JVM 与 homr Python 输出逐页对齐（差异逐条解释）；iPad 模拟器 / Android 模拟器可跑；
  「取消/失败不损坏曲库」测试通过。

### P3 吉他专用后处理与校对闭环（3–5 天，可与 P2 后半并行）

- 现有版面切分（五线谱/TAB 分离）保留，TAB 系统继续涂白跳过。
- 吉他谱号 8vb：homr 对 octave clef/8va 记号有限制，按吉他记谱规则在后处理显式处理
  （谱号读法、低八度换写），列入回归。
- 调号/拍号/声部/多音/延音线/连音线等进入内部模型并过现有乐理校验；错误/警告/提示三级。
- 指法圈号：现有 `OmrFingeringDetector` 挂在识别结果上（来源 `ORIGINAL_FINGERING`），
  不写进自动结果以外的字段；原图手写指法不写入自动结果（断言）。
- 原图区域定位：homr 只给粗略 `imgpos`；用谱表几何 + 像素框补出每个音符/小节的原图区域，
  校对界面点击可跳转（断言每个音符有 bbox）。
- 验收：识别 → 乐理校验 → 校对界面 → 保存/导出 MusicXML 端到端；每条要求有测试。

### P4 准确率验收与回归（3–5 天 + 后续迭代）

- 建 30 页清晰现代印刷谱集（作者方案口径）+ 10–20 页真实老教材扫描件（需用户提供或公版来源）。
- 指标：音符级 ≥92%（按音高/时值/调号/拍号/声部分项）；小节结构 ≥98%；
  单页约 40 音人工修正 ≤3 分钟（人工计时）；严重错误率；每类错误留最小复现。
- 不达标时的顺序：先按 homr 的诊断/调试输出归类错误 → 吉他专用规则（谱号 8vb、和弦、声部）→
  最后才考虑微调权重（微调后按 CC BY-SA 公开）或换引擎；不到处零敲碎打。
- 对外口径：达不到就写「辅助录入」，不宣称全自动。

## 3. 明确不做的事

- 不再自研识别模型、不继续给自写简化后处理堆启发式。
- 不识别 TAB（作者红线）；不引入第二真值。
- 不在这个阶段顺手改指法求解/排版/校准算法（各自按路线单独列计划）。

## 4. 识别完成后再做（逐个，不并行铺开）

1. T-0007 真机音频延迟实测 → T-0508 真机校准验收。
2. T-0303 安卓/鸿蒙外壳与文档选择器验证。
3. T-0601 鸿蒙兼容层测试。
4. 真机签名（Apple 证书）、试用组织与回滚（T-0603）。
5. 未达标性能项 N-11/N-20 等按打表逐项消。

## 5. 本计划落地后的第一动作

1. 解决模型下载（镜像/手工预置 6 个 ONNX 模型到 homr 缓存目录）。
2. 跑 P0 第 1 页对比，把真实数字写进 `omr-engine-benchmark.md`。
3. 按 P1 建 `tools/omr-homr` 骨架；同时更新 T-0008 / T-0507 备注指向本计划。

## 6. 执行记录

- 2026-12-14 P0 已执行，结果与限制见 `omr-engine-benchmark.md`：在 OSMD 真实排版清晰语料上
  homr F1 0.977（清晰 10 页）、0.894（合成退化 10 页），显著高于同图语料上的现有 Kotlin 链；
  但自研 `:ui:preview` 语料缺调号/拍号/符干/临时记号/连线，不能当 92% 验收语料；真实老教材
  扫描件仍待作者提供。
- P1 实际落在 `tools/omr-corpus` 的 `homr` 子命令（而非新开 `tools/omr-homr`，以守住 A6 写权
  边界）：外部 homr CLI → MusicXML → 现有 `MusicXmlScoreParser` → 内部 Score，跑通 20 页
  OSMD 语料与 `score-lint check/solve` 下游链路；详见 `omr-homr-p1.md`。
- 许可：P1 只调用 homr CLI，没有拷贝 homr 代码；P2 若移植 homr 代码，需作者先确认
  「Apache-2.0 主体 + 少量 AGPL-3.0 派生文件」的混排方案（见 `omr-homr-license.md`）。
- 2026-12-15：作者确认接受混排方案并批准 P2 开始。同日修正 P0 OSMD 语料（OSMD 3.0.0 对 8vb
  谱号的排版位移；修正后清晰集 F1/小节级 1.000/1.000，旧 0.977/0.867 作废），并发现/适配 homr
  输出把 clef-octave-change 折进音高的行为。作者同时提供了 `~/Downloads/曲谱`（25 份 PDF、
  1888 页）做真实曲谱全量扫描。P2 已落首个模块（homr 词表 Kotlin 移植 + 482 项对照测试）与许可
  文件，见 `omr-homr-p2.md`。

- 2026-12-15 晚：P2 M6 的 iOS 平台 ONNX Runtime 绑定、App 内识别入口（图片/PDF）与 P3 校对界面
  落地；真实页面/PDF 页在 iPad 模拟器完成识别、乐理校验、问题定位、SLUR→tie 修正、保存到
  曲库/打开；许可页与「关于」页落地。Android 外壳与逐音修正仍缺，详见
  `docs/handoff/omr-homr-p3.md` §4。
- 2026-12-15 第 30 批：补「清晰现代印刷谱 30 页」= OSMD 10 页（既有）+ GAPS 真实古典吉他 20 页
  （MIT，MusicXML 渲染；只留五线谱、transpose→8vb、每首前 20 小节）。30 页严格音符级
  F1 0.988（达到 ≥92%），严格小节级 0.862（更严口径未到 98%），小节数/边界 30/30 页一致；
  GAPS 自带 2177 个左手指法真值供后续评指法通道。见 `docs/handoff/omr-clear30.md`、ADR-017。
