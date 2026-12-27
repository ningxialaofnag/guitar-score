package com.guitarscore.core.fingering

/**
 * `rules/` 里指法软代价规则（YAML）的加载器。
 *
 * ## 契约 H1：配置坏了不许崩
 *
 * [loadYaml] **永不抛异常**。文件缺失（调用方传空串）、YAML 语法错、缺字段、多字段、
 * 负数、权重和不为 1.0、版本不满足……一律回退 [SoftCostRules.builtInDefault]，并在
 * 返回值的 [SoftCostRules.isFallback] / [SoftCostRules.fallbackReason] 里说明原因。
 * 应用必须能带着坏配置启动。
 *
 * [parseYaml] 是严格版本，供测试/校验工具使用；它会把错误抛成
 * [SoftCostRulesException]。
 *
 * ## 为什么解码是「严格键集」
 *
 * 规则文件是契约数据。拼错一个 key（例如 `timbre_penality`）如果被静默忽略，代价会
 * 悄悄退回默认值，评审和用户都看不出来。所以本解码器对每一层都检查：
 * - 必填字段缺失 → 错；
 * - 出现未知字段 → 错；
 * - 数字不是有限数 / 超范围 → 错；
 * - 标准指型签名重复 → 错。
 *
 * 严格拒绝 + 回退默认，比「部分生效」诚实。
 *
 * ## 与 JSON Schema 的关系
 *
 * `rules/v1.0.0/fingering-weights.schema.json` 是本文件的**契约**。KMP 下没有可靠的
 * JSON-Schema 校验库（引第三方还要过许可证/klib 两道关），所以本加载器用等价的严格
 * 检查实现：每层字段集、类型、范围、交叉约束（如 known <= unknown、权重和为 1.0）。
 * 改 schema 时必须同步改这里，否则「schema 说合法、加载器却回退」会让人怀疑配置坏了。
 *
 * ## 平台无关
 *
 * 本文件不读文件系统；平台侧读成字符串后调用 [loadYaml]（契约 `KnowledgeBase` 的
 * 「配置加载在平台侧完成后注入」同思路）。
 */
object SoftCostRulesLoader {

    /** 当前引擎版本；规则里的 `min_engine_version` 高于它时整表回退。 */
    const val DEFAULT_ENGINE_VERSION: String = SoftCostRules.CURRENT_VERSION

    /**
     * 宽松加载：任何失败都回退内置默认，不抛异常。
     *
     * @param text YAML 文本；空串/半份配置/坏配置都安全。
     * @param engineVersion 当前引擎版本，默认 [DEFAULT_ENGINE_VERSION]。
     */
    fun loadYaml(
        text: String,
        engineVersion: String = DEFAULT_ENGINE_VERSION,
    ): SoftCostRules {
        val parsed = try {
            parseYaml(text)
        } catch (e: Exception) {
            return SoftCostRules.builtInDefault().asFallback(
                "软代价规则解析失败，已回退内置默认：" +
                    (e.message ?: e::class.simpleName ?: "未知错误"),
            )
        }
        if (!isEngineVersionSatisfied(parsed.minEngineVersion, engineVersion)) {
            return SoftCostRules.builtInDefault().asFallback(
                "规则要求 min_engine_version=${parsed.minEngineVersion}，" +
                    "当前引擎 $engineVersion 不满足，已回退内置默认",
            )
        }
        return parsed
    }

    /**
     * 严格解析：语法/取值不合法直接抛 [SoftCostRulesException]。
     *
     * @throws SoftCostRulesException 任何语法或取值问题。
     */
    fun parseYaml(text: String): SoftCostRules {
        val root = try {
            YamlSubsetParser.parse(text)
        } catch (e: YamlSubsetException) {
            throw SoftCostRulesException("YAML 语法错误：${e.message}", e)
        }
        return try {
            decode(root)
        } catch (e: SoftCostRulesException) {
            throw e
        } catch (e: IllegalArgumentException) {
            throw SoftCostRulesException("规则取值非法：${e.message}", e)
        }
    }

    // ── 顶层解码 ──────────────────────────────────────────────────────────

    private val TOP_LEVEL_KEYS = setOf(
        "version",
        "min_engine_version",
        "weights",
        "shift",
        "stretch",
        "open_string",
        "common_pattern",
        "retention",
        "voice_leading",
        "patterns",
    )

    private fun decode(root: YamlNode): SoftCostRules {
        val mapping = root.asMapping("根")
        mapping.checkAllowedKeys(TOP_LEVEL_KEYS, "根")

        val version = mapping.requiredNode("version", "根").asSemver("version")
        val minEngineVersion =
            mapping.requiredNode("min_engine_version", "根").asSemver("min_engine_version")

        val weights = decodeWeights(mapping.requiredNode("weights", "根"))
        val shift = decodeShift(mapping.requiredNode("shift", "根"))
        val stretch = decodeStretch(mapping.requiredNode("stretch", "根"))
        val openString = decodeOpenString(mapping.requiredNode("open_string", "根"))
        val commonPattern =
            decodeCommonPattern(mapping.requiredNode("common_pattern", "根"))
        val retention = decodeRetention(mapping.requiredNode("retention", "根"))
        val voiceLeading = decodeVoiceLeading(mapping.requiredNode("voice_leading", "根"))
        val patterns = decodePatterns(mapping.requiredNode("patterns", "根"))

        return SoftCostRules(
            version = version,
            minEngineVersion = minEngineVersion,
            weights = weights,
            shift = shift,
            stretch = stretch,
            openString = openString,
            commonPattern = commonPattern,
            retention = retention,
            voiceLeading = voiceLeading,
            patterns = patterns,
        )
    }

    private fun decodeWeights(node: YamlNode): FingeringCostWeights {
        val mapping = node.asMapping("weights")
        mapping.checkAllowedKeys(FingeringCostWeights.WIRE_KEYS.toSet(), "weights")
        return FingeringCostWeights(
            shift = mapping.requiredNode("shift", "weights").asDouble("weights.shift"),
            stretch = mapping.requiredNode("stretch", "weights").asDouble("weights.stretch"),
            openString = mapping.requiredNode("open_string", "weights")
                .asDouble("weights.open_string"),
            voiceLeading = mapping.requiredNode("voice_leading", "weights")
                .asDouble("weights.voice_leading"),
            commonPattern = mapping.requiredNode("common_pattern", "weights")
                .asDouble("weights.common_pattern"),
            retention = mapping.requiredNode("retention", "weights")
                .asDouble("weights.retention"),
            righthand = mapping.requiredNode("righthand", "weights")
                .asDouble("weights.righthand"),
        )
    }

    private fun decodeShift(node: YamlNode): ShiftCostParameters {
        val mapping = node.asMapping("shift")
        mapping.checkAllowedKeys(
            setOf(
                "free_ratio",
                "ratio_exponent",
                "ratio_scale",
                "large_jump_extra",
                "base_position_cost",
            ),
            "shift",
        )
        // T-0202 返工新增的基础换把位成本。v1.0.0 期间**可选**：缺省继承引擎内置值，
        // 让返工前写好的规则文件继续可解析；rules/ 落盘这一行后即显式化，下一版转必填。
        val basePositionCost = mapping.optionalDouble("base_position_cost", "shift")
            ?: SoftCostRules.builtInDefault().shift.basePositionCost
        return ShiftCostParameters(
            freeRatio = mapping.requiredNode("free_ratio", "shift")
                .asDouble("shift.free_ratio"),
            ratioExponent = mapping.requiredNode("ratio_exponent", "shift")
                .asDouble("shift.ratio_exponent"),
            ratioScale = mapping.requiredNode("ratio_scale", "shift")
                .asDouble("shift.ratio_scale"),
            largeJumpExtra = mapping.requiredNode("large_jump_extra", "shift")
                .asDouble("shift.large_jump_extra"),
            basePositionCost = basePositionCost,
        )
    }

    private fun decodeStretch(node: YamlNode): StretchCostParameters {
        val mapping = node.asMapping("stretch")
        mapping.checkAllowedKeys(setOf("scale"), "stretch")
        return StretchCostParameters(
            scale = mapping.requiredNode("scale", "stretch").asDouble("stretch.scale"),
        )
    }

    private fun decodeOpenString(node: YamlNode): OpenStringCostParameters {
        val mapping = node.asMapping("open_string")
        mapping.checkAllowedKeys(
            setOf(
                "timbre_penalty",
                "control_penalty",
                "melody_extra",
                "sustained_extra",
                "bass_relief",
                "treble_extra",
                "treble_max_string",
                "stopped_opportunity",
                "melody_stop_justification",
                "string_reuse_damping",
                "same_string_high_neighbor_bonus",
                "adjacent_string_penalty",
                "consecutive_open_penalty",
                "high_position_fret",
            ),
            "open_string",
        )
        val defaults = SoftCostRules.builtInDefault().openString
        // 路线 §6.4 的空弦语境四键在 v1.0.0 期间**可选**：旧规则文件缺省时继承内置默认，
        // 存在但非法仍然报错（可选不等于可以拼错）。与 shift.base_position_cost 同口径。
        return OpenStringCostParameters(
            timbrePenalty = mapping.requiredNode("timbre_penalty", "open_string")
                .asDouble("open_string.timbre_penalty"),
            controlPenalty = mapping.requiredNode("control_penalty", "open_string")
                .asDouble("open_string.control_penalty"),
            melodyExtra = mapping.requiredNode("melody_extra", "open_string")
                .asDouble("open_string.melody_extra"),
            sustainedExtra = mapping.requiredNode("sustained_extra", "open_string")
                .asDouble("open_string.sustained_extra"),
            bassRelief = mapping.requiredNode("bass_relief", "open_string")
                .asDouble("open_string.bass_relief"),
            trebleExtra = mapping.requiredNode("treble_extra", "open_string")
                .asDouble("open_string.treble_extra"),
            trebleMaxString = mapping.requiredNode("treble_max_string", "open_string")
                .asInt("open_string.treble_max_string"),
            stoppedOpportunity = mapping.requiredNode("stopped_opportunity", "open_string")
                .asDouble("open_string.stopped_opportunity"),
            melodyStopJustification =
            mapping.requiredNode("melody_stop_justification", "open_string")
                .asDouble("open_string.melody_stop_justification"),
            stringReuseDamping = mapping.requiredNode("string_reuse_damping", "open_string")
                .asDouble("open_string.string_reuse_damping"),
            sameStringHighNeighborBonus =
                mapping.optionalDouble("same_string_high_neighbor_bonus", "open_string")
                    ?: defaults.sameStringHighNeighborBonus,
            adjacentStringPenalty =
                mapping.optionalDouble("adjacent_string_penalty", "open_string")
                    ?: defaults.adjacentStringPenalty,
            consecutiveOpenPenalty =
                mapping.optionalDouble("consecutive_open_penalty", "open_string")
                    ?: defaults.consecutiveOpenPenalty,
            highPositionFret =
                mapping.optionalInt("high_position_fret", "open_string")
                    ?: defaults.highPositionFret,
        )
    }

    private fun decodeCommonPattern(node: YamlNode): CommonPatternCostParameters {
        val mapping = node.asMapping("common_pattern")
        mapping.checkAllowedKeys(
            setOf("barre_scale", "known_pattern_cost", "unknown_pattern_cost"),
            "common_pattern",
        )
        return CommonPatternCostParameters(
            barreScale = mapping.requiredNode("barre_scale", "common_pattern")
                .asDouble("common_pattern.barre_scale"),
            knownPatternCost = mapping.requiredNode("known_pattern_cost", "common_pattern")
                .asDouble("common_pattern.known_pattern_cost"),
            unknownPatternCost = mapping.requiredNode("unknown_pattern_cost", "common_pattern")
                .asDouble("common_pattern.unknown_pattern_cost"),
        )
    }

    private fun decodeRetention(node: YamlNode): RetentionCostParameters {
        val mapping = node.asMapping("retention")
        mapping.checkAllowedKeys(
            setOf("per_release", "per_move", "per_fret_move", "per_string_move", "per_new_press"),
            "retention",
        )
        return RetentionCostParameters(
            perRelease = mapping.requiredNode("per_release", "retention")
                .asDouble("retention.per_release"),
            perMove = mapping.requiredNode("per_move", "retention")
                .asDouble("retention.per_move"),
            perFretMove = mapping.requiredNode("per_fret_move", "retention")
                .asDouble("retention.per_fret_move"),
            perStringMove = mapping.requiredNode("per_string_move", "retention")
                .asDouble("retention.per_string_move"),
            perNewPress = mapping.requiredNode("per_new_press", "retention")
                .asDouble("retention.per_new_press"),
        )
    }

    private fun decodeVoiceLeading(node: YamlNode): VoiceLeadingCostParameters {
        val mapping = node.asMapping("voice_leading")
        mapping.checkAllowedKeys(
            setOf(
                "per_string_change",
                "per_position_change",
                "melody_factor",
                "bass_factor",
                "inner_factor",
                "unknown_factor",
            ),
            "voice_leading",
        )
        return VoiceLeadingCostParameters(
            perStringChange = mapping.requiredNode("per_string_change", "voice_leading")
                .asDouble("voice_leading.per_string_change"),
            perPositionChange = mapping.requiredNode("per_position_change", "voice_leading")
                .asDouble("voice_leading.per_position_change"),
            melodyFactor = mapping.requiredNode("melody_factor", "voice_leading")
                .asDouble("voice_leading.melody_factor"),
            bassFactor = mapping.requiredNode("bass_factor", "voice_leading")
                .asDouble("voice_leading.bass_factor"),
            innerFactor = mapping.requiredNode("inner_factor", "voice_leading")
                .asDouble("voice_leading.inner_factor"),
            unknownFactor = mapping.requiredNode("unknown_factor", "voice_leading")
                .asDouble("voice_leading.unknown_factor"),
        )
    }

    private fun decodePatterns(node: YamlNode): List<FingeringPattern> {
        val sequence = node.asSequence("patterns")
        if (sequence.items.isEmpty()) {
            throw SoftCostRulesException("patterns 至少要登记一个标准指型")
        }
        return sequence.items.mapIndexed { index, item ->
            val path = "patterns[$index]"
            val mapping = item.asMapping(path)
            mapping.checkAllowedKeys(setOf("name", "stops", "open_strings"), path)
            val name = mapping.requiredNode("name", path).asText("$path.name")
            val stops = mapping.requiredNode("stops", path).asSequence("$path.stops")
                .items.mapIndexed { stopIndex, stopNode ->
                    val stopPath = "$path.stops[$stopIndex]"
                    val stopMapping = stopNode.asMapping(stopPath)
                    stopMapping.checkAllowedKeys(setOf("string", "fret"), stopPath)
                    PatternStop(
                        stringNumber = stopMapping.requiredNode("string", stopPath)
                            .asInt("$stopPath.string"),
                        fret = stopMapping.requiredNode("fret", stopPath)
                            .asInt("$stopPath.fret"),
                    )
                }
            val openStrings = mapping.requiredNode("open_strings", path)
                .asSequence("$path.open_strings")
                .items.mapIndexed { openIndex, openNode ->
                    openNode.asInt("$path.open_strings[$openIndex]")
                }
            FingeringPattern(name = name, stops = stops, openStrings = openStrings)
        }
    }

    // ── YAML 节点类型读取 ─────────────────────────────────────────────────

    private fun YamlNode.asMapping(path: String): YamlNode.Mapping = when (this) {
        is YamlNode.Mapping -> this
        else -> throw SoftCostRulesException("$path 应该是映射（key: value），实际第 $line 行不是")
    }

    private fun YamlNode.asSequence(path: String): YamlNode.Sequence = when (this) {
        is YamlNode.Sequence -> this
        else -> throw SoftCostRulesException("$path 应该是序列（- item），实际第 $line 行不是")
    }

    private fun YamlNode.asText(path: String): String = when (this) {
        is YamlNode.Scalar -> text
            ?: throw SoftCostRulesException("$path（第 $line 行）缺少值")
        else -> throw SoftCostRulesException("$path（第 $line 行）应该是标量")
    }

    private fun YamlNode.asDouble(path: String): Double {
        val raw = asText(path)
        val value = raw.toDoubleOrNull()
            ?: throw SoftCostRulesException("$path（第 $line 行）不是数字：$raw")
        if (!value.isFinite()) {
            throw SoftCostRulesException("$path（第 $line 行）必须是有限数：$raw")
        }
        return value
    }

    private fun YamlNode.asInt(path: String): Int {
        val raw = asText(path)
        return raw.toIntOrNull()
            ?: throw SoftCostRulesException("$path（第 $line 行）不是整数：$raw")
    }

    private fun YamlNode.asSemver(path: String): String {
        val raw = asText(path)
        if (parseSemver(raw) == null) {
            throw SoftCostRulesException("$path（第 $line 行）必须是 x.y.z 数字版本：$raw")
        }
        return raw
    }

    private fun YamlNode.Mapping.requiredNode(key: String, path: String): YamlNode =
        entries.firstOrNull { it.key == key }?.value
            ?: throw SoftCostRulesException("$path 缺少必填字段「$key」")

    /** 可选数值键：不存在返回 null；存在但非法仍然报错（不静默吞掉拼错的值）。 */
    private fun YamlNode.Mapping.optionalDouble(key: String, path: String): Double? =
        entries.firstOrNull { it.key == key }?.value?.asDouble("$path.$key")

    /** 可选整数键：不存在返回 null；存在但非法仍然报错。 */
    private fun YamlNode.Mapping.optionalInt(key: String, path: String): Int? =
        entries.firstOrNull { it.key == key }?.value?.asInt("$path.$key")

    private fun YamlNode.Mapping.checkAllowedKeys(allowed: Set<String>, path: String) {
        val unknown = entries.map { it.key }.filterNot { it in allowed }
        if (unknown.isNotEmpty()) {
            throw SoftCostRulesException(
                "$path 出现未知字段 $unknown；允许的字段是 $allowed。" +
                    "拼写错误会让配置静默失效，因此这里直接拒绝。",
            )
        }
    }

    // ── 版本 ──────────────────────────────────────────────────────────────

    /**
     * `minimum <= engine` 吗？只比较数字段，缺的段按 0 补（`1.0` == `1.0.0`）。
     *
     * 非法版本（含字母/空段）返回 false，让调用方回退而不是猜。
     */
    internal fun isEngineVersionSatisfied(minimum: String, engine: String): Boolean {
        val min = parseSemver(minimum) ?: return false
        val actual = parseSemver(engine) ?: return false
        val count = maxOf(min.size, actual.size)
        for (i in 0 until count) {
            val a = actual.getOrElse(i) { 0 }
            val b = min.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        return true
    }

    private fun parseSemver(text: String): List<Int>? {
        val parts = text.split('.')
        if (parts.isEmpty() || parts.any { it.isEmpty() }) return null
        val result = ArrayList<Int>(parts.size)
        for (part in parts) {
            val value = part.toIntOrNull() ?: return null
            if (value < 0) return null
            result += value
        }
        return result
    }
}
