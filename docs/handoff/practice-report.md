# 错误分级、置信度门限、逐音报告（T-0505）

> 角色 A5（听音校准）。落盘时间：2026-12-14。
> 结论先行：**三档严格度真的改变判定结果、音分容差真的被消费、报告有了逐小节汇总与
> 可执行建议、人工纠正落到契约的 `manual_corrections`**。`core/audio` 测试 72 → **84**，
> 全量 jvm **726 / 0 失败**，G0（ROLE=A5）通过。

## 0. 一句话结论

T-0504 解决的是「对齐」；T-0505 解决的是**「判得准不准、错在哪里、怎么改」**：
候选门限由「契约容差 × 档位系数」算出，错误按「音高 / 节奏 / 时值 / 整声部缺失 /
证据不足」分类并各带一句可执行建议，报告额外提供逐小节正确率与最多 4 条练习建议。

## 1. 三个交付点

| 点 | 实现 | 证据 |
|---|---|---|
| 错误分级 | 音分超门限 → `wrong_pitch`（带偏高/偏低）；整声部没弹 → `voice_missing`；证据不足 → `undetermined` 且不计分母 | `out_of_tune_note_...`、`whole_voice_missing_...`、`undetermined_is_...` |
| 置信度门限 | `CalibOptions.tolerance × Strictness 系数` → `ToleranceProfile`；节奏/音分/时值三维各自生效 | `tolerance_profile_multiplies_...`、`strictness_preset_changes_...`、`duration_tolerance_follows_...` |
| 逐音报告 | 契约 `PracticeReport` 填满（含 `manual_corrections`）+ `PracticeDigest`（逐小节/最弱小节/对齐质量/建议）+ `renderPracticeReport()` 文本 | `measure_digests_match_the_summary_...`、`rendered_report_contains_...` |

## 2. 为什么档位是「乘在契约容差上的系数」

契约里 `CalibOptions` 同时有 `tolerance` 和 `strictness`。若两者各自生成门限，会出现
「调用方显式给了 ±120 ms，档位又把它改成 ±72 ms」的冲突，谁赢都说不清。所以语义钉死：

```
实际门限 = CalibOptions.tolerance × 系数(Strictness)
STRICT 0.6×   STANDARD 1.0×   LENIENT 1.6×
```

- `tolerance` 是 **STANDARD 档的基准**，显式给 200 ms，严格档就是 120 ms，比例可解释；
- 新增 `CalibOptions.toleranceProfile()` 把这个换算暴露给界面（练习报告要显示当前档位；
  目前 `renderPracticeReport()` 已打印「档位 确定≥0.85 疑似≥0.6」，档位门限留给 T-0508 上屏）。

**档位不改变置信度门限。** 契约写死「置信度 <0.6 不计入正确率」（F-10），也给了默认
0.85/0.60。若严格档把 0.6 抬到 0.75，等于把「证据不足」改判成「错」，是用严格度掩盖
检测能力不足。所以档位只作用在**容差**（多少毫秒/多少音分算错），不作用在置信度。

**档位也不改变对齐代价。** 候选代价与「超时补判」门槛仍用契约基准容差（`timeCost` 里
的 `/120 ms`、`flushOverdue` 的 `5×容差`）。否则同一次演奏换个档位，光标轨迹都会变，
「跟谱」行为会莫名其妙地漂移。**档位只影响判定，不影响游标怎么走。**

## 3. 错误分级：这次真正产出的三类

| 类型 | 判据 | 为什么这样判 |
|---|---|---|
| `wrong_pitch` | 半音不等，或同半音内 `|音分| > 门限` | 音分是 T-0503 就给出来的观测，之前一直没被消费。STANDARD 50 音分、STRICT 30、LENIENT 80。吉他没有品丝的滑音是刻意的，所以只在「音高被检出且偏差明显」时判错 |
| `voice_missing` | 同一 (小节, 声部) 的音数 ≥2、**全部**漏、且**同小节另一个声部确实出声了** | 「只弹旋律不弹伴奏」与「整体停顿」在逐音层面一样，区别在于同一小节里别的声部有没有出声。没有第三条判据，一次整体停顿会被误标成声部缺失，练习建议就指错方向 |
| `undetermined` | 置信度 < suspect 门限 | 契约要求不计入正确率分母；报告里单列「证据不足」，建议里提示靠近麦克风而不是「多练」 |

**仍然不产出的类型（必须说清，不假装）**：

- `chord_missing_note` / `chord_extra_note`：要判「和弦里缺了哪一个音」需要多基频/多音高，
  当前 `PitchResult` 只承诺单音。和弦组里没被单独听到的音仍判 `UNDETERMINED`。
  同样的原因，`tremolo`/快速分解段降级为只判起音（`ONSET_ONLY`）。
- `sustain_short`：需要**包络**（音被闷掉早于谱面时值）。现有输入只有「相邻起音的时间差」，
  那是 `duration_short` 的判据，分不出「下一个音来早了」与「这个音被按断了」。
- `slide_ornament_anomaly`：需要连续音高轨迹（滑音走向），属 T-0508 与真实录音一起做。

## 4. 报告：契约之外的两层

```
PracticeReport            契约结构（per_note / summary / extras / manual_corrections / degradation）
   └ PracticeDigest       逐小节汇总 + 最弱小节 + 对齐质量 + 建议（本卡新增，可纯函数重算）
        └ renderPracticeReport()   纯文本渲染（自检/日志/无界面环境）
```

`digest()` 只在 `finish()` 之后有值：逐小节正确率、时值偏差、人工纠正都要等收尾才算得出来，
提前给一个半成品摘要会被界面当最终数字显示（用例 `digest_is_only_available_after_finish`）。

逐小节口径与总表**同一条公式** `correct / (total − undetermined)`，不是「逐小节正确率再平均」。
后者在多音/漏音多的小节会算出「总表 90%、逐小节平均 70%」这种自相矛盾的数字；
`measure_digests_match_the_summary_...` 把「逐小节各列之和 == 总表各列」钉死。

建议生成是规则式的，**顺序即重要度，最多 4 条**：先「练哪一段」（最弱小节 + 主要错误类型），
再「整体抢拍/拖拍」（均值 ±40 ms 以上才提）、「音高集中出错」、「整声部缺失」、
「漏音多」（指向换把/右手）、「证据不足」（指向设备/噪声）、「降级」、最后「对齐不可信」。

样本（真实渲染，见 `docs/handoff/assets/practice-report-sample.txt`）：

```
正确率 50.0%（4/8 计入；0 个证据不足未计入）
判定：正确 4 · 错音 4 · 漏音 0 · 多音 0 · 无法判定 0
逐小节
  第 1 小节  4 音 · 对 4 · 错 0 · 漏 0 · 未定 0 · 正确率 100.0% · 主要 —
  第 2 小节  4 音 · 对 0 · 错 4 · 漏 0 · 未定 0 · 正确率 0.0% · 主要 音高
建议
  · 第 2 小节错得最多（4 个音，主要是音高）：先慢速单练这一段
  · 音高错了 4 个音：检查调弦、按弦位置与横按压力，别用按偏的品凑音
```

## 5. 人工纠正（`manual_corrections` 之前一直是空数组）

`correct(noteId, judgement)`：人的判断优先于算法。

- 被纠正的音按新判定计入正确率，`tier = CONFIRMED`（人手确认过就是确定的）；
- 旧值保留在 `manual_corrections`（`old_value` / `new_value` / `corrected_at_utc`）可追溯；
- 纠正成 `UNDETERMINED` 时该音退出正确率分母，与低置信度同口径；
- 重复纠正同一音以最后一次为准，不产生两条记录。

它与 `ignoreErrors()` 的分工：**忽略**是「这不是错误，别算我头上」（从分母剔除、保留 id）；
**纠正**是「这里到底是错还是对」（改判定、进分母）。两者都必须在 `finish()` 之前调用。

## 6. 一处刻意不改的契约口径

`PracticeSummary.error_counts` 仍然包含 `undetermined` 的计数——它是契约 `ErrorType` 的一员，
且「`error_counts.values.sum() == 有 error_type 的音数`」这条不变量已经被旧用例钉住
（`summary_counts_are_consistent_with_per_note_judgements`）。「证据不足不是一种练习错误」
这件事由**建议生成**表达（不说「错得多」，只说「证据不足，靠近麦克风」），而不是去改计数口径。

## 7. 测试与门禁

| 项 | 数字 |
|---|---|
| `core/audio` 测试 | 72 → **84**（新增 12：档位换算 1、档位改变判定 1、音分 1、时值 1、整声部 1、无法判定 1、人工纠正 2、逐小节 1、digest 时序 1、文本渲染 1、多音 1） |
| 全量 jvm | **726 / 0 失败**（80 个 XML） |
| G0（ROLE=A5） | 通过：写权边界 4 文件全在 `core/audio` + `docs/handoff`、依赖方向、契约快照未变、视觉回归 10/10、KMP jvm+iosArm64 |

## 8. 缺口（下一步接哪里）

1. **未接界面**（T-0508 已补）：练习结束页（正确率、逐小节色块、建议列表）已接进 App 的
   「校准」模式侧栏（`PracticeSidePanel`），见 `calibration-integration.md`；
   `audio-check` 自检页仍只看采集与检测。
2. **和弦与延音仍是空白**：`chord_missing_note` / `sustain_short` 需要多基频与包络，
   与 T-0508 的真实录音标定一起做；现在它们不会被产出，也不会被伪造。
3. **阈值只在合成信号上标定**：`suspect/confirmed` 与音分门限都取自契约默认值 + 合成演奏，
   真实尼龙弦录音下的分布未知（T-0508）。
4. **建议文本是规则式中文**，没有做多语言（契约没有文案字段，属界面层）。
5. **逐小节不区分反复**：同一小节号在反复段会被合并成一条（报告以谱面小节号为准，
   不按线性序重编号）。
