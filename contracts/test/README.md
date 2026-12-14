# 契约符合性测试骨架

> 契约版本 `1.0.0` · 由消费方写、实现方跑（手册 §3.6）。现在没有实现，用例体是 `TODO(...)`；TODO 的字符串就是消费方期望的断言。

## 为什么单独放这里

契约不是“接口文档”，它要能跑出红绿。符合性测试防的是**签名对了但行为不对**——例如 `load` 签名在、但配置坏了直接抛异常；`eventX` 在、但渲染层另算一套 x。这类问题单元测试发现不了，只有照着契约写的断言能发现。

## 九个文件

| 接口 | 测试文件 | 重点 |
|---|---|---|
| KnowledgeBase | [`KnowledgeBaseConformanceTest.kt`](KnowledgeBaseConformanceTest.kt) | 120 位全对、非法版本回退不抛、未知定弦/权重回退 |
| ScoreParser | [`ScoreParserConformanceTest.kt`](ScoreParserConformanceTest.kt) | 未解析节点保留、往返白名单、三声部/延音/连音、可空语义 |
| Semantics | [`SemanticsConformanceTest.kt`](SemanticsConformanceTest.kt) | 展开计数、线性序号、4× 死循环上限、validate、F-03 |
| FingeringSolver | [`FingeringSolverConformanceTest.kt`](FingeringSolverConformanceTest.kt) | 硬约束 0、锁定/user_modified 不变、±2 小节、幂等、超预算 |
| LayoutEngine | [`LayoutEngineConformanceTest.kt`](LayoutEngineConformanceTest.kt) | 五线/六线 x 差 <0.5 px、子集不变、失效标记、边界 |
| Renderer | [`RendererConformanceTest.kt`](RendererConformanceTest.kt) | 不自算 x、Transform 回传、只读、无跨层 import |
| AudioAnalyzer | [`AudioAnalyzerConformanceTest.kt`](AudioAnalyzerConformanceTest.kt) | 静音无起音、已知起音、A4=69、噪声低置信、预算 |
| Calibrator | [`CalibratorConformanceTest.kt`](CalibratorConformanceTest.kt) | 8 ms/音与曲长无关、10 分钟不脱轨、<0.6 不计正确率 |
| OmrEngine | [`OmrEngineConformanceTest.kt`](OmrEngineConformanceTest.kt) | bbox/置信度/来源、手写不写入、低质量提示、超时 |

## 约定

1. **不写实现细节**：测试只依赖 `contracts/idl` 的公开类型，不 import `core/` 内部类。
2. **不修改期望**：实现跑不过时改实现，不改这里的 TODO 文案。黄金集期望值只有 A7 能改。
3. **可执行断言**：每个 TODO 最终必须落成 `ContractCheck.expect*` / `expectThrows` / `expectNoThrow`，不能只写“看起来对”。
4. **确定性**：测试不得依赖真实时间、真实麦克风、真实设备；PCM、图片、时间戳都构造。
5. **预算测试**：打表要在目标机（中端安卓平板 / iPad）上跑，桌面数字不能当验收（铁律：不编数字）。

## 接入方式（A8 / T-0004 之后）

- 测试源集：`core-test` 或 `contracts/test`（推荐 `core-test`，保留本目录作为规范来源）。
- 框架：`kotlin-test`（KMP 官方，非第三方）。`ContractCheck` 的五个函数与 `kotlin.test` 一一对应：
  `expect` → `assertTrue`；`expectEquals` → `assertEquals`；`expectClose` → `assertEquals` + 容差；
  `expectThrows` → `assertFailsWith`；`expectNoThrow` → `runCatching` + `assertTrue`。
- CI：每个接口的测试文件必须在 `jvm` / `iosArm64` / `ohosArm64` 三目标都编过；只跑 jvm 不算过。
- 门禁：G1 第 1 条“契约符合性测试全过”；G0 第 3 条“core 无平台依赖”同时适用。

## 当前状态

- 9 个文件齐全，覆盖 9 个接口；每个接口至少 4 个用例。
- 五个隐性条款各有专门断言：H1（KnowledgeBase）、H2（ScoreParser）、H3（Semantics）、H4（FingeringSolver）、H5（LayoutEngine + Renderer）。
- **尚未运行**：实现不存在；`TODO()` 是刻意的红。实现方接手后逐个替换为断言。
