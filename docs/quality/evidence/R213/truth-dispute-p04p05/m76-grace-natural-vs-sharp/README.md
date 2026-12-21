# p05 m76 小号倚音的印刷对照争议（D-037，未改真值）

日期：2026-12-22。状态：**已登记、待复核；没有修改 canonical `truth.musicxml`、
`print-literal-p04p05.json` 或任何正式分数线。**

**负责人裁定更新（2026-12-22）：** 负责人回复“好，全部按建议。”，P-02b 选 A：本争议暂不
订正，冻结 `C#5` 与 p05 190/191 保留。P-02a 后整组为 494/495，D-037 仍是唯一未决差异。

## 冲突

- 现有冻结印刷对照 `../print-literal-p04p05.json` 的 p05 m76 把开头的
  **小号实心倚音**记为 `C#5`，`../arbiter-p05.json` 的文字也写“小号倚音读C#5”；
  canonical `truth.musicxml` m76 也确有 `C♯5` 的 grace。
- 同一 600dpi 原图的开头有：高音谱号后的调号 `♯`；随后在手写指法2上方、
  空心主音 E5 之前的一枚**小号实心符头**；紧贴小符头左侧另有一个**小号印刷
  临时变音号**。该小号字形并非调号；也不是手写数字、符干、符尾或斜线。
- 这个紧贴小符头的字形呈 **natural ♮**：可见两条竖笔和中间一个斜向白色窗口。
  同页/同字体真正的 sharp ♯ 有两条竖线、两条横杠，形成上下两个白孔（例如本小节
  最左的调号、后面的正常大小升号），与该小号字形不同。按已测谱位 C5（程序
  `staff_position=3`，高音谱号顶线 F5）再加 natural，读作 **C♮5**。

## 逐层证据

1. **r6 宽切片原始报告**：模型的 `reported` 中已把这枚小号 filled 候选识别出来，
   但报告 `accidental:"natural"`。当时按“小号新头遇到非 none 变音不猜”的规则，
   只把它留在 `tiny_held_for_accidental_confirmation`，没有写入自动预测。
   见 [r6 summary 第 1 节](../../observation-first-adjacent-p04p05-r6-stack-tiny-recovery/summary.json)
   及原报告脚本 `run_adjacent_next_stack_tiny_recovery.py`。
2. **r7 紧贴单头复核是噪声票**：三次关推理里两次 `none`、带红圈一次 `none`、
   thinking4096 一次 `flat`；没有 `sharp` 票。该轮没有修改 r6 预测。
   见 [r7 报告](../../observation-first-adjacent-p04p05-r7-targeted-accidental-stack-audit/README.md)。
3. **r11 整小节上下文的六次真实调用中的 m76 部分**：每次同时看完整小节和
   本地 3× 放大图，三次都报告 T0 附近是一枚 `size:small, kind:filled` 的印刷
   符头，三次都报 `accidental:"natural"`。这轮因预声明准入要求 `sharp`，所以
   **没有**用这三票改预测（另见 r11 的 m81 部分也未满足其严格正对照，均留记录）。
4. **r12 只问字形的独立三票**：用 r11 同一组未标注裁图，只问紧贴小符头左侧的
   独立字形类别，不问音高、不按调性猜。三次均 `natural`、`uncertain:false`；
   r12 按预声明“三票同一且 confident”才把已测 T0 接入预测。回答原文在
   `../../observation-first-adjacent-p04p05-r12-residual-adjudication/responses/p05-m76-accidental-shape-r{1,2,3}.json`。
   本轮没有用真值挑裁图/目标；真值只在预测冻结后评分。

证据图：[r11 3× 局部放大，小号实心符头与紧贴左侧字形均可见](../../observation-first-adjacent-p04p05-r11-residual-context-evidence/crops/p05-m76-small-notehead-detail.png)。

## 对评分的影响

- r12 预测已把 T0 计为 `C5`（`accidental:"natural"`，程序由 `staff_position=3`
  和调号换算），并删除 p05 m81 的手写指法假空心 H1；自动数 495。
- 因为冻结对照层仍要求 `C#5`，r12 对冻结对照层仍为 **493/495（99.60%）**；
  p05 为 190/191。另一处差异是 **D-036**（p04 m60 A5♮ vs 冻结 Ab5）。
  若 D-036 与 D-037 经用户/第三人复核都成立，按图像字面口径应为 495/495；
  此处只说明条件结果，不把它计入正式分。
- 原 XML 事件口径仍为 493/500（98.60%，错/多 2、未覆盖 7）。

## 处理状态

`docs/DEFECTS.md` 追加 **D-037**，状态“已登记（未改主真值/未改对照层）”。
是否订正 `arbiter-p05.json` / `print-literal-p04p05.json` 及 canonical truth，
留给用户或第三人复核；在此之前不静默改期望、不宣称正式 495/495 或产品验收。

## 后续原生像素证据（2026-12-22，状态仍待复核）

后续确认原始工作簿 p05 只有 1654×2275 的嵌入 JPEG、无矢量字形，R206 PDF 中同一 JPEG
字节完全相同。直接从原嵌入 JPEG 取样的预览与两路新鲜盲读见
[原源原生像素复核](../../observation-first-stage-closure/d037-embedded-jpeg-native-recheck/README.md)：
两路新盲读仍报 natural 但仅 low/medium；辅助模板相似度与可见端部方向反而略偏 sharp。
两者都不足以改判，以上旧票与限制原样保留；未改本页任何对照、预测、分数或状态。

同工作簿 full-size 字形对照（2026-12-22 追加）：p04 m60 实际 natural 的端部向下右移
7.127 px，p05 system 4 调号 sharp 向下左移 4.571 px；D-037 的极端可见行方向同 sharp，
但仅约 +0.202 / −0.722 px 且身体逐行中心会回跳，只能算弱形态线索。详见
[同书对照 §7](../../observation-first-stage-closure/d037-embedded-jpeg-native-recheck/README.md#7-同工作簿实际字形的端点方向对照2026-12-22仍只补证据)。
它不足以推翻 blind natural 票或代替人工；D-037 仍未决，未改任何对照、预测、分数或状态。

同工作簿实际字形**全轮廓**对照（2026-12-22 再追加）：4 个 p04 full-size natural 与
11 个同书 sharp 控制缩到目标尺度后，与 D-037 原 JPEG 小字的 NCC 区间完全不重叠
（natural 0.916722–0.925167，sharp 0.943331–0.964249；7 种预处理敏感性检查方向一致）。
这比 §7 的端部弱线索更有区分力，仍只是辅助探针：控制样本很小且页/谱位不完全匹配，
目标小字被 JPEG 与谱线粘连，不能替代人工。它更支持保留旧 sharp 字面，不能用旧 natural
票自动订正；D-037 仍未决，未改任何对照、预测、分数或状态。详见
[同书对照 §8](../../observation-first-stage-closure/d037-embedded-jpeg-native-recheck/README.md#8-同工作簿实际字形的全轮廓相似度2026-12-22仍只补辅助证据)。

本地更清副本查找（2026-12-22）：`~/Downloads` 的 8 个同名候选 PDF 中，b 共 4 份文件
（含原件）逐字节相同；可读的 a 副本是另一组 37 页，与本十页嵌入图无交集且像素不更高；另有 2 个 a
副本读出 0 页。未发现更清源；D-037 仍只能依据原嵌入 JPEG，仍需人工复核，未改任何判断。
