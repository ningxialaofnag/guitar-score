# v86 · S4 一次性无工具请求构造器只读审计

对应报告：[V21-203-S5-WC-S4-ONE-SHOT-REQUEST-FACTORY-v86.md](../../V21-203-S5-WC-S4-ONE-SHOT-REQUEST-FACTORY-v86.md)。

## 文件

- `audit_s4_one_shot_request_factory_v86.py`：纯 Python 标准库只读脚本。
- `s4-one-shot-request-factory-v86-audit.json`：单行、确定性 JSON 结果。

## 运行

在仓库根：

```sh
python3 docs/recognition-v2.1/evidence/route-detector-2026-12-22-v86-s4-one-shot-request-factory/audit_s4_one_shot_request_factory_v86.py
```

脚本不运行 Gradle/Kotlin、不执行模型、不联网、不写工作区，只读已有 JUnit XML 与固定源/契约/提案/决策文档。要在 Gradle 后复现计数，先按报告 §3 跑 core 与 App 的 `jvmTest --rerun-tasks`；本脚本不会替你重跑。

## 断言与摘要

- **765 条断言全部通过**（逐文件循环检查也各计一条）。
- 固定 **17** 个输入 SHA-256：新工厂/测试、S4 类型与引擎、规范页/行/JSON 编码、模型协议/profile、证据裁图/缓存、S2 哈希先例、v82 解析器、v83 映射器、v81 协议提案、v85 守卫报告、Q-06 路线文档。
- 核对工厂是纯 commonMain，只新增 `S4OneShotRequestConfig`、`S4OneShotPreparedRequest`、`S4OneShotRequestFactory` 三个符号；在生产 main 中除自身声明外引用 **0**、`S4OneShotRequestFactory.prepare(` 生产调用 **0**；代码无 transport/reviewer/engine/result/usage/evidence/平台依赖或协程调用。
- 核对固定协议版本 `v21-s4-one-shot-1.0.0` / `guitar-score.recognition.s4-one-shot-request/1`；直接复用 `PageLineCanonicalJson.write`；user JSON 的顶层 **10** 字段按固定顺序输出，不含 details/manifest/context/carry/is_final_line/violations/attempts/models/tools；red_point 与 trigger 均只写既有 **7** 字段。
- 核对一次且唯一一次 `RecognitionModelRequest`/`RecognitionMessage`/`RecognitionImagePart` 构造，`tools=emptyList()`，唯一消息为 `USER`，原 PNG 字节/宽高直接绑定；`review.model.copy` 只重写 `promptVersion/promptHash/paramsHash`，不重写模型身份或推理档位；摘要计算覆盖实际 system/user 文本和两个实际参数。
- 核对**构造前**的身份、几何、哈希、轮次、预算、预处理版本等检查；核对 5 个源码 `@Test` 名称与 XML 逐个对应，测试覆盖唯一消息/空工具/原图、精确键集、确定性与逐调用摘要变化、参数覆盖、损坏裁图与非法调用拒绝。
- 读取本轮已产出的 JUnit：core **30 套件 / 359 tests / 0 failures / 0 errors / 0 skipped**；App **108 / 877 / 0 / 0 / 0**；工厂 **5/5**。
- 核对 S4 引擎仍是 v85 哈希且 R-04 守卫仍在，S4ReviewRequest/Result/Usage 类型、引擎唯一 reviewer 调用、缓存包装器均未变；Q-06 路线仍为待裁定/不接真实模型。
- 登记接线缺口 **W-G11**：工厂形成的新 `ModelProfile` 只在 `prepared.request.model` 中；既有引擎 `buildCall` 和 `S4ReviewCacheKeys.keyFor(request)` 仍取原 `request.model`，校验脚本会锚定这三处，提醒后续接线不得把“发送的摘要”和“账目/缓存摘要”错开。

脚本 SHA-256：`6b51c1617453f2c8791d0e7c515354b944ef5b5026b3a1954e6a3673cbffe6f9`。  
输出 JSON SHA-256：`85e4f845b3a6311c1b5d34ef18b4eed3e31909fbb393bf678470a0338ecdd262`。  
`py_compile` 通过并清理缓存；从仓库根与 `/tmp` 各运行一次，stdout（即落盘 JSON）逐字节一致。
