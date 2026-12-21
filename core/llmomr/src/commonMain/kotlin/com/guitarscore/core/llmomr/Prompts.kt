package com.guitarscore.core.llmomr

object Prompts {
    const val TRANSCRIBE_SYSTEM = """你是古典吉他五线谱的忠实记谱器，不是作曲者。你只能依据本轮提供的谱面图片逐事件转录，不得使用作品记忆、联网或猜测补全。读不清必须写入 uncertainties，不得把猜测标成确定。只输出一个合法 JSON 对象，不要 Markdown 代码围栏或解释。"""

    const val REVIEW_SYSTEM = """你是独立、苛刻的古典吉他五线谱审校者。不要相信待审 JSON 的任何事件；必须对照本轮谱面图片逐小节、逐声部、逐符头、逐符梁、逐附点/临时记号/连线复核。只可依据图上证据改稿；无法确认就保留并写入 uncertainties。只输出一个合法 JSON 对象，不要 Markdown 代码围栏或解释。"""

    private const val SCHEMA = """输出 JSON 结构固定为：
{
  "start_attributes": {"key_fifths": 整数, "time":{"beats":整数,"beat_type":整数}, "clef":{"sign":"G","line":2,"octave_change":-1}},  // 仅当本行给出起始属性时必填
  "measures": [
    {
      "number": 印刷小节号,
      "bbox": [x0,y0,x1,y1],  // 该小节在“整行全宽图”上的归一化坐标 0..1，用于程序定位裁图
      "attributes": 与 start_attributes 同结构,  // 仅当本小节实际印出换拍/调/谱号时填写完整有效值
      "events": [
        {
          "voice": "1", "staff": 1,
          "onset": "0",             // 以四分音符=1，精确分数或整数
          "duration": "1",          // 以四分音符=1，精确分数或整数；三十二分=1/8
          "rest": false,
          "step": "A", "alter": 0, "octave": 5,   // 记谱音高；不要自行降八度；rest=true 时省略
          "grace": false,           // 仅倚音
          "notehead": "normal",     // 普通省略；菱形写 diamond；其它确定形态照写
          "tie_start": false, "tie_stop": false,
          "slur_start": 1, "slur_stop": 1,  // 无则省略
          "tuplet": {"actual":3,"normal":2}, // 仅连音；无则省略
          "tremolo": {"strokes":2,"type":"single"} // 仅真正印有震音记号；无则省略
        }
      ]
    }
  ],
  "uncertainties": [{"measure":26,"voice":"1","onset":"1/8","detail":"具体看不清的地方"}],
  "changes": [{"measure":26,"location":"v1 onset=1/8","before":"原候选值","after":"改正值","evidence":"图上依据（符头线间/符梁/附点等）","crop_id":"..."}]
}"""

    private const val RULES = """固定记谱口径：
1. divisions 等价于四分音符=1。onset 从每小节第 0 拍开始；附点、三连音等用精确分数。时值与 onset 必须来自实际可见的符头/符梁/附点/tuplet，不是演奏时值或作品惯用音型。
2. **照印刷谱实际写出**：每个可见符头逐个写。写出的快速重复音不得简化成“八分/十六分+震音”；真正印成震音的缩写才可写一个主音并附 tremolo。震音 strokes=符梁/斜线划数；未确认省略。
3. 声部按符干方向和符梁判断：符干向上通常 voice 1，向下可为 voice 2/3。同一音高/同一符头若双符干、共用符头分属两声部，应在两个声部分别写出该事件以保持各声部时值完整；和弦的多个音则用相同 voice、相同 onset 的多条事件表示，不要漏成员，也不要重复相加时值。
4. 每小节每个 voice 必须有正确总时值（从上次起音到最后结束=拍号长度）；不写多余休止补洞，候选的声部末尾短于/超出小节都必须改。
5. step 只能是 A–G；alter 是相对自然音的半音整数，调号带来的升号写 alter=1，临时升/还原/降号按实际音高写；octave 是五线谱记谱八度（高音谱号下移八度只是谱号属性，不在 pitch 里降八度）。
6. 任何不清/两可/被遮挡都必须列入 uncertainties（带小节、声部、onset、原因）；仍给出最可能读法，但绝不能隐去不确定。无不确定则 uncertainties 为空数组。"""

    fun transcribe(
        chunkLabel: String,
        startMeasure: Int,
        inherited: DraftAttributes?,
        imageNote: String,
    ): String {
        val attrText = if (inherited == null) {
            "本行是第一段，图上有印刷的起始调号/拍号/谱号；请据图在 start_attributes 写出。"
        } else {
            "上一段传来的有效属性为 ${Json.stringify(inherited.toJson())}；本段开头若未重印则继承它，若图上换拍/换调/换谱号必须填写 start_attributes 或对应 measure.attributes。"
        }
        return """$SCHEMA

$RULES

本次转录：$chunkLabel。从印刷小节号 m$startMeasure 开始，按本行从左到右转录本行全部小节，不要写其它行。
$attrText
图片：$imageNote
只输出 JSON 对象。必须给每个小节近似 bbox（相对整行全宽图），以便程序把复核问题裁回原图。"""
    }

    fun calibrate(
        chunkLabel: String,
        inherited: DraftAttributes?,
        candidateJson: String,
        diffs: List<DraftDiff>,
        validation: ValidationReport,
        uncertainties: List<DraftUncertainty>,
        crops: String,
    ): String {
        val diffText = if (diffs.isEmpty()) "（无程序差异）" else diffs.joinToString("\n") {
            "- m${it.measure} ${it.kind}: 初识=[${it.before}] 盲读=[${it.after}]"
        }
        val issueText = validation.issues.joinToString("\n").ifBlank { "（无）" }
        val uText = uncertainties.joinToString("\n") { "- ${it.key()}" }.ifBlank { "（无）" }
        return """$SCHEMA

$RULES

本次不是重新整行初识，而是只裁决下面这些差异/红点/不确定。待审候选相关小节：
$candidateJson

程序差异：
$diffText

程序硬校验红点：
$issueText

两轮不确定：
$uText

可用原图：$crops。请只输出被裁决/修正的小节（完整 events），其余小节不要返回。每条改动必须在 changes 写原值、改成什么和图上依据；无法从图确认的写 uncertainties，不得硬改。attributes 若上一段已知无需重复 start_attributes。只输出 JSON 对象。"""
    }

    fun audit(
        chunkLabel: String,
        candidateJson: String,
        validation: ValidationReport,
        uncertainties: List<DraftUncertainty>,
        crops: String,
    ): String {
        return """$SCHEMA

$RULES

本次是独立终审/复核：$chunkLabel。请把待审候选当作可能错漏的草稿，从图片重新逐小节核对并修正：
$candidateJson

程序硬校验红点：
${validation.issues.joinToString("\n").ifBlank { "（无）" }}

尚未解决的不确定：
${uncertainties.joinToString("\n") { "- ${it.key()}" }.ifBlank { "（无）" }}

可用原图：$crops。请返回本行全部小节的最终 measures（即使照原样也完整返回），每个改动写 changes（原值、改成、图上依据、crop_id）；任何仍不能确认的写 uncertainties。不得仅回复“通过”。只输出 JSON 对象。"""
    }
}
