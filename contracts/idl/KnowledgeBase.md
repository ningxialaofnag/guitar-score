# KnowledgeBase 行为契约

> 契约版本 `1.1.0` · 对应 IDL [`KnowledgeBase.kt`](KnowledgeBase.kt) · 数据 schema：无独立 schema，[`score.schema.json`](../schema/score.schema.json) 内嵌 `tuning` / `weight_table` 的引用形状

## 1. 职责边界

| 做 | 不做 |
|---|---|
| 提供定弦、指板音高、权重表的只读快照 | 不解析乐谱、不求解指法、不排版 |
| 配置不合法时回退内置默认 | 不读文件、不联网、不碰平台 API（配置加载在平台侧完成后注入） |
| 每个返回值带版本，可复现 | 不把权重/阈值硬编码进算法函数（方案 22 条纪律） |

## 2. 方法契约

| 方法 | 前置 | 后置 | 异常 / 空值 |
|---|---|---|---|
| `load(version): KbHandle` | `version` 可为 `""`（当前默认） | **永远**返回非空句柄；失败时 `effective_version` = 内置默认、`is_fallback=true`、`fallback_reason` 非空 | **不抛异常**。版本未知、配置语法错、schema 校验失败、缺文件全部回退 |
| `tuning(id): Tuning` | 无 | 恰好 6 根弦（1..6，细→粗）；标准定弦 `64/59/55/50/45/40`；特殊调弦只改 `open_pitch_midi`，不改弦数（F-06） | 未知 id 回退 `standard` 并可选上报；不抛 |
| `fretPitch(stringId, fret): MidiPitch` | `stringId in 1..6`、`fret in 0..19` | `fretPitch(s, 0) == 标准空弦`，`fretPitch(s, f) == 空弦 + f`；120 个位置全对 | 越界是调用方缺陷 → `IllegalArgumentException`；不含 capo |
| `weights(ver): WeightTable` | 无 | 七项权重非负、默认和为 1.0；`min_engine_version` 可满足；失败时 `is_fallback=true` | 未知版本 / 非法值回退默认；不抛 |

## 3. 隐性条款 H1：`load` 失败必须回退默认值

**文字**：`load` 不许把配置错误抛到上层。配置写错让应用崩溃是最低级的线上事故（手册 §3.3 第 1 条）。

**为什么签名里看不出来**：IDL 写 `load(...): KbHandle` 看不出异常行为；Kotlin 没有 checked exception，调用方不会被迫处理。

**怎么验**：

1. 传 `"999.999.999"`：不抛；`is_fallback == true`；`effective_version == "1.0.0"`。
2. 传一个故意写坏的内置测试配置：不抛；回退；`fallback_reason` 可读。
3. 在 `load` 前后各跑一次 `fretPitch(1, 0)`：结果一致，证明回退后功能仍可用。
4. 用 `runCatching { kb.load(...) }.isSuccess` 断言，而不是只断言返回值。

## 4. 不变量

- `tuning.strings.size == 6` 且 `string_id` 严格 `1..6`，永不因为特殊调弦变为 7 根或 5 根。
- `WeightTable.weights` 七项全部 `>= 0`；任一项缺失时整表回退，不做“部分默认 + 部分新值”的拼接。
- 同版本重复 `load` 返回等值句柄（幂等）。
- 不产生任何平台类型；`KbHandle` 是纯 Kotlin 接口。

## 5. 消费方与写方

| 角色 | 关系 | 读什么 |
|---|---|---|
| A2 乐理（`core/theory`） | 写实现 | 定弦表、音高换算 |
| A1 指法（`core/fingering`） | 读 | `KbHandle.weights()`、`fretPitch` |
| A5 听音（`core/audio`） | 读 | 音高门限（经 `WeightTable`/配置注入） |
| 平台配置加载 | 调用 `load` | 不得把坏配置的异常传到 UI |

## 6. 符合性测试

见 [`../test/KnowledgeBaseConformanceTest.kt`](../test/KnowledgeBaseConformanceTest.kt)。至少覆盖：120 个弦品位置逐点、非法版本回退、未知定弦回退、未知权重回退、幂等、`fretPitch` 越界。
