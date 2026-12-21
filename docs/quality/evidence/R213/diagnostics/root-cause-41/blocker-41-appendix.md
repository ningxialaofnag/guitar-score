# R213 41 个阻塞项逐项证据附录

编号与 [R213-root-cause.md](../../../../R213-root-cause.md) 及 `blocker-41.json/.tsv` 一致。
调用编号是 `calls.json` 的 0-based `call_index`；`calls[n].response_text` 是端点返回的原文。
`真值` 栏只用于诊断对照，未改写；`候选` 栏是最终阻断稿在该锚点送进校验器的实际值。

## 一、显示出来的 9 个 VOICE_SHORT

### V01 · 系统4 / m17 / v1

- **阻塞原文**：`声部结束 3 小于小节长度 4（末尾缺休止/时值）`（来自 `validation.txt`）。
- **模型原输出证据**：call 3 initial 原样返回 start_attributes.time=3/4；call 14/19/25/31 校准/终审/复核、以及 call18 被 schema 拒绝的那次也返回 3/4（calls[18].parsed=false）。
- **初识模型的 `start_attributes.time`**：`{'beats': 3, 'beat_type': 4}`。
- **程序当时采用的值**：最终稿 `measures[m17].attributes = null`；校验器整页按页首 `{'beats': 2, 'beat_type': 2}` 得小节长 4 个四分；该声部实际最后终点是 3。
- **根因**：程序合并/继承丢失系统起点 start_attributes（3/4 或 6/8）；并非声部少音、时值不足，也非真值问题。

### V02 · 系统4 / m18 / v1

- **阻塞原文**：`声部结束 3 小于小节长度 4（末尾缺休止/时值）`（来自 `validation.txt`）。
- **模型原输出证据**：call 3 initial 原样返回 start_attributes.time=3/4；call 14/19/25/31 校准/终审/复核、以及 call18 被 schema 拒绝的那次也返回 3/4（calls[18].parsed=false）。
- **初识模型的 `start_attributes.time`**：`{'beats': 3, 'beat_type': 4}`。
- **程序当时采用的值**：最终稿 `measures[m18].attributes = null`；校验器整页按页首 `{'beats': 2, 'beat_type': 2}` 得小节长 4 个四分；该声部实际最后终点是 3。
- **根因**：程序合并/继承丢失系统起点 start_attributes（3/4 或 6/8）；并非声部少音、时值不足，也非真值问题。

### V03 · 系统4 / m19 / v1

- **阻塞原文**：`声部结束 3 小于小节长度 4（末尾缺休止/时值）`（来自 `validation.txt`）。
- **模型原输出证据**：call 3 initial 原样返回 start_attributes.time=3/4；call 14/19/25/31 校准/终审/复核、以及 call18 被 schema 拒绝的那次也返回 3/4（calls[18].parsed=false）。
- **初识模型的 `start_attributes.time`**：`{'beats': 3, 'beat_type': 4}`。
- **程序当时采用的值**：最终稿 `measures[m19].attributes = null`；校验器整页按页首 `{'beats': 2, 'beat_type': 2}` 得小节长 4 个四分；该声部实际最后终点是 3。
- **根因**：程序合并/继承丢失系统起点 start_attributes（3/4 或 6/8）；并非声部少音、时值不足，也非真值问题。

### V04 · 系统4 / m20 / v1

- **阻塞原文**：`声部结束 3 小于小节长度 4（末尾缺休止/时值）`（来自 `validation.txt`）。
- **模型原输出证据**：call 3 initial 原样返回 start_attributes.time=3/4；call 14/19/25/31 校准/终审/复核、以及 call18 被 schema 拒绝的那次也返回 3/4（calls[18].parsed=false）。
- **初识模型的 `start_attributes.time`**：`{'beats': 3, 'beat_type': 4}`。
- **程序当时采用的值**：最终稿 `measures[m20].attributes = null`；校验器整页按页首 `{'beats': 2, 'beat_type': 2}` 得小节长 4 个四分；该声部实际最后终点是 3。
- **根因**：程序合并/继承丢失系统起点 start_attributes（3/4 或 6/8）；并非声部少音、时值不足，也非真值问题。

### V05 · 系统5 / m21 / v1

- **阻塞原文**：`声部结束 3 小于小节长度 4（末尾缺休止/时值）`（来自 `validation.txt`）。
- **模型原输出证据**：call 4 initial 原样返回 start_attributes.time=6/8；call 20/28/34 终审/复核也返回 6/8。
- **初识模型的 `start_attributes.time`**：`{'beats': 6, 'beat_type': 8}`。
- **程序当时采用的值**：最终稿 `measures[m21].attributes = null`；校验器整页按页首 `{'beats': 2, 'beat_type': 2}` 得小节长 4 个四分；该声部实际最后终点是 3。
- **根因**：程序合并/继承丢失系统起点 start_attributes（3/4 或 6/8）；并非声部少音、时值不足，也非真值问题。

### V06 · 系统5 / m22 / v1

- **阻塞原文**：`声部结束 3 小于小节长度 4（末尾缺休止/时值）`（来自 `validation.txt`）。
- **模型原输出证据**：call 4 initial 原样返回 start_attributes.time=6/8；call 20/28/34 终审/复核也返回 6/8。
- **初识模型的 `start_attributes.time`**：`{'beats': 6, 'beat_type': 8}`。
- **程序当时采用的值**：最终稿 `measures[m22].attributes = null`；校验器整页按页首 `{'beats': 2, 'beat_type': 2}` 得小节长 4 个四分；该声部实际最后终点是 3。
- **根因**：程序合并/继承丢失系统起点 start_attributes（3/4 或 6/8）；并非声部少音、时值不足，也非真值问题。

### V07 · 系统5 / m23 / v1

- **阻塞原文**：`声部结束 3 小于小节长度 4（末尾缺休止/时值）`（来自 `validation.txt`）。
- **模型原输出证据**：call 4 initial 原样返回 start_attributes.time=6/8；call 20/28/34 终审/复核也返回 6/8。
- **初识模型的 `start_attributes.time`**：`{'beats': 6, 'beat_type': 8}`。
- **程序当时采用的值**：最终稿 `measures[m23].attributes = null`；校验器整页按页首 `{'beats': 2, 'beat_type': 2}` 得小节长 4 个四分；该声部实际最后终点是 3。
- **根因**：程序合并/继承丢失系统起点 start_attributes（3/4 或 6/8）；并非声部少音、时值不足，也非真值问题。

### V08 · 系统6 / m24 / v2

- **阻塞原文**：`声部结束 3 小于小节长度 4（末尾缺休止/时值）`（来自 `validation.txt`）。
- **模型原输出证据**：call 5 initial 原样返回 start_attributes.time=6/8；call23/27/32 在错误候选 2/2 提示下改口成 3/4；同样被丢。
- **初识模型的 `start_attributes.time`**：`{'beats': 6, 'beat_type': 8}`。
- **程序当时采用的值**：最终稿 `measures[m24].attributes = null`；校验器整页按页首 `{'beats': 2, 'beat_type': 2}` 得小节长 4 个四分；该声部实际最后终点是 3。
- **根因**：程序合并/继承丢失系统起点 start_attributes（3/4 或 6/8）；并非声部少音、时值不足，也非真值问题。

### V09 · 系统6 / m25 / v2

- **阻塞原文**：`声部结束 3 小于小节长度 4（末尾缺休止/时值）`（来自 `validation.txt`）。
- **模型原输出证据**：call 5 initial 原样返回 start_attributes.time=6/8；call23/27/32 在错误候选 2/2 提示下改口成 3/4；同样被丢。
- **初识模型的 `start_attributes.time`**：`{'beats': 6, 'beat_type': 8}`。
- **程序当时采用的值**：最终稿 `measures[m25].attributes = null`；校验器整页按页首 `{'beats': 2, 'beat_type': 2}` 得小节长 4 个四分；该声部实际最后终点是 3。
- **根因**：程序合并/继承丢失系统起点 start_attributes（3/4 或 6/8）；并非声部少音、时值不足，也非真值问题。

## 二、32 个 UNCERTAIN 逐项

### U01 · 系统1 / m1 / v1 / onset=0

- **阻塞内容（模型最终原话）**：开头附点二分和弦的中音白符头被指法1与圈③部分遮挡；按第三间并结合第三弦阅读暂定为C5，第四线D5仍有两可。
- **出现轨迹**：首次在 `calls[0]`（initial）；在 calls `[0, 15, 21, 30, 35]` 出现；上轮 verify_1 出现=True。
- **模型原始输出**：calls[0].response_text；最终原样在 calls[35].response_text.uncertainties（其中 verify round=2）。
- **最终候选（同锚点）**：`['C5@0+3', 'G5@0+3']`；**真值（同锚点）**：`['D4@0+3', 'B4@0+3', 'G5@0+3']`；候选额外项：`[]`。
- **严格对照结果**：[{'truth': 'D4@0+3', 'candidate': 'D4@0+3', 'diff': ['voice', 'chord_group'], 'status': 'ok'}, {'truth': 'B4@0+3', 'candidate': 'C5@0+3', 'diff': ['pitch', 'spelling', 'chord_group'], 'status': 'wrong'}, {'truth': 'G5@0+3', 'candidate': 'G5@0+3', 'diff': ['chord_group'], 'status': 'ok'}]。
- **归类**：`MODEL_MISREAD` — 模型读错（该锚点有错音/漏音/多音）；不确定只是把该错误暴露出来。
- **根因说明**：模型读错；复核提示带入 verify_1 同条不确定，模型在 verify_2 再次保留；校验器把任一 UNCERTAIN 一律设为 blocking。
- **程序输入/中间值**：最终稿 `uncertainties[0]` 原样进入 `final-draft.json`；calls[30].request_user 的“尚未解决的不确定”下已有同 measure/voice/onset 条目；复核提示的“尚未解决的不确定”与候选 JSON 同时提供；`ScoreValidator.validate` 把此条直接变成 `UNCERTAIN blocking=true`。

### U02 · 系统1 / m1 / v2 / onset=0

- **阻塞内容（模型最终原话）**：低音区D4是否与G3、D3同属向下符干声部并同时独立存在受叠压影响；此处按三个空弦低音分入voice 2读取。
- **出现轨迹**：首次在 `calls[9]`（blind）；在 calls `[9, 35]` 出现；上轮 verify_1 出现=False。
- **模型原始输出**：calls[9].response_text；最终原样在 calls[35].response_text.uncertainties（其中 verify round=2）。
- **最终候选（同锚点）**：`['D4@0+3', 'D3@0+3', 'G3@0+3']`；**真值（同锚点）**：`['G3@0+3']`；候选额外项：`['D3@0+3']`。
- **严格对照结果**：[{'truth': 'G3@0+3', 'candidate': 'G3@0+3', 'diff': ['chord_group'], 'status': 'ok'}]。
- **归类**：`MODEL_MISREAD` — 模型读错（该锚点有错音/漏音/多音）；不确定只是把该错误暴露出来。
- **根因说明**：模型读错；blind 首报、verify_1 未列、verify_2 再次出现；校验器把任一 UNCERTAIN 一律设为 blocking。
- **程序输入/中间值**：最终稿 `uncertainties[1]` 原样进入 `final-draft.json`；上轮(verify_1)未见；本轮新出现；复核提示的“尚未解决的不确定”与候选 JSON 同时提供；`ScoreValidator.validate` 把此条直接变成 `UNCERTAIN blocking=true`。

### U03 · 系统1 / m1 / v1 / onset=3

- **阻塞内容（模型最终原话）**：第4拍实心和弦内声按第二线G4、第四线D5读取；与开放低音挤叠，不能完全排除最高内声为B4或另有内声的读法。
- **出现轨迹**：首次在 `calls[0]`（initial）；在 calls `[0, 15, 21, 30, 35]` 出现；上轮 verify_1 出现=True。
- **模型原始输出**：calls[0].response_text；最终原样在 calls[35].response_text.uncertainties（其中 verify round=2）。
- **最终候选（同锚点）**：`['D5@3+1', 'G4@3+1']`；**真值（同锚点）**：`['D4@3+1', 'B4@3+1', 'G5@3+1']`；候选额外项：`[]`。
- **严格对照结果**：[{'truth': 'D4@3+1', 'candidate': 'D4@3+1', 'diff': ['voice', 'chord_group'], 'status': 'ok'}, {'truth': 'B4@3+1', 'candidate': 'G4@3+1', 'diff': ['pitch', 'spelling', 'chord_group'], 'status': 'wrong'}, {'truth': 'G5@3+1', 'candidate': 'D5@3+1', 'diff': ['pitch', 'spelling', 'chord_group'], 'status': 'wrong'}]。
- **归类**：`MODEL_MISREAD` — 模型读错（该锚点有错音/漏音/多音）；不确定只是把该错误暴露出来。
- **根因说明**：模型读错；复核提示带入 verify_1 同条不确定，模型在 verify_2 再次保留；校验器把任一 UNCERTAIN 一律设为 blocking。
- **程序输入/中间值**：最终稿 `uncertainties[2]` 原样进入 `final-draft.json`；calls[30].request_user 的“尚未解决的不确定”下已有同 measure/voice/onset 条目；复核提示的“尚未解决的不确定”与候选 JSON 同时提供；`ScoreValidator.validate` 把此条直接变成 `UNCERTAIN blocking=true`。

### U04 · 系统1 / m2 / v1 / onset=2

- **阻塞内容（模型最终原话）**：上加线区第三旋律音按上加二线读C6，指法4与弦位支持；D6仍不能完全排除，末音B5的加线亦略重叠。
- **出现轨迹**：首次在 `calls[9]`（blind）；在 calls `[9, 15, 21, 30, 35]` 出现；上轮 verify_1 出现=True。
- **模型原始输出**：calls[9].response_text；最终原样在 calls[35].response_text.uncertainties（其中 verify round=2）。
- **最终候选（同锚点）**：`['C6@2+1']`；**真值（同锚点）**：`['C6@2+1']`；候选额外项：`[]`。
- **严格对照结果**：[{'truth': 'C6@2+1', 'candidate': 'C6@2+1', 'diff': [], 'status': 'ok'}]。
- **归类**：`OVERCAUTIOUS_CORRECT` — 模型过度保守：最终候选在该锚点与真值严格一致，却仍报不确定。
- **根因说明**：模型已读对仍报不确定；校验器无条件 blocking，上轮同条带入复核后仍保留。
- **程序输入/中间值**：最终稿 `uncertainties[3]` 原样进入 `final-draft.json`；calls[30].request_user 的“尚未解决的不确定”下已有同 measure/voice/onset 条目；复核提示的“尚未解决的不确定”与候选 JSON 同时提供；`ScoreValidator.validate` 把此条直接变成 `UNCERTAIN blocking=true`。

### U05 · 系统1 / m2 / v2 / onset=0

- **阻塞内容（模型最终原话）**：二分低音组按C5、G3、E3读取；带0的中间低音受加线叠压，暂按第五弦空弦G3，D4仍有两可。
- **出现轨迹**：首次在 `calls[0]`（initial）；在 calls `[0, 9, 15, 21, 30, 35]` 出现；上轮 verify_1 出现=True。
- **模型原始输出**：calls[0].response_text；最终原样在 calls[35].response_text.uncertainties（其中 verify round=2）。
- **最终候选（同锚点）**：`['C5@0+2', 'E3@0+2', 'G3@0+2']`；**真值（同锚点）**：`['A3@0+2', 'D4@0+2', 'C5@0+2']`；候选额外项：`[]`。
- **严格对照结果**：[{'truth': 'A3@0+2', 'candidate': 'E3@0+2', 'diff': ['pitch', 'spelling', 'chord_group'], 'status': 'wrong'}, {'truth': 'D4@0+2', 'candidate': 'G3@0+2', 'diff': ['pitch', 'spelling', 'chord_group'], 'status': 'wrong'}, {'truth': 'C5@0+2', 'candidate': 'C5@0+2', 'diff': ['chord_group'], 'status': 'ok'}]。
- **归类**：`MODEL_MISREAD` — 模型读错（该锚点有错音/漏音/多音）；不确定只是把该错误暴露出来。
- **根因说明**：模型读错；复核提示带入 verify_1 同条不确定，模型在 verify_2 再次保留；校验器把任一 UNCERTAIN 一律设为 blocking。
- **程序输入/中间值**：最终稿 `uncertainties[4]` 原样进入 `final-draft.json`；calls[30].request_user 的“尚未解决的不确定”下已有同 measure/voice/onset 条目；复核提示的“尚未解决的不确定”与候选 JSON 同时提供；`ScoreValidator.validate` 把此条直接变成 `UNCERTAIN blocking=true`。

### U06 · 系统1 / m3 / v1 / onset=1

- **阻塞内容（模型最终原话）**：第二个四分音符按第四间及指法1读E5；线间略糊，D5不能完全排除。
- **出现轨迹**：首次在 `calls[0]`（initial）；在 calls `[0, 15, 21, 30, 35]` 出现；上轮 verify_1 出现=True。
- **模型原始输出**：calls[0].response_text；最终原样在 calls[35].response_text.uncertainties（其中 verify round=2）。
- **最终候选（同锚点）**：`['E5@1+1']`；**真值（同锚点）**：`['G5@1+1']`；候选额外项：`[]`。
- **严格对照结果**：[{'truth': 'G5@1+1', 'candidate': 'E5@1+1', 'diff': ['pitch', 'spelling', 'chord_group'], 'status': 'wrong'}]。
- **归类**：`MODEL_MISREAD` — 模型读错（该锚点有错音/漏音/多音）；不确定只是把该错误暴露出来。
- **根因说明**：模型读错；复核提示带入 verify_1 同条不确定，模型在 verify_2 再次保留；校验器把任一 UNCERTAIN 一律设为 blocking。
- **程序输入/中间值**：最终稿 `uncertainties[5]` 原样进入 `final-draft.json`；calls[30].request_user 的“尚未解决的不确定”下已有同 measure/voice/onset 条目；复核提示的“尚未解决的不确定”与候选 JSON 同时提供；`ScoreValidator.validate` 把此条直接变成 `UNCERTAIN blocking=true`。

### U07 · 系统1 / m3 / v1 / onset=3

- **阻塞内容（模型最终原话）**：加线区后两个四分音符按C6、B5读取；两音高度接近且加线拥挤，末音不能完全排除C6。
- **出现轨迹**：首次在 `calls[35]`（verify）；在 calls `[35]` 出现；上轮 verify_1 出现=False。
- **模型原始输出**：calls[35].response_text；最终原样在 calls[35].response_text.uncertainties（其中 verify round=2）。
- **最终候选（同锚点）**：`['B5@3+1']`；**真值（同锚点）**：`['D6@3+1']`；候选额外项：`[]`。
- **严格对照结果**：[{'truth': 'D6@3+1', 'candidate': 'B5@3+1', 'diff': ['pitch', 'spelling', 'chord_group'], 'status': 'wrong'}]。
- **归类**：`MODEL_MISREAD` — 模型读错（该锚点有错音/漏音/多音）；不确定只是把该错误暴露出来。
- **根因说明**：模型读错；此条只在最终 verify_2 新增，此时已达到 max_repair_rounds=2；校验器把任一 UNCERTAIN 一律设为 blocking。
- **程序输入/中间值**：最终稿 `uncertainties[6]` 原样进入 `final-draft.json`；上轮(verify_1)未见；本轮新出现；复核提示的“尚未解决的不确定”与候选 JSON 同时提供；`ScoreValidator.validate` 把此条直接变成 `UNCERTAIN blocking=true`。

### U08 · 系统1 / m3 / v2 / onset=0

- **阻塞内容（模型最终原话）**：二分低音组按C5、G3、E3读取；内声0音及最低加线受符头重叠影响，G3与D4仍有两可。
- **出现轨迹**：首次在 `calls[0]`（initial）；在 calls `[0, 9, 15, 21, 30, 35]` 出现；上轮 verify_1 出现=True。
- **模型原始输出**：calls[0].response_text；最终原样在 calls[35].response_text.uncertainties（其中 verify round=2）。
- **最终候选（同锚点）**：`['C5@0+2', 'E3@0+2', 'G3@0+2']`；**真值（同锚点）**：`['B3@0+2', 'G4@0+2', 'D5@0+2']`；候选额外项：`[]`。
- **严格对照结果**：[{'truth': 'B3@0+2', 'candidate': 'E3@0+2', 'diff': ['pitch', 'spelling', 'chord_group'], 'status': 'wrong'}, {'truth': 'G4@0+2', 'candidate': 'G3@0+2', 'diff': ['pitch', 'spelling', 'chord_group'], 'status': 'wrong'}, {'truth': 'D5@0+2', 'candidate': 'C5@0+2', 'diff': ['pitch', 'spelling', 'chord_group'], 'status': 'wrong'}]。
- **归类**：`MODEL_MISREAD` — 模型读错（该锚点有错音/漏音/多音）；不确定只是把该错误暴露出来。
- **根因说明**：模型读错；复核提示带入 verify_1 同条不确定，模型在 verify_2 再次保留；校验器把任一 UNCERTAIN 一律设为 blocking。
- **程序输入/中间值**：最终稿 `uncertainties[7]` 原样进入 `final-draft.json`；calls[30].request_user 的“尚未解决的不确定”下已有同 measure/voice/onset 条目；复核提示的“尚未解决的不确定”与候选 JSON 同时提供；`ScoreValidator.validate` 把此条直接变成 `UNCERTAIN blocking=true`。

### U09 · 系统1 / m4 / v1 / onset=1

- **阻塞内容（模型最终原话）**：第二个四分音符按第四间E5并由CV五品横按指法1支持读取；G5仍有两可。
- **出现轨迹**：首次在 `calls[35]`（verify）；在 calls `[35]` 出现；上轮 verify_1 出现=False。
- **模型原始输出**：calls[35].response_text；最终原样在 calls[35].response_text.uncertainties（其中 verify round=2）。
- **最终候选（同锚点）**：`['E5@1+1']`；**真值（同锚点）**：`['C6@1+1']`；候选额外项：`[]`。
- **严格对照结果**：[{'truth': 'C6@1+1', 'candidate': 'E5@1+1', 'diff': ['pitch', 'spelling', 'chord_group'], 'status': 'wrong'}]。
- **归类**：`MODEL_MISREAD` — 模型读错（该锚点有错音/漏音/多音）；不确定只是把该错误暴露出来。
- **根因说明**：模型读错；此条只在最终 verify_2 新增，此时已达到 max_repair_rounds=2；校验器把任一 UNCERTAIN 一律设为 blocking。
- **程序输入/中间值**：最终稿 `uncertainties[8]` 原样进入 `final-draft.json`；上轮(verify_1)未见；本轮新出现；复核提示的“尚未解决的不确定”与候选 JSON 同时提供；`ScoreValidator.validate` 把此条直接变成 `UNCERTAIN blocking=true`。

### U10 · 系统1 / m4 / v1 / onset=2

- **阻塞内容（模型最终原话）**：连梁首音按第五线上方间G5、指法3及C大三和弦五音读取；第五线F#5仍有两可。
- **出现轨迹**：首次在 `calls[21]`（final_audit）；在 calls `[21, 30, 35]` 出现；上轮 verify_1 出现=True。
- **模型原始输出**：calls[21].response_text；最终原样在 calls[35].response_text.uncertainties（其中 verify round=2）。
- **最终候选（同锚点）**：`['G5@2+1/2']`；**真值（同锚点）**：`['B5@2+1/2']`；候选额外项：`[]`。
- **严格对照结果**：[{'truth': 'B5@2+1/2', 'candidate': 'G5@2+1/2', 'diff': ['pitch', 'spelling', 'chord_group'], 'status': 'wrong'}]。
- **归类**：`MODEL_MISREAD` — 模型读错（该锚点有错音/漏音/多音）；不确定只是把该错误暴露出来。
- **根因说明**：模型读错；复核提示带入 verify_1 同条不确定，模型在 verify_2 再次保留；校验器把任一 UNCERTAIN 一律设为 blocking。
- **程序输入/中间值**：最终稿 `uncertainties[9]` 原样进入 `final-draft.json`；calls[30].request_user 的“尚未解决的不确定”下已有同 measure/voice/onset 条目；复核提示的“尚未解决的不确定”与候选 JSON 同时提供；`ScoreValidator.validate` 把此条直接变成 `UNCERTAIN blocking=true`。

### U11 · 系统1 / m4 / v1 / onset=7/2

- **阻塞内容（模型最终原话）**：连梁末音按上加一间B5读取；加线符头略拥挤，C6仍不能完全排除。
- **出现轨迹**：首次在 `calls[0]`（initial）；在 calls `[0, 15, 21, 30, 35]` 出现；上轮 verify_1 出现=True。
- **模型原始输出**：calls[0].response_text；最终原样在 calls[35].response_text.uncertainties（其中 verify round=2）。
- **最终候选（同锚点）**：`['B5@7/2+1/2']`；**真值（同锚点）**：`['E6@7/2+1/2']`；候选额外项：`[]`。
- **严格对照结果**：[{'truth': 'E6@7/2+1/2', 'candidate': 'B5@7/2+1/2', 'diff': ['pitch', 'spelling', 'chord_group'], 'status': 'wrong'}]。
- **归类**：`MODEL_MISREAD` — 模型读错（该锚点有错音/漏音/多音）；不确定只是把该错误暴露出来。
- **根因说明**：模型读错；复核提示带入 verify_1 同条不确定，模型在 verify_2 再次保留；校验器把任一 UNCERTAIN 一律设为 blocking。
- **程序输入/中间值**：最终稿 `uncertainties[10]` 原样进入 `final-draft.json`；calls[30].request_user 的“尚未解决的不确定”下已有同 measure/voice/onset 条目；复核提示的“尚未解决的不确定”与候选 JSON 同时提供；`ScoreValidator.validate` 把此条直接变成 `UNCERTAIN blocking=true`。

### U12 · 系统2 / m6 / v1 / onset=0

- **阻塞内容（模型最终原话）**：开头竖叠全音符和弦受压缩：按B4-D5-G#5读取；最高菱形符头的加线/间位、临时升号究竟属于G还是D，以及中间D自然/升D仍有两可。
- **出现轨迹**：首次在 `calls[1]`（initial）；在 calls `[1, 8, 17, 22, 26, 33]` 出现；上轮 verify_1 出现=True。
- **模型原始输出**：calls[1].response_text；最终原样在 calls[33].response_text.uncertainties（其中 verify round=2）。
- **最终候选（同锚点）**：`['B4@0+4', 'D5@0+4', 'G#5@0+4']`；**真值（同锚点）**：`['C5@0+4', 'F#5@0+4', 'A#5@0+4']`；候选额外项：`[]`。
- **严格对照结果**：[{'truth': 'C5@0+4', 'candidate': 'B4@0+4', 'diff': ['pitch', 'spelling', 'chord_group'], 'status': 'wrong'}, {'truth': 'F#5@0+4', 'candidate': 'D5@0+4', 'diff': ['pitch', 'spelling', 'chord_group'], 'status': 'wrong'}, {'truth': 'A#5@0+4', 'candidate': 'G#5@0+4', 'diff': ['pitch', 'spelling', 'chord_group'], 'status': 'wrong'}]。
- **归类**：`MODEL_MISREAD` — 模型读错（该锚点有错音/漏音/多音）；不确定只是把该错误暴露出来。
- **根因说明**：模型读错；复核提示带入 verify_1 同条不确定，模型在 verify_2 再次保留；校验器把任一 UNCERTAIN 一律设为 blocking。
- **程序输入/中间值**：最终稿 `uncertainties[11]` 原样进入 `final-draft.json`；calls[26].request_user 的“尚未解决的不确定”下已有同 measure/voice/onset 条目；复核提示的“尚未解决的不确定”与候选 JSON 同时提供；`ScoreValidator.validate` 把此条直接变成 `UNCERTAIN blocking=true`。

### U13 · 系统2 / m6 / v2 / onset=0

- **阻塞内容（模型最终原话）**：下方弯曲休止符按四分休止读取；其具体形态与声部归属略模糊。
- **出现轨迹**：首次在 `calls[8]`（blind）；在 calls `[8, 17, 22, 26, 33]` 出现；上轮 verify_1 出现=True。
- **模型原始输出**：calls[8].response_text；最终原样在 calls[33].response_text.uncertainties（其中 verify round=2）。
- **最终候选（同锚点）**：`[]`；**真值（同锚点）**：`[]`；候选额外项：`[]`。
- **严格对照结果**：[]。
- **归类**：`OVERCAUTIOUS_CORRECT` — 模型过度保守：最终候选在该锚点与真值严格一致，却仍报不确定。
- **根因说明**：模型已读对仍报不确定；校验器无条件 blocking，上轮同条带入复核后仍保留。
- **程序输入/中间值**：最终稿 `uncertainties[12]` 原样进入 `final-draft.json`；calls[26].request_user 的“尚未解决的不确定”下已有同 measure/voice/onset 条目；复核提示的“尚未解决的不确定”与候选 JSON 同时提供；`ScoreValidator.validate` 把此条直接变成 `UNCERTAIN blocking=true`。

### U14 · 系统2 / m6 / v2 / onset=1

- **阻塞内容（模型最终原话）**：三个向下符干菱形重复音按第二间A4读取；其与VII把位、圈5弦号及泛音节点的对应关系仍不完全清楚。
- **出现轨迹**：首次在 `calls[1]`（initial）；在 calls `[1, 17, 22, 26, 33]` 出现；上轮 verify_1 出现=True。
- **模型原始输出**：calls[1].response_text；最终原样在 calls[33].response_text.uncertainties（其中 verify round=2）。
- **最终候选（同锚点）**：`['A4@1+1']`；**真值（同锚点）**：`['D5@1+1']`；候选额外项：`[]`。
- **严格对照结果**：[{'truth': 'D5@1+1', 'candidate': 'A4@1+1', 'diff': ['pitch', 'spelling', 'chord_group'], 'status': 'wrong'}]。
- **归类**：`MODEL_MISREAD` — 模型读错（该锚点有错音/漏音/多音）；不确定只是把该错误暴露出来。
- **根因说明**：模型读错；复核提示带入 verify_1 同条不确定，模型在 verify_2 再次保留；校验器把任一 UNCERTAIN 一律设为 blocking。
- **程序输入/中间值**：最终稿 `uncertainties[13]` 原样进入 `final-draft.json`；calls[26].request_user 的“尚未解决的不确定”下已有同 measure/voice/onset 条目；复核提示的“尚未解决的不确定”与候选 JSON 同时提供；`ScoreValidator.validate` 把此条直接变成 `UNCERTAIN blocking=true`。

### U15 · 系统2 / m7 / v1 / onset=0

- **阻塞内容（模型最终原话）**：第一结尾XII泛音和弦中间/最高菱形符头的线位略模糊；按A4-D5-G5读取。
- **出现轨迹**：首次在 `calls[1]`（initial）；在 calls `[1, 8, 17, 22, 26, 33]` 出现；上轮 verify_1 出现=True。
- **模型原始输出**：calls[1].response_text；最终原样在 calls[33].response_text.uncertainties（其中 verify round=2）。
- **最终候选（同锚点）**：`['A4@0+4', 'D5@0+4', 'G5@0+4']`；**真值（同锚点）**：`['G4@0+4', 'D5@0+4', 'G5@0+4', 'B5@0+4']`；候选额外项：`[]`。
- **严格对照结果**：[{'truth': 'G4@0+4', 'candidate': 'A4@0+4', 'diff': ['pitch', 'spelling', 'chord_group'], 'status': 'wrong'}, {'truth': 'D5@0+4', 'candidate': 'D5@0+4', 'diff': ['chord_group'], 'status': 'ok'}, {'truth': 'G5@0+4', 'candidate': 'G5@0+4', 'diff': ['chord_group'], 'status': 'ok'}, {'truth': 'B5@0+4', 'status': 'miss'}]。
- **归类**：`MODEL_MISREAD` — 模型读错（该锚点有错音/漏音/多音）；不确定只是把该错误暴露出来。
- **根因说明**：模型读错；复核提示带入 verify_1 同条不确定，模型在 verify_2 再次保留；校验器把任一 UNCERTAIN 一律设为 blocking。
- **程序输入/中间值**：最终稿 `uncertainties[14]` 原样进入 `final-draft.json`；calls[26].request_user 的“尚未解决的不确定”下已有同 measure/voice/onset 条目；复核提示的“尚未解决的不确定”与候选 JSON 同时提供；`ScoreValidator.validate` 把此条直接变成 `UNCERTAIN blocking=true`。

### U16 · 系统2 / m7 / v1 / onset=0

- **阻塞内容（模型最终原话）**：本行仅印出小节号6；第一/第二结尾后的连续编号7、8等为本行视觉续排，原印刷谱未另印这些小节号。
- **出现轨迹**：首次在 `calls[1]`（initial）；在 calls `[1, 8, 17, 22, 26, 33]` 出现；上轮 verify_1 出现=True。
- **模型原始输出**：calls[1].response_text；最终原样在 calls[33].response_text.uncertainties（其中 verify round=2）。
- **最终候选（同锚点）**：`['A4@0+4', 'D5@0+4', 'G5@0+4']`；**真值（同锚点）**：`['G4@0+4', 'D5@0+4', 'G5@0+4', 'B5@0+4']`；候选额外项：`[]`。
- **严格对照结果**：[{'truth': 'G4@0+4', 'candidate': 'A4@0+4', 'diff': ['pitch', 'spelling', 'chord_group'], 'status': 'wrong'}, {'truth': 'D5@0+4', 'candidate': 'D5@0+4', 'diff': ['chord_group'], 'status': 'ok'}, {'truth': 'G5@0+4', 'candidate': 'G5@0+4', 'diff': ['chord_group'], 'status': 'ok'}, {'truth': 'B5@0+4', 'status': 'miss'}]。
- **归类**：`SCHEMA_META_AS_UNCERTAIN` — 提示/字段结构：印刷小节号说明被塞进阻塞式不确定项（非音符歧义）。
- **根因说明**：提示/schema 把所有 free-text uncertainty 一律当阻塞项；本句只是印刷编号说明，不能靠继续读图消解。
- **程序输入/中间值**：最终稿 `uncertainties[15]` 原样进入 `final-draft.json`；calls[26].request_user 的“尚未解决的不确定”下已有同 measure/voice/onset 条目；复核提示的“尚未解决的不确定”与候选 JSON 同时提供；`ScoreValidator.validate` 把此条直接变成 `UNCERTAIN blocking=true`。

### U17 · 系统2 / m8 / v1 / onset=0

- **阻塞内容（模型最终原话）**：第二结尾C IV全音符和弦按B7音组读为B3-F#4-D#5-A5；横按线与指法数字遮挡下最低B3及内声部F#4线位仍不完全确定，亦存在读作G#-B-D#-G#等较低/内声部的可能。
- **出现轨迹**：首次在 `calls[1]`（initial）；在 calls `[1, 8, 17, 22, 26, 33]` 出现；上轮 verify_1 出现=True。
- **模型原始输出**：calls[1].response_text；最终原样在 calls[33].response_text.uncertainties（其中 verify round=2）。
- **最终候选（同锚点）**：`['A5@0+4', 'B3@0+4', 'D#5@0+4', 'F#4@0+4']`；**真值（同锚点）**：`['B3@0+4', 'F#4@0+4', 'D#5@0+4', 'B5@0+4']`；候选额外项：`[]`。
- **严格对照结果**：[{'truth': 'B3@0+4', 'candidate': 'B3@0+4', 'diff': ['chord_group'], 'status': 'ok'}, {'truth': 'F#4@0+4', 'candidate': 'F#4@0+4', 'diff': ['chord_group'], 'status': 'ok'}, {'truth': 'D#5@0+4', 'candidate': 'D#5@0+4', 'diff': ['chord_group'], 'status': 'ok'}, {'truth': 'B5@0+4', 'candidate': 'A5@0+4', 'diff': ['pitch', 'spelling', 'chord_group'], 'status': 'wrong'}]。
- **归类**：`MODEL_MISREAD` — 模型读错（该锚点有错音/漏音/多音）；不确定只是把该错误暴露出来。
- **根因说明**：模型读错；复核提示带入 verify_1 同条不确定，模型在 verify_2 再次保留；校验器把任一 UNCERTAIN 一律设为 blocking。
- **程序输入/中间值**：最终稿 `uncertainties[16]` 原样进入 `final-draft.json`；calls[26].request_user 的“尚未解决的不确定”下已有同 measure/voice/onset 条目；复核提示的“尚未解决的不确定”与候选 JSON 同时提供；`ScoreValidator.validate` 把此条直接变成 `UNCERTAIN blocking=true`。

### U18 · 系统2 / m9 / v1 / onset=0

- **阻塞内容（模型最终原话）**：双纵线后的起始三音和弦按D5-F#5-A5读取；图面压缩下最低/中间符头线位仍有两可。
- **出现轨迹**：首次在 `calls[1]`（initial）；在 calls `[1, 8, 17, 22, 26, 33]` 出现；上轮 verify_1 出现=True。
- **模型原始输出**：calls[1].response_text；最终原样在 calls[33].response_text.uncertainties（其中 verify round=2）。
- **最终候选（同锚点）**：`['A5@0+1', 'D5@0+1', 'F#5@0+1']`；**真值（同锚点）**：`['B5@0+1']`；候选额外项：`[]`。
- **严格对照结果**：[{'truth': 'B5@0+1', 'candidate': 'A5@0+1', 'diff': ['pitch', 'spelling', 'chord_group'], 'status': 'wrong'}]。
- **归类**：`MODEL_MISREAD` — 模型读错（该锚点有错音/漏音/多音）；不确定只是把该错误暴露出来。
- **根因说明**：模型读错；复核提示带入 verify_1 同条不确定，模型在 verify_2 再次保留；校验器把任一 UNCERTAIN 一律设为 blocking。
- **程序输入/中间值**：最终稿 `uncertainties[17]` 原样进入 `final-draft.json`；calls[26].request_user 的“尚未解决的不确定”下已有同 measure/voice/onset 条目；复核提示的“尚未解决的不确定”与候选 JSON 同时提供；`ScoreValidator.validate` 把此条直接变成 `UNCERTAIN blocking=true`。

### U19 · 系统2 / m9 / v1 / onset=1

- **阻塞内容（模型最终原话）**：高音单音及末尾单音按C6读取；加线数在压缩图中易与B5混读，主音按D6读取。
- **出现轨迹**：首次在 `calls[17]`（calibrate）；在 calls `[17, 22, 26, 33]` 出现；上轮 verify_1 出现=True。
- **模型原始输出**：calls[17].response_text；最终原样在 calls[33].response_text.uncertainties（其中 verify round=2）。
- **最终候选（同锚点）**：`['C6@1+1']`；**真值（同锚点）**：`['B5@1+1']`；候选额外项：`[]`。
- **严格对照结果**：[{'truth': 'B5@1+1', 'candidate': 'C6@1+1', 'diff': ['pitch', 'spelling', 'chord_group'], 'status': 'wrong'}]。
- **归类**：`MODEL_MISREAD` — 模型读错（该锚点有错音/漏音/多音）；不确定只是把该错误暴露出来。
- **根因说明**：模型读错；复核提示带入 verify_1 同条不确定，模型在 verify_2 再次保留；校验器把任一 UNCERTAIN 一律设为 blocking。
- **程序输入/中间值**：最终稿 `uncertainties[18]` 原样进入 `final-draft.json`；calls[26].request_user 的“尚未解决的不确定”下已有同 measure/voice/onset 条目；复核提示的“尚未解决的不确定”与候选 JSON 同时提供；`ScoreValidator.validate` 把此条直接变成 `UNCERTAIN blocking=true`。

### U20 · 系统2 / m9 / v1 / onset=2

- **阻塞内容（模型最终原话）**：倚音按C6读取；小音符符尾数及是否带临时记号不完全清楚。
- **出现轨迹**：首次在 `calls[8]`（blind）；在 calls `[8, 17, 22, 26, 33]` 出现；上轮 verify_1 出现=True。
- **模型原始输出**：calls[8].response_text；最终原样在 calls[33].response_text.uncertainties（其中 verify round=2）。
- **最终候选（同锚点）**：`['C6@2+0(grace)', 'D6@2+1']`；**真值（同锚点）**：`['D6@2+0(grace)', 'E6@2+1']`；候选额外项：`[]`。
- **严格对照结果**：[{'truth': 'D6@2+0(grace)', 'candidate': 'C6@2+0(grace)', 'diff': ['pitch', 'spelling', 'chord_group'], 'status': 'wrong'}, {'truth': 'E6@2+1', 'candidate': 'D6@2+1', 'diff': ['pitch', 'spelling', 'chord_group'], 'status': 'wrong'}]。
- **归类**：`MODEL_MISREAD` — 模型读错（该锚点有错音/漏音/多音）；不确定只是把该错误暴露出来。
- **根因说明**：模型读错；复核提示带入 verify_1 同条不确定，模型在 verify_2 再次保留；校验器把任一 UNCERTAIN 一律设为 blocking。
- **程序输入/中间值**：最终稿 `uncertainties[19]` 原样进入 `final-draft.json`；calls[26].request_user 的“尚未解决的不确定”下已有同 measure/voice/onset 条目；复核提示的“尚未解决的不确定”与候选 JSON 同时提供；`ScoreValidator.validate` 把此条直接变成 `UNCERTAIN blocking=true`。

### U21 · 系统2 / m9 / v2 / onset=0

- **阻塞内容（模型最终原话）**：谱表中黑色休止块按整小节全休止读为4；其悬挂/坐落线位受压缩影响，形态也近二分休止。
- **出现轨迹**：首次在 `calls[1]`（initial）；在 calls `[1, 8, 17, 22, 26, 33]` 出现；上轮 verify_1 出现=True。
- **模型原始输出**：calls[1].response_text；最终原样在 calls[33].response_text.uncertainties（其中 verify round=2）。
- **最终候选（同锚点）**：`[]`；**真值（同锚点）**：`['E5@0+2', 'G5@0+2']`；候选额外项：`[]`。
- **严格对照结果**：[{'truth': 'E5@0+2', 'candidate': 'D5@0+1', 'diff': ['pitch', 'spelling', 'duration', 'voice', 'chord_group'], 'status': 'wrong'}, {'truth': 'G5@0+2', 'candidate': 'F#5@0+1', 'diff': ['pitch', 'spelling', 'duration', 'voice', 'chord_group'], 'status': 'wrong'}]。
- **归类**：`MODEL_MISREAD` — 模型读错（该锚点有错音/漏音/多音）；不确定只是把该错误暴露出来。
- **根因说明**：模型读错；复核提示带入 verify_1 同条不确定，模型在 verify_2 再次保留；校验器把任一 UNCERTAIN 一律设为 blocking。
- **程序输入/中间值**：最终稿 `uncertainties[20]` 原样进入 `final-draft.json`；calls[26].request_user 的“尚未解决的不确定”下已有同 measure/voice/onset 条目；复核提示的“尚未解决的不确定”与候选 JSON 同时提供；`ScoreValidator.validate` 把此条直接变成 `UNCERTAIN blocking=true`。

### U22 · 系统2 / m10 / v1 / onset=0

- **阻塞内容（模型最终原话）**：第一和弦按B4-D5-G5读取；最高音及内声部线位较拥挤。
- **出现轨迹**：首次在 `calls[1]`（initial）；在 calls `[1, 17, 22, 26, 33]` 出现；上轮 verify_1 出现=True。
- **模型原始输出**：calls[1].response_text；最终原样在 calls[33].response_text.uncertainties（其中 verify round=2）。
- **最终候选（同锚点）**：`['B4@0+1', 'D5@0+1', 'G5@0+1']`；**真值（同锚点）**：`['D6@0+1']`；候选额外项：`[]`。
- **严格对照结果**：[{'truth': 'D6@0+1', 'candidate': 'G5@0+1', 'diff': ['pitch', 'spelling', 'chord_group'], 'status': 'wrong'}]。
- **归类**：`MODEL_MISREAD` — 模型读错（该锚点有错音/漏音/多音）；不确定只是把该错误暴露出来。
- **根因说明**：模型读错；复核提示带入 verify_1 同条不确定，模型在 verify_2 再次保留；校验器把任一 UNCERTAIN 一律设为 blocking。
- **程序输入/中间值**：最终稿 `uncertainties[21]` 原样进入 `final-draft.json`；calls[26].request_user 的“尚未解决的不确定”下已有同 measure/voice/onset 条目；复核提示的“尚未解决的不确定”与候选 JSON 同时提供；`ScoreValidator.validate` 把此条直接变成 `UNCERTAIN blocking=true`。

### U23 · 系统2 / m10 / v1 / onset=1

- **阻塞内容（模型最终原话）**：两个高音单音按上加一线A5读取；加线数压缩，八度仍有误读可能。
- **出现轨迹**：首次在 `calls[17]`（calibrate）；在 calls `[17, 22, 26, 33]` 出现；上轮 verify_1 出现=True。
- **模型原始输出**：calls[17].response_text；最终原样在 calls[33].response_text.uncertainties（其中 verify round=2）。
- **最终候选（同锚点）**：`['A5@1+1']`；**真值（同锚点）**：`['D6@1+1']`；候选额外项：`[]`。
- **严格对照结果**：[{'truth': 'D6@1+1', 'candidate': 'A5@1+1', 'diff': ['pitch', 'spelling', 'chord_group'], 'status': 'wrong'}]。
- **归类**：`MODEL_MISREAD` — 模型读错（该锚点有错音/漏音/多音）；不确定只是把该错误暴露出来。
- **根因说明**：模型读错；复核提示带入 verify_1 同条不确定，模型在 verify_2 再次保留；校验器把任一 UNCERTAIN 一律设为 blocking。
- **程序输入/中间值**：最终稿 `uncertainties[22]` 原样进入 `final-draft.json`；calls[26].request_user 的“尚未解决的不确定”下已有同 measure/voice/onset 条目；复核提示的“尚未解决的不确定”与候选 JSON 同时提供；`ScoreValidator.validate` 把此条直接变成 `UNCERTAIN blocking=true`。

### U24 · 系统2 / m10 / v1 / onset=2

- **阻塞内容（模型最终原话）**：第二和弦按G4-B4-D5读取；与前和弦为同和弦不同排列，但拥挤处组成仍可能另有读法。
- **出现轨迹**：首次在 `calls[8]`（blind）；在 calls `[8, 17, 22, 26, 33]` 出现；上轮 verify_1 出现=True。
- **模型原始输出**：calls[8].response_text；最终原样在 calls[33].response_text.uncertainties（其中 verify round=2）。
- **最终候选（同锚点）**：`['B4@2+1', 'D5@2+1', 'G4@2+1']`；**真值（同锚点）**：`['B5@2+1']`；候选额外项：`[]`。
- **严格对照结果**：[{'truth': 'B5@2+1', 'candidate': 'D5@2+1', 'diff': ['pitch', 'spelling', 'chord_group'], 'status': 'wrong'}]。
- **归类**：`MODEL_MISREAD` — 模型读错（该锚点有错音/漏音/多音）；不确定只是把该错误暴露出来。
- **根因说明**：模型读错；复核提示带入 verify_1 同条不确定，模型在 verify_2 再次保留；校验器把任一 UNCERTAIN 一律设为 blocking。
- **程序输入/中间值**：最终稿 `uncertainties[23]` 原样进入 `final-draft.json`；calls[26].request_user 的“尚未解决的不确定”下已有同 measure/voice/onset 条目；复核提示的“尚未解决的不确定”与候选 JSON 同时提供；`ScoreValidator.validate` 把此条直接变成 `UNCERTAIN blocking=true`。

### U25 · 系统2 / m10 / v2 / onset=0

- **阻塞内容（模型最终原话）**：黑色休止块按整小节全休止读为4；二分/全休止形态仍有歧义。
- **出现轨迹**：首次在 `calls[1]`（initial）；在 calls `[1, 8, 17, 22, 26, 33]` 出现；上轮 verify_1 出现=True。
- **模型原始输出**：calls[1].response_text；最终原样在 calls[33].response_text.uncertainties（其中 verify round=2）。
- **最终候选（同锚点）**：`[]`；**真值（同锚点）**：`['F#5@0+2', 'B5@0+2']`；候选额外项：`[]`。
- **严格对照结果**：[{'truth': 'F#5@0+2', 'candidate': 'B4@0+1', 'diff': ['pitch', 'spelling', 'duration', 'voice', 'chord_group'], 'status': 'wrong'}, {'truth': 'B5@0+2', 'candidate': 'D5@0+1', 'diff': ['pitch', 'spelling', 'duration', 'voice', 'chord_group'], 'status': 'wrong'}]。
- **归类**：`MODEL_MISREAD` — 模型读错（该锚点有错音/漏音/多音）；不确定只是把该错误暴露出来。
- **根因说明**：模型读错；复核提示带入 verify_1 同条不确定，模型在 verify_2 再次保留；校验器把任一 UNCERTAIN 一律设为 blocking。
- **程序输入/中间值**：最终稿 `uncertainties[24]` 原样进入 `final-draft.json`；calls[26].request_user 的“尚未解决的不确定”下已有同 measure/voice/onset 条目；复核提示的“尚未解决的不确定”与候选 JSON 同时提供；`ScoreValidator.validate` 把此条直接变成 `UNCERTAIN blocking=true`。

### U26 · 系统2 / m11 / v1 / onset=0

- **阻塞内容（模型最终原话）**：起始和弦按与m9相同动机读作D5-F#5-A5；符头压缩，亦不能完全排除B4-D5-G5读法。
- **出现轨迹**：首次在 `calls[1]`（initial）；在 calls `[1, 8, 17, 22, 26, 33]` 出现；上轮 verify_1 出现=True。
- **模型原始输出**：calls[1].response_text；最终原样在 calls[33].response_text.uncertainties（其中 verify round=2）。
- **最终候选（同锚点）**：`['A5@0+1', 'D5@0+1', 'F#5@0+1']`；**真值（同锚点）**：`['G5@0+1']`；候选额外项：`[]`。
- **严格对照结果**：[{'truth': 'G5@0+1', 'candidate': 'A5@0+1', 'diff': ['pitch', 'spelling', 'chord_group'], 'status': 'wrong'}]。
- **归类**：`MODEL_MISREAD` — 模型读错（该锚点有错音/漏音/多音）；不确定只是把该错误暴露出来。
- **根因说明**：模型读错；复核提示带入 verify_1 同条不确定，模型在 verify_2 再次保留；校验器把任一 UNCERTAIN 一律设为 blocking。
- **程序输入/中间值**：最终稿 `uncertainties[25]` 原样进入 `final-draft.json`；calls[26].request_user 的“尚未解决的不确定”下已有同 measure/voice/onset 条目；复核提示的“尚未解决的不确定”与候选 JSON 同时提供；`ScoreValidator.validate` 把此条直接变成 `UNCERTAIN blocking=true`。

### U27 · 系统2 / m11 / v1 / onset=1

- **阻塞内容（模型最终原话）**：高音前后单音按C6、倚音按C6、主音按D6读取；加线数及倚音小符头位置仍较模糊，存在B5-C6-D6读法的两可。
- **出现轨迹**：首次在 `calls[22]`（final_audit）；在 calls `[22, 26, 33]` 出现；上轮 verify_1 出现=True。
- **模型原始输出**：calls[22].response_text；最终原样在 calls[33].response_text.uncertainties（其中 verify round=2）。
- **最终候选（同锚点）**：`['C6@1+1']`；**真值（同锚点）**：`['G5@1+1']`；候选额外项：`[]`。
- **严格对照结果**：[{'truth': 'G5@1+1', 'candidate': 'C6@1+1', 'diff': ['pitch', 'spelling', 'chord_group'], 'status': 'wrong'}]。
- **归类**：`MODEL_MISREAD` — 模型读错（该锚点有错音/漏音/多音）；不确定只是把该错误暴露出来。
- **根因说明**：模型读错；复核提示带入 verify_1 同条不确定，模型在 verify_2 再次保留；校验器把任一 UNCERTAIN 一律设为 blocking。
- **程序输入/中间值**：最终稿 `uncertainties[26]` 原样进入 `final-draft.json`；calls[26].request_user 的“尚未解决的不确定”下已有同 measure/voice/onset 条目；复核提示的“尚未解决的不确定”与候选 JSON 同时提供；`ScoreValidator.validate` 把此条直接变成 `UNCERTAIN blocking=true`。

### U28 · 系统2 / m11 / v2 / onset=0

- **阻塞内容（模型最终原话）**：谱表休止块按整小节全休止读为4，仍可能是二分休止形态。
- **出现轨迹**：首次在 `calls[1]`（initial）；在 calls `[1, 8, 17, 22, 26, 33]` 出现；上轮 verify_1 出现=True。
- **模型原始输出**：calls[1].response_text；最终原样在 calls[33].response_text.uncertainties（其中 verify round=2）。
- **最终候选（同锚点）**：`[]`；**真值（同锚点）**：`['B4@0+2', 'E5@0+2']`；候选额外项：`[]`。
- **严格对照结果**：[{'truth': 'B4@0+2', 'candidate': 'D5@0+1', 'diff': ['pitch', 'spelling', 'duration', 'voice', 'chord_group'], 'status': 'wrong'}, {'truth': 'E5@0+2', 'candidate': 'F#5@0+1', 'diff': ['pitch', 'spelling', 'duration', 'voice', 'chord_group'], 'status': 'wrong'}]。
- **归类**：`MODEL_MISREAD` — 模型读错（该锚点有错音/漏音/多音）；不确定只是把该错误暴露出来。
- **根因说明**：模型读错；复核提示带入 verify_1 同条不确定，模型在 verify_2 再次保留；校验器把任一 UNCERTAIN 一律设为 blocking。
- **程序输入/中间值**：最终稿 `uncertainties[27]` 原样进入 `final-draft.json`；calls[26].request_user 的“尚未解决的不确定”下已有同 measure/voice/onset 条目；复核提示的“尚未解决的不确定”与候选 JSON 同时提供；`ScoreValidator.validate` 把此条直接变成 `UNCERTAIN blocking=true`。

### U29 · 系统3 / m14 / v1 / onset=3

- **阻塞内容（模型最终原话）**：CV处最高黑符头与上加一线紧贴或位于其上，已按指法4及第五品横按加七品小横按的Bm音型改读B5；仅从符头与加线的贴合形态看，A5仍有极小两可。
- **出现轨迹**：首次在 `calls[2]`（initial）；在 calls `[2, 16, 24, 29, 36]` 出现；上轮 verify_1 出现=True。
- **模型原始输出**：calls[2].response_text；最终原样在 calls[36].response_text.uncertainties（其中 verify round=2）。
- **最终候选（同锚点）**：`['B5@3+1', 'D5@3+1', 'F#5@3+1']`；**真值（同锚点）**：`['C5@3+1', 'E5@3+1', 'C6@3+1']`；候选额外项：`[]`。
- **严格对照结果**：[{'truth': 'C5@3+1', 'candidate': 'D5@3+1', 'diff': ['pitch', 'spelling', 'chord_group'], 'status': 'wrong'}, {'truth': 'E5@3+1', 'candidate': 'F#5@3+1', 'diff': ['pitch', 'spelling', 'chord_group'], 'status': 'wrong'}, {'truth': 'C6@3+1', 'candidate': 'B5@3+1', 'diff': ['pitch', 'spelling', 'chord_group'], 'status': 'wrong'}]。
- **归类**：`MODEL_MISREAD` — 模型读错（该锚点有错音/漏音/多音）；不确定只是把该错误暴露出来。
- **根因说明**：模型读错；复核提示带入 verify_1 同条不确定，模型在 verify_2 再次保留；校验器把任一 UNCERTAIN 一律设为 blocking。
- **程序输入/中间值**：最终稿 `uncertainties[28]` 原样进入 `final-draft.json`；calls[29].request_user 的“尚未解决的不确定”下已有同 measure/voice/onset 条目；复核提示的“尚未解决的不确定”与候选 JSON 同时提供；`ScoreValidator.validate` 把此条直接变成 `UNCERTAIN blocking=true`。

### U30 · 系统3 / m16 / v2 / onset=2

- **阻塞内容（模型最终原话）**：谱表下方黑色矩形休止符排印明显低于常规二分休止位置；按低音声部二分音符后的余量补作二分休止，其声部归属依时值推定。
- **出现轨迹**：首次在 `calls[16]`（calibrate）；在 calls `[16, 24, 29, 36]` 出现；上轮 verify_1 出现=True。
- **模型原始输出**：calls[16].response_text；最终原样在 calls[36].response_text.uncertainties（其中 verify round=2）。
- **最终候选（同锚点）**：`[]`；**真值（同锚点）**：`[]`；候选额外项：`[]`。
- **严格对照结果**：[]。
- **归类**：`OVERCAUTIOUS_CORRECT` — 模型过度保守：最终候选在该锚点与真值严格一致，却仍报不确定。
- **根因说明**：模型已读对仍报不确定；校验器无条件 blocking，上轮同条带入复核后仍保留。
- **程序输入/中间值**：最终稿 `uncertainties[29]` 原样进入 `final-draft.json`；calls[29].request_user 的“尚未解决的不确定”下已有同 measure/voice/onset 条目；复核提示的“尚未解决的不确定”与候选 JSON 同时提供；`ScoreValidator.validate` 把此条直接变成 `UNCERTAIN blocking=true`。

### U31 · 系统5 / m23 / v1 / onset=0

- **阻塞内容（模型最终原话）**：第一组组首共用的低音符头被附点低音及横按/指法标记遮挡，无法直接看清完整符头；按 C VII 横按（第4弦7品）及组内后续指法推为 A4，仍不能完全排除其他横按音。
- **出现轨迹**：首次在 `calls[4]`（initial）；在 calls `[4, 13, 20, 28, 34]` 出现；上轮 verify_1 出现=True。
- **模型原始输出**：calls[4].response_text；最终原样在 calls[34].response_text.uncertainties（其中 verify round=2）。
- **最终候选（同锚点）**：`['A4@0+1/8']`；**真值（同锚点）**：`['G3@0+1/8']`；候选额外项：`[]`。
- **严格对照结果**：[{'truth': 'G3@0+1/8', 'candidate': 'A4@0+1/8', 'diff': ['pitch', 'spelling', 'chord_group'], 'status': 'wrong'}]。
- **归类**：`MODEL_MISREAD` — 模型读错（该锚点有错音/漏音/多音）；不确定只是把该错误暴露出来。
- **根因说明**：模型读错；复核提示带入 verify_1 同条不确定，模型在 verify_2 再次保留；校验器把任一 UNCERTAIN 一律设为 blocking。
- **程序输入/中间值**：最终稿 `uncertainties[30]` 原样进入 `final-draft.json`；calls[28].request_user 的“尚未解决的不确定”下已有同 measure/voice/onset 条目；复核提示的“尚未解决的不确定”与候选 JSON 同时提供；`ScoreValidator.validate` 把此条直接变成 `UNCERTAIN blocking=true`。

### U32 · 系统5 / m23 / v2 / onset=0

- **阻塞内容（模型最终原话）**：第一组组首八分音符与 voice 1 首个三十二分共用同一被遮挡符头；按 C VII 横按推为 A4，直接符头形态仍未完全核验。
- **出现轨迹**：首次在 `calls[20]`（final_audit）；在 calls `[20, 28, 34]` 出现；上轮 verify_1 出现=True。
- **模型原始输出**：calls[20].response_text；最终原样在 calls[34].response_text.uncertainties（其中 verify round=2）。
- **最终候选（同锚点）**：`['A4@0+1/2']`；**真值（同锚点）**：`['G3@0+3']`；候选额外项：`[]`。
- **严格对照结果**：[{'truth': 'G3@0+3', 'candidate': 'A4@0+1/2', 'diff': ['pitch', 'spelling', 'duration', 'chord_group'], 'status': 'wrong'}]。
- **归类**：`MODEL_MISREAD` — 模型读错（该锚点有错音/漏音/多音）；不确定只是把该错误暴露出来。
- **根因说明**：模型读错；复核提示带入 verify_1 同条不确定，模型在 verify_2 再次保留；校验器把任一 UNCERTAIN 一律设为 blocking。
- **程序输入/中间值**：最终稿 `uncertainties[31]` 原样进入 `final-draft.json`；calls[28].request_user 的“尚未解决的不确定”下已有同 measure/voice/onset 条目；复核提示的“尚未解决的不确定”与候选 JSON 同时提供；`ScoreValidator.validate` 把此条直接变成 `UNCERTAIN blocking=true`。

