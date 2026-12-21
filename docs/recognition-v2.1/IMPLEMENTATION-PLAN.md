# 大模型识谱链路 v2.1 · 实施计划

> 版本：1.0（2026-12-22 启动）。依据：[开发手册](README.md)、用户补订 v2.1。状态列只在有代码/测试/证据后改「完成」。
> 路径：`core/recognition/`（新 KMP 模块）、`contracts/recognition/`、`skills/score-image-prep/`、`tools/recognition-cli/`。

## 阶段与任务卡

### P0 · 契约、骨架、门禁（先做）

| 卡号 | 内容 | 交付物 | 验收 | 依赖 | 状态 |
|---|---|---|---|---|---|
| V21-001 | 转译开发手册与实施计划 | `docs/recognition-v2.1/{README,IMPLEMENTATION-PLAN}.md` | 与用户补订/K1–K6/铁律一致；启动依据为 2026-12-22 用户批准 | — | 本轮 |
| V21-002 | 识别契约 `PageManifest/LineResult/Violation/RecognitionEvidence` | `contracts/recognition/*.schema.json` + 校验脚本 | draft 2020-12 校验通过、必填/枚举/版本/坐标字段有哨兵测试；不改旧 contracts 字段 | V21-001 | 待开 |
| V21-003 | `:core:recognition` KMP 模块骨架与五函数接口 | `settings.gradle.kts`、`core/recognition/build.gradle.kts`、common 源码与测试 | `:core:recognition:jvmTest` 通过；`checkCoreDependencies` 通过；ios arm64/sim 至少编译一次 | V21-002 | 待开 |
| V21-004 | 回放基准与证据哈希基础 | `tools/recognition-cli` 或测试 fixture 加载器 | 同输入同哈希、可复现，不写产品库 | V21-003 | 待开 |

### P1 · S1 修图技能与纯 KMP 预处理

| 卡号 | 内容 | 交付物 | 验收 | 依赖 | 状态 |
|---|---|---|---|---|---|
| V21-101 | `skills/score-image-prep/SKILL.md` + `scripts/prepare_page.py` | 可加载技能说明、输入识别、步骤、阈值、编号编码、失败退回、A/B | 命令可处理 PDF/PNG；生成 PageManifest 与系统无损 PNG；原文件 SHA-256 不变；缺页/无谱/坏图有明确状态 | V21-002 | 待开 |
| V21-102 | 纯 KMP S1 几何核心 | `core/recognition/preprocess/` | 合成谱图：五线谱检测、切行、padding 不切符头/加线、坐标变换可逆、无谱 `no_staff`、过暗/模糊 `reject` | V21-003 | 待开 |
| V21-103 | 真实页阈值标定与 A/B | `docs/recognition-v2.1/S1-CALIBRATION.md` + 测试 | 清晰印刷 15 页可切行，TAB 不进系统图；参数与版本入 manifest；不靠肉眼宣称 | V21-101/102 | 待开 |

### P2 · S2 识别与 S3 规则校验

| 卡号 | 内容 | 交付物 | 验收 | 依赖 | 状态 |
|---|---|---|---|---|---|
| V21-201 | `LineResult` 严格解析 + 多轮工具白名单调用器 | `core/recognition/identify/`、`agent/` | 一行一调；JSON 解析失败有界；tool 白名单；模型不直接读文件/写库；请求日志含模型/版本/推理强度/哈希 | V21-003 | 待开 |
| V21-202 | 当前里程碑：音高符头逐音登记 + 顺序 | S2 行 prompt/schema 子集、证据字段 | 固定清晰页逐行真值对比，漏/多/错分列；unccertain 单列；不得宣称 K1 | V21-201 | 待开 |
| V21-301 | R-01…R-13 校验器与 Violation | `core/recognition/validate/` 测试 | 每条规则有正/反例；只白名单修正；红点进入 S4 路由 | V21-201 | 待开 |
| V21-203 | 时值/声部/文字/指法/符号接入 | LineResult 全字段解析与校验 | 逐品类召回与 K1–K4 预备评测；单页 100% 不代表整本 | V21-202/301 | 待开 |

### P3 · S4 自动纠错 / 终审 / 缓存

| 卡号 | 内容 | 交付物 | 验收 | 依赖 | 状态 |
|---|---|---|---|---|---|
| V21-401 | 标红来源合并 + 局部高清裁图 | `core/recognition/verify/` | S3/uncertain/漏认/盲读差异/终审全部可入红点；裁图坐标回原页 | V21-201/301 | 待开 |
| V21-402 | 程序闭环：校核→修正→S3 重验→终审→再验→pendingList | verify 引擎 + 审计账 | 每次修改留原值/新值/依据/图/轮次；旧不确定不静默清零；预算上限后不伪装通过 | V21-401 | 待开 |
| V21-403 | 缓存/断点/证据包/费用计时 | evidence + cache | 键含图像/预处理/提示词/模型/参数/推理强度；同键不重跑；最低档不冒充最高档；失败页不拖死整本 | V21-402 | 待开 |

### P4 · S5 汇总、性能、切换与旧 OMR 退出

| 卡号 | 内容 | 交付物 | 验收 | 依赖 | 状态 |
|---|---|---|---|---|---|
| V21-501 | 行→系统→页→整本汇总 + Score/MusicXML 转换 | `core/recognition/assemble/` + `contracts` 转换层 | 小节号/页映射/跨页 tie/slur；未知节点保留；不改冻结契约 | V21-203 | 待开 |
| V21-502 | K1–K6 与性能/成本实测 | 指标卡、固定真值回归、失败案例库 | 3 类书型 + 连续 10 页 + ≥50 页整本；准确率与速度双硬指标同时达标 | V21-501/403 | 待开 |
| V21-503 | 产品识别切换（可回滚一个版本） | 校对页/队列/设置适配；开关隔离 | 新链路验收通过后才切；用户可回滚；旧 OMR 不作为新链路兜底 | V21-502 | 待开 |
| V21-504 | 移除旧 OMR 依赖/模型/入口 | 构建、发行包、许可清单、回归报告 | 验收和回滚演练通过后执行；删除范围另审 | V21-503 | 待开（后置） |

## 当前进度（每轮收尾更新）

- 2026-12-22 07:17 · 用户批准启动；V21-001 手册与计划落盘。下一步 V21-002 契约 → V21-003 骨架 → V21-101/102 S1。
- 不变边界：未切换产品识别、未删除旧 OMR/homr、未向外部发送新的开发总结、未把 r218 99.62% 写成 K1–K6 验收。
