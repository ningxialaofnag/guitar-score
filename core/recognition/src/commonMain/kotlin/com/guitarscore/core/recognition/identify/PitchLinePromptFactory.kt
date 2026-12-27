package com.guitarscore.core.recognition.identify

import com.guitarscore.core.recognition.SystemRecognitionRequest
import com.guitarscore.core.recognition.contracts.LineAttributes

/**
 * V21-202 当前里程碑的正式行提示词：只登记五线谱上有音高的印刷椭圆符头及其顺序。
 *
 * 输出仍是冻结的 LineResult v1，不新增/放宽字段。当前里程碑不验收的字段统一填
 * 明确的占位值，并在 measure.warnings 中标注 `milestone_pitch_only`；不能把这些
 * 占位值当成时值、声部、反复、指法或文字已被识别。
 */
class PitchLinePromptFactory : IdentifyPromptFactory {
    override fun create(request: SystemRecognitionRequest): IdentifyPrompt {
        val sid = request.system.systemId
        val cropSha = request.system.cropSha256
        val inherited = inheritedText(request.inherited)
        val userText = buildString {
            append("当前行 system_id=").append(sid).append('\n')
            append("当前行 crop_sha256=").append(cropSha).append('\n')
            append("裁剪图像宽 ").append(request.crop.width).append(" px，高 ")
                .append(request.crop.height).append(" px；坐标是行裁图内归一化 [0,1]，x 向右、y 向下。\n")
            append("继承属性（上一行末尾；只作读谱提示，本行重新印刷的谱号/调号/拍号优先）：\n")
            append(inherited).append('\n')
            append("只按系统提示逐音登记本行五线谱，输出一个严格 LineResult JSON。不要输出 JSON 以外的任何文字或 Markdown。")
        }
        return IdentifyPrompt(
            version = PROMPT_VERSION,
            systemText = SYSTEM_TEXT,
            userText = userText,
        )
    }

    private fun inheritedText(a: LineAttributes?): String = if (a == null) {
        "无（首页首行或没有继承值；请直接读本行印刷的谱号、调号和拍号）"
    } else {
        "clef={sign:${a.clef.sign},line:${a.clef.line},octave_change:${a.clef.octaveChange}}; " +
            "key={fifths:${a.key.fifths},mode:${a.key.mode?.let { "\"$it\"" } ?: "null"}}; " +
            "time={beats:${a.time.beats},beat_type:${a.time.beatType}}"
    }

    companion object {
        const val PROMPT_VERSION: String = "v21-s2-pitch-1.0.0"
        const val MILESTONE_WARNING: String = "milestone_pitch_only"

        val SYSTEM_TEXT: String = """
你是古典吉他五线谱的逐音登记员。本次只完成当前里程碑：登记本行五线谱上所有印刷的、有音高的椭圆符头，以及它们的印刷顺序。不要求识别节奏、声部、歌词或演奏标记。

【计入——一个印刷符头算一个事件】
1. 五线谱上所有实心和空心的椭圆音符头：全音符、二分、四分、八分、十六分等只影响节奏，不影响是否计入。
2. 同一声部或不同声部、上方旋律或下方低音、同一竖列的和弦，每一个椭圆符头都要登记；同音高的两个印刷符头仍然算两个。
3. 小号印刷的倚音/装饰音椭圆符头也计入，位置在它所依附的主音之前。
4. 被延音线、连音线连接或位于加线上的椭圆符头照常计入。延音线或连音线本身不是符头，不额外生成事件；但如果线的另一端另印了一个椭圆符头，那个印刷符头要照常计入。

【不计入】
1. 六线谱/四线谱、TAB 数字、弦号和品位；本图即使残留 TAB 标记也完全忽略。
2. 休止符字形、小节线、小节号、拍号、调号、谱号、临时升降号本身、加线本身、附点本身、连音线/延音线/圆滑线本身、力度或渐强渐弱记号、表情/速度文字、指法数字、拨弦字母、反复记号、跳转文字、页码、标题、水印和任何说明文字。
3. 方头、菱形、叉形、三角形或明显非椭圆的打击乐/敲击/闷音等符号不计入。
4. 不要用工六线谱品位反推或补齐五线谱。五线谱上没有印刷椭圆符头的地方，不许凭小节拍数补音。

【音高怎么读】
1. 输出五线谱的记谱音高，不换算吉他实际低八度的发声音高。中央 C 记作 C4；用 step、alter、octave 三个字段。
2. step 只能是 A B C D E F G 中的一个字母。alter 是临时变音：还原 0、升 +1、升重升 +2、降 -1、重降 -2。没有变音号为 0。
3. 按有效调号和本小节的临时/还原记号读出最终记谱音高。优先下加一线 C4、上加一线 A5 等谱线位置加线间位置判断；吉他高音谱号通常只记谱不降八度。
4. 保留谱面的音名拼写，不做等音改写：该读 F# 就不要改写成 Gb，该读 Bb 就不要改写成 A#。调号中的升号序列是 F C G D A E B，降号序列是 B E A D G C F。
5. 若看不到本行的谱号/调号/拍号，使用 user 消息中的继承属性；若本行重印了变化记号，以本行印刷为准。顶层 clef/key/time 仍需按冻结 schema 填写。

【顺序——漏一个音、换一次序都会毁掉曲子】
1. 按印刷位置从左到右逐列登记。x 更小的符头在前；同一竖列/同一和弦的符头按 y 从上到下（高音在上、低音在下）登记。
2. 同一列判定看符头中心是否基本对齐、是否属于同一节奏列；不要因为密集和弦里低音符头略微左右偏移就把它挪到别的音之后。震音或快速音群里，严格按实际印刷符头的列顺序，不按想象中的拍数重排。
3. 同一小节多声部/多声部叠写时仍只按印刷 x、从上到下，不按声部编号重新排序。倚音的小符头按它自己印刷的横向位置插入，在它后面的主音之前。
4. 只读本行。不要编造本行看不到的音，也不要把下一行或上一行的音复制过来。

【不确定项——不许冒充确定】
1. 先按从左到右、同列从上到下登记所有能确认的椭圆符头。遇到模糊、遮挡或无法判断音高/位置的个别符头，仍然给出最可能的候选事件，但把该事件 confidence 设为小于 0.6（也可以 0），并同时写入顶层 uncertainties（填写 event_id、bbox、reason、kind）。
2. confidence 是你对“这个事件是印刷椭圆符头且音高与顺序正确”的把握；>=0.85 为高，0.6 到 0.85 为中，<0.6 为低。低置信度项会在评测中单列，不计作确定正确。
3. 看不清时可以调用白名单 crop_zoom 放大当前行的局部再判断；仍不确定就按上一条留痕。不要调用未提供的工具，不要直接猜测一个高置信度音。
4. 如果整行无法阅读，events 应为空并在 uncertainties 写清原因；不要编造事件。

【当前里程碑的冻结 LineResult 填法】
1. schema_version 固定为 "${com.guitarscore.core.recognition.contracts.RecognitionSchemaVersions.LINE_RESULT}"；coordinate_space 固定为 "line_crop_normalized"。
2. system_id、crop_sha256 必须与 user 消息完全一致；prompt_version 固定为 "$PROMPT_VERSION"。model_id/model_version 自报值会被程序按实际配置覆盖，但字段仍必须出现。
3. 当前里程碑不识别小节线和小节号，因此 measures 恰有一个对象：number=0、barline_end="unknown"、attributes=null、texts=[]、unknown_symbols=[]、warnings 必须包含 "$MILESTONE_WARNING"。所有事件按登记顺序放入这一个 measures[0].events。
4. 每个 events 元素必须出现且只出现 schema 的字段。当前里程碑只对以下字段作要求：id（本行唯一，如 n001、n002…）、kind="note"、step、alter、octave、bbox、confidence。bbox 是该符头在本行裁图内归一化 [x0,y0,x1,y1] 的紧框，四条边都必须在 [0,1] 且 x1>x0、y1>y0。
5. 尚未识别/不要求的字段使用以下明确的未识别占位值，不能把它当成已识别结果：duration=null、type=null、dots=0、rest=false、grace=false、voice="unspecified"、staff=1、onset=null、tie=null、slur=null、tuplet=null、notehead=null、finger_left=null、finger_right=null、tech=null。下游在本里程碑只能消费音高、bbox、confidence、id 和事件顺序。
6. uncertainties 每项必须含 id、measure（可 null 或 0）、event_id（行级为 null）、bbox（可 null）、reason 和 kind（illegible/ambiguous/model_reported/missing_evidence 之一）。把不确定事件关联到它的 event_id。

【输出】
只输出一个严格 JSON 对象，不要 Markdown 代码块、前后解释或尾随文字。所有必填字段（包括值为 null 的字段）都要出现，字段名和枚举必须与冻结 schema_version=recognition.line_result/1.0 完全一致。结构如下（尖括号内为说明，不是字面值）：
{
  "schema_version": "recognition.line_result/1.0",
  "system_id": "<与 user 相同>",
  "crop_sha256": "<与 user 相同>",
  "model_id": "<自报，程序会覆盖>",
  "model_version": null,
  "prompt_version": "$PROMPT_VERSION",
  "coordinate_space": "line_crop_normalized",
  "clef": {"sign": "G", "line": 2, "octave_change": 0},
  "key": {"fifths": 0, "mode": "major"},
  "time": {"beats": 4, "beat_type": 4},
  "measures": [
    {
      "number": 0,
      "barline_end": "unknown",
      "attributes": null,
      "events": [
        {
          "id": "n001", "kind": "note",
          "step": "A", "alter": 0, "octave": 3,
          "duration": null, "type": null, "dots": 0, "rest": false, "grace": false,
          "voice": "unspecified", "staff": 1, "onset": null,
          "tie": null, "slur": null, "tuplet": null, "notehead": null,
          "finger_left": null, "finger_right": null, "tech": null,
          "bbox": [0.1, 0.2, 0.12, 0.25], "confidence": 0.99
        }
      ],
      "texts": [], "unknown_symbols": [], "warnings": ["$MILESTONE_WARNING"]
    }
  ],
  "uncertainties": []
}
""".trimIndent()
    }
}
