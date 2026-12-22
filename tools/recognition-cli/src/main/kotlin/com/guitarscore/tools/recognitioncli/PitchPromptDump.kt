package com.guitarscore.tools.recognitioncli

import com.guitarscore.core.recognition.ModelProfile
import com.guitarscore.core.recognition.SystemRecognitionRequest
import com.guitarscore.core.recognition.agent.ProgramRecognitionTools
import com.guitarscore.core.recognition.contracts.BBox
import com.guitarscore.core.recognition.contracts.Clef
import com.guitarscore.core.recognition.contracts.KeySignature
import com.guitarscore.core.recognition.contracts.LineAttributes
import com.guitarscore.core.recognition.contracts.ManifestSystem
import com.guitarscore.core.recognition.contracts.PageManifest
import com.guitarscore.core.recognition.contracts.PageQuality
import com.guitarscore.core.recognition.contracts.SourceInfo
import com.guitarscore.core.recognition.contracts.TimeSignature
import com.guitarscore.core.recognition.contracts.Transform
import com.guitarscore.core.recognition.identify.PitchLinePromptFactory
import com.guitarscore.core.recognition.preprocess.GrayPage

private fun promptUsage(): String =
    "recognition-cli pitch-prompt --system-id p000-s01 --crop-sha256 <64hex> --width <px> --height <px>\n" +
        "  [--inherited-clef G,2,0] [--inherited-fifths -1] [--inherited-mode minor] [--beats 3] [--beat-type 4]\n" +
        "  只输出实际发送给模型的 system/user 文本与版本，不含图像与凭据；用于回放实验核对提示词。"

/** 仅输出正式 `PitchLinePromptFactory` 的当前文本，保证外部实验脚本与 KMP 代码使用的是同一份提示词。 */
internal fun runPitchPromptDump(args: Array<String>) {
    var sid: String? = null
    var sha: String? = null
    var width = 0
    var height = 0
    var clef: Clef? = null
    var fifths: Int? = null
    var mode: String? = null
    var beats: Int? = null
    var beatType: Int? = null
    var i = 0
    while (i < args.size) {
        when (val a = args[i]) {
            "--system-id" -> sid = args.getOrNull(++i) ?: error("缺少 --system-id")
            "--crop-sha256" -> sha = args.getOrNull(++i) ?: error("缺少 --crop-sha256")
            "--width" -> width = args.getOrNull(++i)?.toIntOrNull() ?: error("--width 必须是整数")
            "--height" -> height = args.getOrNull(++i)?.toIntOrNull() ?: error("--height 必须是整数")
            "--inherited-clef" -> {
                val v = (args.getOrNull(++i) ?: error("缺少 --inherited-clef")).split(",")
                require(v.size == 3) { "--inherited-clef 形如 G,2,-1" }
                clef = Clef(v[0], v[1].toInt(), v[2].toInt())
            }
            "--inherited-fifths" -> fifths = args.getOrNull(++i)?.toIntOrNull() ?: error("--inherited-fifths 必须是整数")
            "--inherited-mode" -> mode = args.getOrNull(++i) ?: error("缺少 --inherited-mode")
            "--beats" -> beats = args.getOrNull(++i)?.toIntOrNull() ?: error("--beats 必须是整数")
            "--beat-type" -> beatType = args.getOrNull(++i)?.toIntOrNull() ?: error("--beat-type 必须是整数")
            "--help", "-h" -> { println(promptUsage()); kotlin.system.exitProcess(0) }
            else -> error("未知参数 $a\n${promptUsage()}")
        }
        i++
    }
    val systemId = sid ?: error("缺少 --system-id")
    val cropSha = sha ?: error("缺少 --crop-sha256")
    require(Regex("^p[0-9]{3}-s[0-9]{2}$").matches(systemId)) { "非法 --system-id" }
    require(Regex("^[0-9a-f]{64}$").matches(cropSha)) { "非法 --crop-sha256" }
    require(width > 0 && height > 0) { "--width/--height 必须为正" }
    val inheritedList = listOf(clef, fifths, mode, beats, beatType)
    require(inheritedList.all { it == null } || inheritedList.all { it != null }) {
        "继承属性要么全部给出（clef/fifths/mode/beats/beat-type），要么全部省略"
    }
    val inherited = if (clef == null) null else LineAttributes(
        clef!!, KeySignature(fifths!!, mode), TimeSignature(beats!!, beatType!!),
    )
    val manifest = PageManifest(
        pageIndex = 0, pageId = systemId.substringBefore("-"), preprocessVersion = "diagnostic", renderDpi = 600.0,
        source = SourceInfo("0".repeat(64), width, height, 600.0), systems = emptyList(), noStaff = false,
        quality = PageQuality("pass", emptyList()), warnings = emptyList(), stageVersions = emptyList(),
    )
    val system = ManifestSystem(
        systemId = systemId, order = 1, bboxInPage = BBox(0.0, 0.0, width.toDouble(), height.toDouble()),
        cropRef = "diagnostic.png", cropSha256 = cropSha, cropSizePx = listOf(width, height),
        transform = Transform(0.0, 0.0, 1.0, 1.0, 0.0), lineSpacingPx = 30.0,
    )
    val request = SystemRecognitionRequest(
        manifest = manifest, system = system, crop = GrayPage(width, height, ByteArray(width * height)),
        inherited = inherited, model = ModelProfile("diagnostic", null, "diagnostic", "diagnostic", "off", "diagnostic"),
    )
    val prompt = PitchLinePromptFactory().create(request)
    val toolSpecs = ProgramRecognitionTools(request.crop, inherited).specs
    val tools = toolSpecs.joinToString(",", "[", "]") { t ->
        "{\"name\":${q(t.name)},\"description\":${q(t.description)},\"input_schema\":${t.parametersJsonSchema}}"
    }
    println(
        "{\"version\":${q(prompt.version)},\"system_text\":${q(prompt.systemText)},\"user_text\":${q(prompt.userText)}," +
            "\"digest\":${q(prompt.digest())},\"tools\":$tools}",
    )
}

private fun q(s: String): String = buildString {
    append('"')
    for (c in s) when (c) {
        '"' -> append("\\\"")
        '\\' -> append("\\\\")
        '\n' -> append("\\n")
        '\r' -> append("\\r")
        '\t' -> append("\\t")
        else -> if (c.code < 0x20) append("\\u").append(c.code.toString(16).padStart(4, '0')) else append(c)
    }
    append('"')
}
