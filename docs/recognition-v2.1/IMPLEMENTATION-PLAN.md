# 大模型识谱链路 v2.1 · 实施计划

> **2026-12-22 路线变更（用户已同意）**：原 S2「整行宽条→单次 API」主路暂停，改为 [ROUTE-v2.2-HALF-LINE.md](ROUTE-v2.2-HALF-LINE.md) 的**半行分窗盲读**有界试验。本计划中的 V21-401~403 程序资产保留复用；V21-202 真实整行探针不合格仍为事实；未过小实验 G0–G3 不跑全谱/整本，不再换模型豪赌。**2026-12-22 09:10：半行路线唯一受控对照完成，难例 17/20、230s，G0/G2 仍不过，已按止损线停止扩面；识谱产品形态待用户决定，V21-203/501 等不沿旧路线擅自推进。** 以下为原 v2.1 存量状态，除路线变更说明外不重写历史。

> 版本：1.0（2026-12-22 启动）。依据：[开发手册](README.md)、用户补订 v2.1。状态列只在有代码/测试/证据后改「完成」。
> 路径：`core/recognition/`（新 KMP 模块）、`contracts/recognition/`、`skills/score-image-prep/`、`tools/recognition-cli/`。
>
> **2026-12-22 用户补充优先级**：产品先成型、先能端到端用起来，再打磨细节；模型必须可由用户配置（GLM、火山引擎豆包、OpenAI 兼容端点等）。因此先做「可运行垂直主链 + 可配置多模型网关」，不把 S1 参数标定或 K1 100% 当作启动前置；但在产品里如实标注试验/未达 100% 的项，不把评测 99.62% 写成产品验收。精度、速度、K1–K6 仍是同一目标，主链贯通后按同口径逐项打磨。

## 阶段与任务卡

### P0 · 契约、骨架、门禁（先做）

| 卡号 | 内容 | 交付物 | 验收 | 依赖 | 状态 |
|---|---|---|---|---|---|
| V21-001 | 转译开发手册与实施计划 | `docs/recognition-v2.1/{README,IMPLEMENTATION-PLAN}.md` | 与用户补订/K1–K6/铁律一致；启动依据为 2026-12-22 用户批准 | — | 本轮 |
| V21-002 | 识别契约 `PageManifest/LineResult/Violation/RecognitionEvidence` | `contracts/recognition/*.schema.json` + 校验脚本 | draft 2020-12 校验通过、必填/枚举/版本/坐标字段有哨兵测试；不改旧 contracts 字段 | V21-001 | 待开 |
| V21-003 | `:core:recognition` KMP 模块骨架与五函数接口 | `settings.gradle.kts`、`core/recognition/build.gradle.kts`、common 源码与测试 | `:core:recognition:jvmTest` 通过；`checkCoreDependencies` 通过；ios arm64/sim 至少编译一次 | V21-002 | 已完成（10 项单测；jvm + iosArm64 + iosSimulatorArm64 通过） |
| V21-004 | 回放基准与证据哈希基础 | `tools/recognition-cli` 或测试 fixture 加载器 | 同输入同哈希、可复现，不写产品库 | V21-003 | **已完成（P0 基础设施）**：新增离线 `replay-baseline --fixture [--output] [--expect]`；同次读入字节供评分+哈希，输出无绝对路径/时间；绑定 truth/results 原始字节、评分报告哈希与基线哈希，已有不同基线拒绝覆盖、期望篡改报错；不联网/不调模型/不碰产品曲库。真实固定夹具回放 `baseline_sha256=bd8743c7…e435`，测试 CLI 7/7（新增3）、核心 129/129；见 `V21-004-REPLAY-BASELINE.md`。发现历史 result/meta 模型标识不一致登记 D-045（只登记） |
| V21-011 | 过渡期产品模型网关：`protocol=anthropic / openai`、OpenAI 兼容 `/chat/completions`（国内外云厂商与本地/自托管服务）、可配认证、`extra_body` 供应商参数 | `core/llmomr` 传输/配置解析 + 单测 + 用户配置说明 | 开放式任意兼容端点，不限定两三家；本地免鉴权不发认证头；现有 App 配置文件不换代码即可选协议；不泄露 token；解析/错误/响应 usage 测试通过 | V21-001 | 扩展完成：官方/兼容/本地/自定义均可配；URL 支持完整 Azure 查询串与 Anthropic 完整 `/v1/messages`；8 项传输单测通过。**未真实联网调用任何模型**（无密钥），待用户填入配置后实测 |
| V21-012 | 应用内模型配置入口（开放式供应商模板 + 任意端点/模型/密钥/认证/请求头/档位；密钥只存本机应用私有文件） | 设置页/模型配置页 + 文档 | 页面可按国内外/本地/自定义筛模板并改任意字段；本地可无 Key；切换供应商不沿用旧密钥；不把密钥写日志/证据 | V21-011 | 扩展完成：31 个模板（国内 9 / 国外 13 / 本地 7 / 自定义 2），地区筛选、协议/端点/模型/Key/免鉴权开关/extra_body/高级认证头/前缀/extra_headers/保存/测试；配置草稿与目录共 11 项单测通过；jvm 编译/测试通过；已重打 simulator 包并截图 `evidence/v21-013-model-catalog-all.png`。**尚未注入点击/输入验证全部按钮，也未用真实密钥联网** |

### P1 · S1 修图技能与纯 KMP 预处理

| 卡号 | 内容 | 交付物 | 验收 | 依赖 | 状态 |
|---|---|---|---|---|---|
| V21-101 | `skills/score-image-prep/SKILL.md` + `scripts/prepare_page.py` | 可加载技能说明、输入识别、步骤、阈值、编号编码、失败退回、A/B | 命令可处理 PDF/PNG；生成 PageManifest 与系统无损 PNG；原文件 SHA-256 不变；缺页/无谱/坏图有明确状态 | V21-002 | 已完成（命令行 + 纯 JVM 宿主 `tools/recognition-cli`；PNG/PDF/两页 `--all-pages` 实跑，13 份 manifest 经 draft 2020-12 校验与哈希核对；详见 `S1-IMPLEMENTATION.md`。真实页 A/B 留 V21-103） |
| V21-102 | 纯 KMP S1 几何核心 | `core/recognition/preprocess/` | 合成谱图：五线谱检测、切行、padding 不切符头/加线、坐标变换可逆、无谱 `no_staff`、过暗/模糊 `reject` | V21-003 | 已完成（v0.2：JVM 28 项测试 0 失败；0.4°/超限斜页/TAB/空白/过暗/过曝/模糊/加线符头 padding/TAB 护栏覆盖；JVM+iOS arm64+sim+Android 编译通过） |
| V21-103 | 真实页阈值标定与 A/B | `docs/recognition-v2.1/S1-CALIBRATION.md` + 测试 + `evidence/v21-103/` | 清晰印刷 15 页可切行，TAB 不进系统图；参数与版本入 manifest；不靠肉眼宣称 | V21-101/102 | **已完成**：原 PDF 经 CLI 直接 15/15 pass、63 个五线谱系统、63 个 TAB 区域全部排除；15 份 manifest draft 2020-12 校验 0 错误、63 张裁图哈希/尺寸/回投一致；A/B 基线 v0.1 仅 6/15 pass、7 系统，中间态 9 张含 TAB 标注，终版 0 残留；局限与逐页证据见报告（只覆盖该 15 页 600dpi 清晰正立印刷谱） |

### P2 · S2 识别与 S3 规则校验

| 卡号 | 内容 | 交付物 | 验收 | 依赖 | 状态 |
|---|---|---|---|---|---|
| V21-201 | `LineResult` 严格解析 + 多轮工具白名单调用器 | `core/recognition/identify/`、`agent/` | 一行一调；JSON 解析失败有界；tool 白名单；模型不直接读文件/写库；请求日志含模型/版本/推理强度/哈希 | V21-003 | 已完成（严格 JSON + 冻结 LineResult schema 逐字段解析；一行一审多轮白名单工具调用器与 trace；48/48 JVM 测试、iOS arm64/sim + Android main 编译、依赖检查通过；未真实联网/未写正式提示词，见 `S2-IDENTIFY-BASE.md`） |
| V21-202 | 当前里程碑：音高符头逐音登记 + 顺序 | S2 行 prompt/schema 子集、证据字段 | 固定清晰页逐行真值对比，漏/多/错分列；uncertain 单列；不得宣称 K1 | V21-201 | **部分完成/真实结果不合格**：正式行提示词 v21-s2-pitch-1.0.0、严格 LineResult 当前子集填法、`PitchLineEvaluator`（漏/多/错/不确定/无效分列）、第 1 页 4 系统 173 音固定逐行真值、`score-pitch` CLI 与自检报告已落盘；61 项核心测试 + 4 项 CLI 测试通过。真实首行探针 `p000-s01`：9.368 s、30 真值对 6（漏 9/错 15，21 候选全高置信），另外 3 行未跑；**未接产品传输、未达里程碑，见 `V21-202-CURRENT-MILESTONE.md` 与 D-043** |
| V21-301 | R-01…R-13 校验器与 Violation | `core/recognition/validate/` 测试 | 每条规则有正/反例；只白名单修正；红点进入 S4 路由 | V21-201 | **已完成（现有冻结字段范围内）**：纯 KMP `Rational` + `RecognitionRuleValidator`；13 条规则全部有正反例，37 个新测试，核心 98/98、CLI 4/4；JVM/iOS arm64/sim/Android 与依赖检查通过。只读、无自动改写、Violation 只路由；跨行 tie/slur 用 `RuleCarry`，`bboxInPage` 待 V21-401 回投；R-03/R-04/R-05/R-08 的契约字段缺口登记 D-044，见 `S3-RULES.md` |
| V21-203 | 时值/声部/文字/指法/符号接入 | LineResult 全字段解析与校验 | 逐品类召回与 K1–K4 预备评测；单页 100% 不代表整本 | V21-202/301 | 待开 |

### P3 · S4 自动纠错 / 终审 / 缓存

| 卡号 | 内容 | 交付物 | 验收 | 依赖 | 状态 |
|---|---|---|---|---|---|
| V21-401 | 标红来源合并 + 局部高清裁图 | `core/recognition/verify/` | S3/uncertain/漏认/盲读差异/终审全部可入红点；裁图坐标回原页 | V21-201/301 | **已完成**：`RedPointCollector` 七类来源、同事件/同域 IoU 合并、错页/错系统拒绝；`EvidenceCropPlanner` 经 manifest transform 回投、±1 小节、原页原像素裁切并给确定性 PNG/哈希。8 个新测试，核心 106/106、CLI 4/4；JVM/iOS arm64/sim/Android 与依赖检查通过，见 `S4-REDPOINTS.md` |
| V21-402 | 程序闭环：校核→修正→S3 重验→终审→再验→pendingList | verify 引擎 + 审计账 | 每次修改留原值/新值/依据/图/轮次；旧不确定不静默清零；预算上限后不伪装通过 | V21-401 | **已完成（程序侧）**：纯 KMP `S4VerificationEngine` + `S4AuditLedger`，白名单 Replace/Insert/RemoveEvent/RemoveUnknownSymbol、失败重验回滚留账、最高档终审再验、预算内重试、pendingList、冻结 `RecognitionEvidence` 组装；14 个新测试（脚本化 reviewer，非真实模型），核心 120/120、CLI 4/4；JVM/iOS arm64/sim/Android 与依赖检查通过，见 `S4-VERIFY-LOOP.md`。真实模型校核适配器/提示词未做 |
| V21-403 | 缓存/断点/证据包/费用计时 | evidence + cache | 键含图像/预处理/提示词/模型/参数/推理强度；同键不重跑；最低档不冒充最高档；失败页不拖死整本 | V21-402 | **已完成（核心基础设施）**：纯 KMP `evidence/` 缓存键/line 指纹、S4 缓存包装器（同键不重跑、low/high 不同键、命中 0 token/0 费用并写 cacheHit）、确定性 `RecognitionEvidence` JSON 与三文件证据包/哈希校验、整本 runner（逐页失败隔离+每页断点+续跑跳过成功页+输入指纹变更重跑）；9 个新测试，核心 129/129、CLI 4/4，JVM/iOS arm64/sim/Android 与依赖检查通过，见 `S4-EVIDENCE-CACHE.md`。仅内存 store，无真实模型/磁盘实现 |

### P4 · S5 汇总、性能、切换与旧 OMR 退出

| 卡号 | 内容 | 交付物 | 验收 | 依赖 | 状态 |
|---|---|---|---|---|---|
| V21-501 | 行→系统→页→整本汇总 + Score/MusicXML 转换 | `core/recognition/assemble/` + `contracts` 转换层 | 小节号/页映射/跨页 tie/slur；未知节点保留；不改冻结契约 | V21-203 | 待开 |
| V21-502 | K1–K6 与性能/成本实测 | 指标卡、固定真值回归、失败案例库 | 3 类书型 + 连续 10 页 + ≥50 页整本；准确率与速度双硬指标同时达标 | V21-501/403 | 待开 |
| V21-503 | 产品识别切换（可回滚一个版本） | 校对页/队列/设置适配；开关隔离 | 新链路验收通过后才切；用户可回滚；旧 OMR 不作为新链路兜底 | V21-502 | 待开 |
| V21-504 | 移除旧 OMR 依赖/模型/入口 | 构建、发行包、许可清单、回归报告 | 验收和回滚演练通过后执行；删除范围另审 | V21-503 | 待开（后置） |

## 当前进度（每轮收尾更新）

- 2026-12-22 07:17 · 用户批准启动；V21-001 手册与计划落盘。
- 2026-12-22 07:21 · V21-002 契约与校验通过并盖章；V21-003 模块骨架 + 10 项单测 + jvm/iosArm64/iosSimulatorArm64 编译通过。按用户「先产品成型、模型可配置」新增 V21-011/012。
- 2026-12-22 07:24 · V21-011 模型网关代码完成：OpenAI 兼容传输 + App/CLI 协议选择 + `extra_body`/`send_reasoning_effort`；单测与 JVM 编译通过，配置模板见 `MODEL-PROVIDERS.md`。未做真实供应商联网测试。下一步 V21-012 应用内配置页 → S1/S2/S4 垂直贯通。
- 2026-12-22 07:30 · V21-012 应用内配置页代码完成：`ModelProviderScreen` + 设置入口 + 三平台写回实际；配置草稿纯逻辑单测通过，app JVM/iOS 模拟器目标编译通过。未做真实页面实点/截图，未用真实密钥测试。下一步：模拟器实点验收配置页；随后 S1/S2/S4 垂直贯通（优先把可运行产品主链接通）。
- 2026-12-22 07:31 · 模拟器 debug 包实装并截图：`--skip-guide --settings` 设置页有「识别模型与 API Key → 配置 ›」；`--model-config` 直达配置页，默认 DeepSeek、3 预设、表单、保存/测试按钮全部可见（`evidence/v21-012-*.png`）。无头模拟器不能注入点击，按钮/落盘交互仍只由纯逻辑单测 + 编译覆盖；真实 GLM/豆包需用户密钥后实测。
- 2026-12-22 · 用户要求模型配置「不仅两三家，国内外和本地的 Ollama 都要支持」。V21-011/012 扩为开放式：31 个可改模板（含 Ollama/LM Studio/vLLM/llama.cpp/SGLang/LocalAI/Jan、国内与国外主流兼容端点、两种自定义）；UI 可按地区筛选；支持免 Key 本地服务、自定义认证头/前缀/请求头；切换供应商自动清旧密钥与私有参数；Azure 查询串端点不重复拼接。`core:llmomr` 传输 8 项、App 模型配置/目录 11 项测试通过；simulator 重打包与全量模板页截图见 `evidence/v21-013-model-catalog-all.png`。仍无真实第三方密钥，联网能力未实测。
- 2026-12-22 · **V21-102 + V21-101 完成**：纯 KMP S1（质量门、投影估斜、五线/六线分组、内容扩展+padding、坐标回投、SHA-256 与确定性 PNG）落盘；JVM 宿主 CLI 与 `score-image-prep` 技能接通。`core:recognition:jvmTest` 27/27，JVM/iOS arm64/iOS sim/Android 编译与依赖检查通过；合成 PNG/PDF/两页 PDF 真跑，13 份 manifest schema 校验与裁图哈希全对，TAB 跳过/无谱与拒收状态、旧产物不覆盖均已验证。**仍属合成夹具，无真实 15 页标定，未宣称 P1 出口或 K1–K6 通过**；下一步 **V21-103 真实清晰页阈值标定与 A/B**（需可用的 15 页清晰谱样本；先用真实样张记录阈值与切行，不用合成冒充真实）。
- 2026-12-22 · **V21-103 完成，S1 收尾**：真实《彝族舞曲》15 页 600dpi，原 PDF 直接经 CLI `--all-pages` 与独立灰度渲染逐页两路均 15/15 pass、63 系统；v0.2 行带投影阈值 + TAB 等距线/标注簇护栏落盘，63 个 TAB 全部排除且保留力度/踏板/P.M./指法。`core:recognition:jvmTest` 28/28、CLI 测试 1/1，iOS arm64/sim、Android main 与 `checkCoreDependencies` 通过；校准报告与 manifest/叠加图/边界图证据入库 `docs/recognition-v2.1/evidence/v21-103/`。**按用户指示在 S1 完成后暂停，不自动启动 S2；下一步需讨论开发手册与通宵成果后再定。**
- 2026-12-22 · **V21-103 后继续，V21-201 完成**：新增纯 KMP 严格 JSON、`LineResult` 冻结 schema 解析、模型/工具协议、四个程序白名单工具（crop_zoom/get_line_hint/symbol_table_lookup/report_uncertain）与一行一审调用器（多轮工具、解析重问有界、调用预算、trace 模型/版本/实际推理强度/提示词与请求响应哈希）。`core:recognition:jvmTest` **48/48**，iOS arm64/simulator、Android main 与 `checkCoreDependencies` 通过；报告见 `S2-IDENTIFY-BASE.md`。**未真实联网、未写正式提示词、未接产品按钮、未宣布准确率/S2 验收**；下一轮 V21-202（固定清晰页逐行真值 + 当前里程碑行 prompt/schema 子集）。
- 2026-12-22 · **V21-202 代码/真值/评分器完成，真实模型实测待配置**：新增 `PitchLinePromptFactory`（v21-s2-pitch-1.0.0，冻结 LineResult 内明确占位未识别字段）、`PitchLineEvaluator`（编辑对齐，漏/多/错/低置信度与自报不确定单列）、固定第 1 页 4 系统/173 音逐行真值与 `score-pitch` CLI。`core:recognition:jvmTest` **61/61**、CLI test **4/4**；夹具自检 173/173 仅证明评分链路自洽（`fixture-harness-selfcheck`，报告 `k1_claim=false`），**不是模型准确率**。仍缺真实模型传输/配置与 15 页逐行实跑，未宣布 S2/P2/K1；下一轮转 V21-301 规则校验，真实模型实测待端点就绪后补。
- 2026-12-22 · **V21-202 真实模型首行探针结果不合格**：临时宿主探针以 DeepSeek Flash 官方端点按正式提示词读 `p000-s01`，9.368 s 返回 21 个候选，对 30 个真值仅 6 正确、漏 9、错 15（全高置信），另 3 行未跑；原始元数据与评分报告入 `evidence/v21-202/model-probe-2026-12-22/`，登记 D-043。该证据否定当前模型+读法可交付，但非产品传输/正式验收账；**不改路线/模型**，按计划继续不依赖模型的 V21-301 规则校验，真实识别硬阻塞待用户决定。
- 2026-12-22 · **V21-301 已完成（现有冻结字段范围内）**：新增纯 KMP `validate/`，R-01…R-13 全部逐条正反例，精确有理数时值/拍号/附点/三连音、弱起、跨行 tie/slur carry、只读 Violation 路由；37 个新测试，`:core:recognition:jvmTest` **98/98**、CLI **4/4**，iOS arm64/sim、Android main、依赖检查通过。契约缺显式临时记号/符干方向/独立指法框等字段，已登记 D-044；不宣称完整覆盖这些语义，不自动改任何结果。下一步 V21-401（标红来源合并+局部高清裁图），真实模型硬阻塞 D-043 仍在。
- 2026-12-22 · **V21-401 完成**：新增纯 KMP `verify/`，七类标红来源（S3、uncertain、低置信、未知符号、漏认、盲读差异、终审异常）统一归并；保持全部 triggers、错页/错系统拒绝、无 bbox 红点不丢；局部裁图只用程序 transform 回投并核对 S1 可信框，按 ±1 小节、2 行距 padding 从原页原像素裁切，确定性 PNG 字节 SHA-256 可直接入 S4 审计。8 个新测试，`:core:recognition:jvmTest` **106/106**、CLI **4/4**，iOS arm64/sim、Android main、依赖检查通过，见 `S4-REDPOINTS.md`。下一步 V21-402 程序闭环；真实模型 D-043 仍为硬阻塞。
- 2026-12-22 · **V21-402 程序侧完成**：新增纯 KMP `S4VerificationEngine`/`S4AuditLedger`，实现标红裁图→校核提案→白名单修改→S3 重验→（失败回滚留账）→预算内重试→最高档终审再验→pendingList；每次调用/修改/拒绝都有记录，旧 uncertainties 不删除，规则误报按语义指纹核对且只可对纯 S3 红点（修正后 Violation 重编号不误删），预算用完不伪装通过，可组装冻结 `RecognitionEvidence` DTO。14 个新测试（fake/scripted reviewer），`:core:recognition:jvmTest` **120/120**、CLI **4/4**，iOS arm64/sim、Android main、依赖检查通过，见 `S4-VERIFY-LOOP.md`。**未接真实模型校核适配器/提示词、未联网、未在真实谱跑 S4**；下一计划项 V21-403 缓存/断点/证据包，真实识别硬阻塞 D-043 仍在。
- 2026-12-22 · **V21-403 完成（核心基础设施）**：新增纯 KMP `evidence/`：`RecognitionCacheKeyMaterial` 覆盖图像/预处理/提示词版本与哈希/模型版本/参数/真实推理强度；`CachingS4RedPointReviewer` 同键不调下层，low/high 不同键不串用，命中写 `cacheHit=true`、token/cost/latency=0 且保留原响应哈希；`RecognitionEvidenceJson` 确定性编码冻结证据 DTO，`RecognitionEvidenceBundleBuilder` 产 evidence/result(可选)/checksums 三文件及 bundle 哈希；`RecognitionBookRunner` 单页失败隔离、每页断点、续跑跳过成功页、输入指纹变更重跑、费用仅完整时汇总。S2 trace cacheKey 补齐 preprocessVersion/sourceHash/promptVersion。9 个新测试，`:core:recognition:jvmTest` **129/129**、CLI **4/4**，iOS arm64/sim、Android main、依赖检查通过，见 `S4-EVIDENCE-CACHE.md`。仅内存 store；无真实模型/磁盘实现；D-043 仍在，下一步评估 V21-203/V21-501 的可推进边界。
- 2026-12-22 09:10 · **路线 v2.2 有界试验收尾（计划出处：ROUTE-v2.2 §3–4；非功能卡完成）**：① 完成项：p011-s04 唯一受控对照加明确高音谱号/无升降调号/记谱八度基准，同一两张图同哈希，新独立子代理首遍盲读 **17/20**（精确率/召回率 85%，三处纯四度错读全部高置信、uncertain 为空），相对上次 0/20 有部分改善但 G0 不过；单系统 **230s**、>60s/窗且>120s/页，G2 不过；G1 产品端点未测。证据 `evidence/route-probe-2026-12-22/p11-s04-hint-reader.json` 与 README；未改代码、未跑整本、未换模型。② 新登记问题：无新增产品缺陷；试验失败事实与残余错误已留档。③ 下一轮计划项：**停在路线降级报告，待用户决定是否接受半自动/人工校对形态或另定有界路线**；用户回复前不扩样、不再调提示、不把半行试验当验收。本轮收尾未见用户回复，不由助手擅自改产品目标。
- 2026-12-22 09:13 · **V21-004 完成（回放基线与证据哈希）**：新增离线 `replay-baseline` 及 3 个测试；CLI **7/7**、核心 **129/129**。真实历史夹具回放两次/异目录输出逐字节一致，`--expect` 对已提交基线退出 0 且字节相同，篡改基线退出 2；只改结果空白也改变证据/基线哈希，删除结果不伪装 complete。未改路线/模型、未联网、未写产品库。夹具原字节来自 v21-202 探针（仅 1/4 系统），回放 6/30 是历史复现、非新成绩；发现 result 自报 `claude-opus-4-6` 与 meta 的 `deepseek-flash` 不一致，登记 D-045（未修）。报告 `V21-004-REPLAY-BASELINE.md`，基线 `evidence/v21-004/replay-baseline-p000-s01.json`。
- 2026-12-22 09:24 · **用户新授权 + 新硬指标**：可自主换方法/路线；要求音高识别准确率 >95%（最好>99%）、单页<60秒；仅个别人工校对可接受，大范围人工不可接受。已转向本地符号检测器+谱面几何有界原型（ROUTE-v2.3）。首版：63 系统3151真值，四估计逐音多数投票命中2919=92.64%召回、94.62%精确率（p07/p08/p11 100%，但p13 73.5%、p02 82.2%、p09 85.2%、p14 86.9%）；未达>95%，单页端到端计时未验收。4096单尺度只86.92%/86.84%被否；瓶颈定位到密集震音漏检、方块误检、加线中心歧义、临时升号绑定。此轮未产品化、未宣称达标；继续按下一轮改进项迭代。
- 2026-12-22 09:42 · **ROUTE-v2.3 第二轮有界原型（计划出处：ROUTE-v2.3 §6 ①②③④；研究证据，非产品功能卡验收）**：新增 `staff_grid.py` 按实际五线/加线位置定音高（不再用平均线距，双侧细线验证，线下低音单侧回退须与像素质心一致），基础候选+升号作用域达3042/3151=96.54%召回/98.90%精确率；补入未匹配且conf≥0.25的4096候选达3109=98.67%/98.57%；再补五线谱区外严格形状门椭圆（13≤h≤20,w≤34,fill≥.62,area≥200,w/h≤2.2）达 **3123/3151=99.111%召回、3123/3169=98.548%精确率**。12页≥99%，其中p01/p03/p04/p07/p08/p09/p10/p15共8页100%，p13 99.14%；最弱p02 94.70%（花指/方块误检与升号作用域）。**召回已过>99%，精确率仍差0.45个百分点；未产品化、未宣称K1–K6或整本验收**；证据快照 `evidence/route-detector-2026-12-22-v2/`，脚本仍依赖外部Copisteria权重/缓存。**速度**：同一轮本机CPU对15页预切系统实测双尺度检测段（每页自适应+4096，含缩放预处理，不含首次加载/PDF栅格化/后处理）10.55–16.54 s/页，中位13.25 s，15页合计204.05 s，全部<60 s；检测段达标但非完整产品端到端验收。下一轮继续攻p02/p12/p14漏误检与精确率99%门，不把99.11%召回写成两项均达99%。
- 2026-12-22 09:47 · **ROUTE-v2.3 第三轮（计划出处：ROUTE-v2.3 §7 下一步；研究证据，非产品功能卡验收）**：同一固定15页/3151音，加“谱线/加线y一致性（预期线y容差4px、线上吸附3.5px）+实心符头中心带连续墨宽门（mid≥0.5sp）+空心孤立候选conf≥0.6+morph垂直范围±5sp”，**命中3138/3151=99.587%召回、3138/3156=99.430%精确率**；总体两项过99，10页双100%。逐页仍非全部过99：p02 97.727%/96.992%，p14 99.246%/98.504%，p13 99.135%双项，p06召回99.301%、p15精确率99.432%。证据 `evidence/route-detector-2026-12-22-v3/`（staff_grid.py/shape_filter.py/final_v3.py/summary.json/README）；summary重复运行字节一致。后处理脚本1.48s/15页合计，不含检测与PDF栅格化；检测段仍用v2同机实测10.55–16.54s/页（中位13.25s、最慢16.54s），仍非完整产品端到端验收。**新登记问题**：无新增产品缺陷；原型残差与无独立留出集风险记在v3 README。**下一轮**：把整页双尺度检测→v3后处理→标红/计时串成可复现整页脚本，再攻方块/合并符头、还原号字形与倚音排序；未产品化、未宣称K1–K6或整本验收。
- 2026-12-22 · **ROUTE-v2.3 第 10–12 轮研究进展（非新产品卡完成，计划出处：ROUTE-v2.3 §15–17）**：v10 增加 morph 粗横梁/矩形假符头拒绝；v11 增加 >3.35×sp 临时记号框尺度门；v12 增加真实降号左竖干字形门。旧账（同原始检测重跑后处理）原 15 页原图 3151/3151、v8 重渲染 3149/3151、旧 Sor 6 页 881/881、v10 Sor 组 951/951、v11 Sor 组 940/940；均为已见验证，不当盲测。v12 定稿后 Sor 未用六页（页13,14,15,17,18,19；35系统1107音）首次看结果：1100 命中/1107 真值、1108 候选，**召回99.368%、精确率99.278%**，p1/p4两项98.8–98.9%、p5精确率98.020%，79/1108标红，8个实际错误候选只有4个标红；6页检测+后处理逐页10.312–13.791s、中位11.962s、6/6<60s，PDF预处理另计0.978s。仍是音高符头顺序子集的研究原型，**未接产品、未达K1–K6，也未说明人工修复量足够小**。证据 v10/v11/v12 三目录与 `evidence/route-detector-2026-12-22-v12/README.md`。**下一轮计划项：先定义/验证本地检测结果到正式 `core/recognition` 冻结契约的接入边界，走S3/S4/S5，不改既有产品开关；另找未用印刷版或真实扫描复核。**
- 2026-12-22 · **v12 候选→冻结 LineResult 离线桥接验证（研究证据，不是产品S2）**：新增 `evidence/route-detector-2026-12-22-v12/bridge_to_line_result_v12.py`，只投影已有35个系统候选，不改检测/顺序/契约。35/35份由现有 `recognition-cli score-pitch` 的严格解析器读取，0 invalid、0未跑、1107音真值/1108候选；严格契约评分 `matched=1008, wrong=4, uncertain=96, exact_definite_systems=4/35`（不是新模型成绩）。与上一级序列分（1100/1107、99.368%/99.278%）的差别是 `PitchLineEvaluator` 把 `<0.6` 或 review 引用的事件单列 uncertain，不计确定正确；96=review79∪低置信19。映射中仅高音谱号、key/time是占位并明写warnings，不能用于K1/K2。**完成的是接入格式/坐标/顺序可行性，不是宿主模型集成、置信度标定、人工修复量或产品验收；下一步是宿主侧S2本地检测适配设计（依赖/KMP边界）与更可靠的置信度/不确定建模。** 证据：`evidence/route-detector-2026-12-22-v12/bridge/README.md`、`score-report.json`、`bridge-report.json`。
- 不变边界：未切换产品识别、未删除旧 OMR/homr、未向外部发送新的开发总结、未把 r218 99.62% 写成 K1–K6 验收。
