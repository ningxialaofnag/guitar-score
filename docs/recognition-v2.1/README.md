# 大模型识谱链路 v2.1 · 开发手册

> **2026-12-22 最新研究进度（v2.3，第 10–12 轮）**：沿 [ROUTE-v2.3-SYMBOL-DETECTOR.md](ROUTE-v2.3-SYMBOL-DETECTOR.md) 的本地符号检测器 + 确定性几何/字形后处理，v12 在 **从未用过的 Sor 六页印刷谱（1107 个印刷有音高符头）** 得 **1100 命中，召回 99.368%、精确率 99.278%**；逐页 p1/p4 两项 98.8–98.9%、p5 精确率 98.020%，并非每页都过；79/1108 标红，8 个实际错误候选只有 4 个被标红。**这是节拍/声部以外的音高符头顺序子集离线研究证据，不是 K1–K6、不是产品端到端；没有接进 `core/recognition` 或切产品。** 明细：`evidence/route-detector-2026-12-22-v12/README.md`；v10/v11 中间账各自保留。下列更早的路线说明保留原日期与当时口径，不覆盖历史。

> **2026-12-22 路线变更（用户已同意）**：S2 主路从「整行宽条→单次 API」暂停，转为 [ROUTE-v2.2-HALF-LINE.md](ROUTE-v2.2-HALF-LINE.md) 的**半行分窗盲读**有界试验；先 G0 小样本准确率、G1 产品端点可复现、G2 速度，未过门不扩 15 页/整本。**2026-12-22 09:10 止损**：p011-s04 加基准提示后仅 17/20（三错均高置信未暴露），单系统 230s，G0/G2 不过、G1 未测，不再扩面。**09:13 用户新授权**：助手自主尝试、换方法/路线，不再就路线请示；但要求“个别人工校对可以，大范围人工校对不可接受”。因此继续以高自动准确、少量人工修正为目标探索新路，不把半自动大范围校对当退路、不宣称现路线产品可用。S1/S3/S4/缓存/V21-004 回放基线等程序资产保留。

> **2026-12-22 用户硬指标**：音标识识别准确率 **>95%（最好 >99%）**，单页识别 **<60 秒（越快越好）**。当前探索路线见 [ROUTE-v2.3-SYMBOL-DETECTOR.md](ROUTE-v2.3-SYMBOL-DETECTOR.md)：本地目标检测器原始输出 + 谱面几何，首版四估计多数投票音高子集 **92.64% 召回 / 94.62% 精确率，未达标**。**09:33 第二轮有界改进**：实际谱线/加线谱位 + 4096 候选（confidence≥0.25、未匹配才补）+ 严格形状门 + 升号作用域，同一 15 页 / 3151 音得到 **99.11% 召回 / 98.55% 精确率**（3123 命中，候选 3169；12 页≥99%，其中 8 页 100%，最弱 p02 94.70%）。召回过 >99%，精确率仍差 0.45 个百分点；**仍是离线音高子集研究原型，不是产品端到端验收**；逐页账、脚本与计时边界见 `evidence/route-detector-2026-12-22-v2/`。速度单列见 timing.json，不声称已成产品验收。

> **2026-12-22 09:47 第三轮 v3**：同一固定 15 页 / 3151 音，加谱线/加线 y 一致性校验（预期线 y 容差 4px、线上吸附 3.5px）+ 实心符头中心带连续墨宽门（mid≥0.5×sp）+ hi 空心门 conf≥0.6 + morph 垂直范围 ±5sp，得到 **3138/3151=99.587% 召回、3138/3156=99.430% 精确率**，两项总体过 99%、10 页双 100%；但 p02（97.727%/96.992%）、p14（99.246%/98.504%）、p13 等页仍非全过 99。**仍是离线音高子集研究原型，不是 K1–K6 或产品验收；阈值在同一固定样本上选择、无独立留出集。** 证据与复现：`evidence/route-detector-2026-12-22-v3/`。检测段沿用 v2 计时 10.55–16.54s/页（预切系统、不含 PDF/模型加载/后处理），不是完整产品端到端计时。

> 版本：1.0（2026-12-22 启动版）
> 性质：用户补订《古典吉他谱务系统改版技术路线 v2.1》的正式开发转译与落地约定。
> 权威顺序：用户补订原文 > 本手册 > 实施计划 > 任务卡；代码与测试不得越过用户补订原文。
> 本手册不改变冻结的 `contracts/` 既有契约、数据模型 F-01–F-13 与核心功能；新增识别契约放在 `contracts/recognition/`，与旧契约隔离，验收后由转换层接入现有 `Score`。

## 0. 启动依据与口径

- 2026-12-22 用户明确批准：「已经达到……那肯定要启动开发，启动这个项目」。
- 触发成绩沿用已经复算、冻结的 r218 评测：15 页、3151 个印刷有音高符头，经全谱独立复核；与最初整页盲读顺序一致 3139/3151 = **99.62%**。该数字只代表**评测稿的音高符头+顺序子集**，不是单次产品输出，也不是 v2.1 K1 全字段验收。本手册一律以 99.62% 为已核验口径。
- 本条启动令不把 r218 终稿、模型内盲审或离线脚本冒充产品结果；产品验收只看本手册第 8 节的 K1–K6 与性能实测。
- 旧开源 OMR（homr / `core/omr`）不再作为新路线。新链路验收前按第 7 节做隔离，不删除；验收通过后另立迁移任务移除其代码、模型、依赖与开关。
- 上一代 `core/llmomr` 的「整页/整行一次性大 JSON + 多轮高推理」不作为新路线主体；其可复用的解析、MusicXML 发射、ModelTransport 只能经新链路评审后复用，不能绕过新契约。**过渡期唯一例外（用户 2026-12-22 要求产品先成型、模型可配置）**：V21-011 只在现有产品模型网关增加协议适配（Anthropic / OpenAI 兼容：GLM、豆包等）与供应商参数，不改旧识别算法、不放宽门槛；新链路通过后统一收口。

## 1. 硬指标（只按实测说）

| 编号 | 定义 | 目标 |
|---|---|---|
| K1 | 一个音全对：音高（step+alter+octave）、时值（duration/type/dots/tuplet）、声部、小节号、顺序，全对才算 | 100% |
| K2 | 小节线位置、小节号、拍号/调号变化位置全对 | 100% |
| K3 | 按附录 A 逐类：标题、作曲者、编订者、说明、速度、指法圈号、pima、技法、圈号、页码等 | 100% |
| K4 | 连续多页/整本：小节连续、跨页 tie/slur、拍号调号衔接、页映射 | 100% |
| K5 | 每个识别的音都生成指法，无解音 0 | 100% |
| K6 | 单页中位 ≤60 s、最慢 ≤120 s；连续 10 页 ≤10 min；整本（150 页）初版 ≤120 min（稳定后标定） | 达标 |

预算初始：每页 ≤8 次调用（配置化），超限不得静默降级；缓存键含页图哈希、预处理版本、提示词版本、模型/参数、推理强度。任何速度优化都要给同页同真值的准确率前后对比与分段耗时；准确率退步立即撤回。验证阶段可以慢，但全过程必须计时。

## 2. 不可违反的铁律

1. **先验收再进下一步**：S1 不合格图不进 S2；每阶段出口判据不满足，不跳步、不扩大页集。
2. **程序与模型边界**：S1 渲染/几何/切行、S3 规则、S5 拼装全部是确定性代码；模型只在 S2 读图、S4 对红点给带证据的修正。
3. **原图不改**：原文件与原始字节永不覆盖；一切派生图带参数、版本、前后哈希、回原页坐标变换；Evidence 可回放。
4. **不懂就红**：读不清写 `uncertain`；规则矛盾写 `Violation`；未知符号进 `unknownSymbols`。不得猜、不得静默清零、不得把推断写成看到。
5. **模型不决定流程**：固定流水线；至少保留 S2 识别 + S4 校核两步；不得让模型改契约、改铁律、改配置、写库。
6. **终审最高档**：终审员实际请求当前模型最高支持推理档；请求/缓存/证据里的推理强度必须是真实发送值，不能只改界面。
7. **可复现**：同页、同提示词、同模型参数输出同样结果；缓存、版本号、原始响应、token、耗时全留证；删除/改动自动修正留审计账、可撤。
8. **不编数字**：没有同口径实测不写准确率、耗时、成本；不把单页 100% 当整本。

## 3. 架构与模块

```
core/recognition/                 KMP 公共核心，零平台依赖
  preprocess/   S1 页面几何、切行、质量检查、PageManifest
  identify/     S2 严格 JSON 解析、LineResult、调用器接口
  validate/     S3 R-01…R-13、Violation
  verify/       S4 自动纠错/终审/预算/缓存
  assemble/     S5 拼小节、拼页、输出内部 Score/待补清单
  evidence/     调用记录、证据包、缓存键
  agent/        四角色提示词、工具白名单适配
skills/score-image-prep/          S1 修图技能（SKILL.md + 可执行脚本）
tools/recognition-cli/            JVM 装配/验收入口（纯 JVM，平台适配器只在这里）
contracts/recognition/            新链路契约（schema + IDL 说明 + 校验）
```

- `core/recognition` 只依赖 `contracts`、`contracts/recognition`、`:core:model`、允许的 KMP 公共库；不依赖 Android/iOS/JVM 标准库、不访问文件网络、不读环境变量。
- 平台层（宿主 HTTP、PDF 解码、PNG/JPEG 编码、文件系统）通过接口注入，放在 `tools/recognition-cli` 或 App 适配层。与现有 `core/llmomr` 的 `ModelTransport` 可评估复用，但传输模型必须支持多轮 tool-result/图像回传。
- 新模块先注册到 `settings.gradle.kts` 与依赖白名单；用单独 `:core:recognition:jvmTest` 验证，再保证 `iosSimulatorArm64` 编译。ohos 沿用现有开关。
- 本手册阶段内不修改 `core/omr`、`core/llmomr`、`ui`、`ios` 的产品行为；接入与切换单独任务、单独验收。

## 4. 必交契约（先定后写）

放在 `contracts/recognition/`，版本独立，采用 JSON Schema draft 2020-12 + KMP common 值类；每个根对象带 `schema_version`。最低集合：

1. **PageManifest**：`pageIndex`、`pageId`、`source{fileHash,widthPx,heightPx,dpi}`、`renderDpi`、`systems[]`（`systemId`、`order`、`bboxInPage`、`cropRef`、`cropSha256`、`transform{offset,scale,rotation/透视}`、`lineSpacingPx`）、`noStaff`、`quality{status:pass/reject, checks[]}`、`warnings[]`、`stageVersions[]`。
2. **LineResult**：`systemId`、`cropHash`、`schemaVersion`、`modelId/promptVersion`、clef/key/time、`measures[]`（number/barlineEnd/events/texts/unknownSymbols/warnings）、每个事件含 `step/alter/octave/duration/type/dots/rest/grace/voice/tie/slur/tuplet/bbox/confidence`、指法/技法字段可空；bbox 为行内归一化坐标并可回原页。
3. **Violation**：`code R-01…R-13`、`severity error|warning`、`page`、`systemId`、`measure`、`bboxInPage`、`message`、`evidence`。
4. **RecognitionEvidence**：`pageIndex/pageId/sourceHash`、`stages[]`、每次调用 `{stage,systemId,cropHash,modelId,modelVersion,promptVersion,promptHash,reasoningEffort,paramsHash,startedAt,latencyMs,tokenIn,tokenOut,cost,rawResponseHash,cacheHit,error}`、`violations[]`、`corrections[]`、`pendingList[]`、`resultHash`。
5. **函数签名**（Kotlin common）：`preprocessPage`、`recognizeSystem`、`validateSystem`、`verifyViolation`、`assembleScore`。实现前先写行为契约与符合性测试；任何字段增改先改契约与版本。

`bboxInPage` 是校对、SourceLink、批注的唯一坐标依据；S2/S4 的 bbox 必须经 `transform` 回投原页。禁止模型自报 bbox 直接作为裁图依据；裁图只用程序验证过的几何 + 对模型 bbox 做程序核对后的映射。

## 5. S1–S5 落地要点

### S1 修图技能（第一入口）

- 交付 `skills/score-image-prep/SKILL.md` + 可执行脚本；同时落 `core/recognition/preprocess/` 纯 KMP 几何核心与测试。技能里的步骤、参数、阈值、编号全部是权威说明；代码常量必须带 `configVersion`。
- 输入类型先判：PDF（矢量/扫描）、图片、拍照（EXIF/倾斜/透视/阴影）。核心不直接解码 PDF；宿主按页渲染后交给核心。
- 步骤：EXIF/内容定向 → 由谱线估斜、小幅去斜（<0.1° 不重采样）→ 温和背景归一/对比（不做破坏性二值化）→ 裁页边/非谱面 → 以 600dpi 等价尺度切系统 → 每系统上下 padding → 质量检查 → PageManifest。
- 编号：`p{页序号3位}`、`pXXX-sNN`；同一页重处理带 `preprocessVersion`，不覆盖旧产物。派生图用无损 PNG；文件不重压 JPEG。
- 合格/拒收：分辨率、线距、残余倾斜、行数、裁切完整、对比度/锐度、信息保持（对照处理前后）；过暗/过曝/模糊/重影/缺角/遮挡/不能分行 → `reject` 并给可读原因；无谱线 → `no_staff` 跳过不算失败。初始阈值必须集中配置并在同图 A/B 中实测标定，不能只凭肉眼。
- TAB/六线谱区域不识别：裁图只含五线谱系统（及必要的谱号/调号/拍号/文字符号上下文，按 S2 需要另给整页缩略图）。

### S2 识别（智能体）

- 一行一调；输入本行经验证裁图 + 上一行末有效谱号/调号/拍号 hint + 符号总表 + schema。必须支持多轮工具化看图：程序白名单 `crop_zoom/get_line_hint/symbol_table_lookup/report_uncertain`（第二意见可选、有预算），模型不直接读文件、不写库。
- 输出严格 JSON 的 `LineResult`，先保证音高符头与顺序（当前里程碑），再把时值/声部/文字/指法/技法逐项接入；**不得把缺失字段伪装为已识别**。不确定项必须带 bbox/原因进入 S4。
- 每调用保存模型、版本、提示词哈希、推理强度、token、耗时、原始响应；解析失败按一次重试上限处理，不静默修补。

### S3 规则校验（代码）

- 实现 R-01…R-13（时值拍号、小节号连续、调号位置、临时记号作用域、声部、tie/slur、指法归属、bbox、合法时值、文字位置、unknownSymbols、行/页衔接）；只做白名单规则修正，其余全部路由到 S4/人工。
- Violation 是路由信号，不是失败，也不是音高真值；规则不能自证音高全对。

### S4 自动纠错/终审（程序控制的闭环）

- 标红来源：S3 Violation、模型 uncertain/低置信/voiceUncertain、unknownSymbols、文字符号漏认、独立盲读/第二意见差异、终审/抽检异常。
- 对每个红点：程序按原页坐标裁更高清局部（±1 小节）→ 校核员给带原图依据的修正/uncertain/rule_false_positive → 程序接受后写审计账并立即重跑 S3 与必要复核 → 预算内仍不过 → 新上下文最高推理档终审 → 再验；仍未解决进 `pendingList` 交人工，不得伪装通过。
- 校核员/终审员只改红点；所有改动含原值、新值、依据、图块哈希、轮次、时间和推理强度；不得静默删除旧 uncertainty。

### S5 汇总与输出

- 行→系统→页→整本，保留原谱页→排版页映射；反复/一二房原样保留；输出内部 Score、MusicXML、证据包、pendingList。
- 元信息原文保留；低于确认门限的音保留并标 uncertain；无指法音不卡整本，进待补清单；旧 `Score` 接入走转换层并保持既有契约。

## 6. 配置、缓存与安全

- provider/baseUrl/apiKey/model/参数只在宿主配置；代码里不写密钥、不把 token 写日志或证据。
- 读谱员、校核员、终审员、第二意见员可分别配置模型、提示词版本、推理强度；终审默认实际发送当前模型最高档。
- 缓存键：`页/裁图SHA-256 + preprocessVersion + promptVersion + modelId/modelVersion + 请求参数 + reasoningEffort`；同键不重跑，断点续跑，可回放。低档结果不得顶最高档。
- 超时/限流/5xx 只退避重试 1 次；单页失败不拖死整本；隐私上传开关在网络适配层，本地证据包必存。

## 7. 与现有系统对接及旧路线退出

- **保留**：冻结 `contracts/` 既有数据模型、MusicXML 解析/导出、乐理校验器（扩 R 规则另立适配）、指法求解、双谱表排版、校对页、原谱库、分页/SourceLink、识别队列。
- **新增隔离**：先新增 `core/recognition` 与 `skills/score-image-prep`，不替换产品现有识别算法；新链路通过后由单独迁移任务切换校对页/队列并保留可回滚开关一个版本。切换验收前旧 `core/omr` 只读；`core/llmomr` 仅允许 V21-011 模型协议适配与 V21-012 配置入口这类过渡性产品接通，不再新增旧识别算法特性。
- **退出条件**：K1–K6、§15 性能与样本集验收全通过且可回滚演练通过；之后移除 `core/omr` homr/ONNX/layout 旧逻辑、模型文件、发行依赖、许可随包清单及用户可切换入口。绝不提前删除、不把旧 OMR 作为新链路兜底。

## 8. 测试与阶段出口

- 每阶段必须有：单元/契约测试、固定真值回归报告（同页同模型与参数）、性能/调用/费用分段账、失败案例库、可复现命令和证据哈希。测试只允许改期望以修正经盲订确认的真值，不得为变绿放宽阈值。
- 样本集：3 类书型（清晰印刷/歪斜扫描/带 TAB 与多声部）各 5–10 页 + 连续 10 页 + 整本 ≥50 页；先用清晰印刷谱锁定 S1/S2，再扩类。
- 阶段出口：
  1. **P0 契约/骨架**：本手册与计划批准，契约校验通过，`core/recognition` 空骨架三端可编译，基线测试可跑。
  2. **P1 S1**：真实清晰谱 15 页全部 `pass`，切行/坐标/哈希回原页逐项对；TAB 不混入；坏图能 `reject`，无谱页 `no_staff`；同图 A/B 记录。
  3. **P2 S2+S3**：一行一调可复现，严格 JSON、音高符头+顺序达过程目标并量化；规则 R-01–R-13 测试覆盖；当前里程碑不宣称 K1。
  4. **P3 S4 闭环**：标红→局部高清→修正→重验→最高档终审→pendingList 全留痕；预算/缓存/断点测试过。
  5. **P4 S5+性能/迁移**：整本 K1–K6 与速度全达标后，才切换产品识别并执行旧 OMR 退出。
- 当前最高优先：先做 P0/P1。任何进一步扩页、换模型、加提示词都要回到对应阶段出口，不跳过 S1。

## 9. 本轮完成项 / 待决点

- 本轮：建立本手册与 [实施计划](IMPLEMENTATION-PLAN.md)；新契约、S1 技能与代码按任务卡推进，见计划状态。
- 需要负责人后续确认（不阻塞 P0/P1）：产品模型网关的 endpoint/apiKey 由宿主注入的配置方案；真值人工抽检签核人；旧 OMR 退出时间表与新识别在校对页的切换窗口。

> 依据文件：`/Users/kevin/Documents/古典吉他谱务系统改版技术路线_v2.1_用户补订.md`；r218 评测证据在 `/Users/kevin/Documents/musvit-eval/final/README-r218.md` 与 `MANIFEST-r218.json`。
