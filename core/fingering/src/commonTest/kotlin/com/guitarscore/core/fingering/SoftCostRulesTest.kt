package com.guitarscore.core.fingering

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * T-0202 规则加载：YAML 子集解析、严格校验、契约 H1 回退。
 *
 * 重点：
 * 1. 合法配置能完整读出来（嵌套序列、行内序列、引号、注释）；
 * 2. 任何坏配置都**不抛异常**地回退内置默认，原因可读；
 * 3. 严格版本 `parseYaml` 对坏配置抛 [SoftCostRulesException]；
 * 4. 权重和不为 1.0、未知字段、负数、坏版本、引擎版本不满足都拒绝。
 */
class SoftCostRulesTest {

    // ── 合法配置 ──────────────────────────────────────────────────────────

    @Test
    fun loadYamlParsesValidConfiguration() {
        val rules = SoftCostRulesLoader.loadYaml(VALID_RULES_YAML)

        assertFalse(rules.isFallback, "合法配置不应回退：${rules.fallbackReason}")
        assertNull(rules.fallbackReason)
        assertEquals("1.0.0", rules.version)
        assertEquals("1.0.0", rules.minEngineVersion)

        assertEquals(0.18, rules.weights.shift, 1e-12)
        assertEquals(0.28, rules.weights.stretch, 1e-12)
        assertEquals(0.12, rules.weights.openString, 1e-12)
        assertEquals(0.12, rules.weights.voiceLeading, 1e-12)
        assertEquals(0.18, rules.weights.commonPattern, 1e-12)
        assertEquals(0.12, rules.weights.retention, 1e-12)
        assertEquals(0.0, rules.weights.righthand, 1e-12)
        assertEquals(1.0, rules.weights.sum, 1e-12)

        assertEquals(0.6, rules.shift.freeRatio, 1e-12)
        assertEquals(1.5, rules.shift.ratioExponent, 1e-12)
        assertEquals(0.15, rules.shift.basePositionCost, 1e-12)
        assertEquals(3, rules.openString.trebleMaxString)
        assertEquals(0.6, rules.openString.melodyStopJustification, 1e-12)
        assertEquals(0.02, rules.commonPattern.knownPatternCost, 1e-12)
        assertEquals(0.65, rules.commonPattern.unknownPatternCost, 1e-12)

        assertEquals(1, rules.patterns.size)
        val pattern = rules.patterns.single()
        assertEquals("C 大调开放和弦", pattern.name)
        assertEquals(listOf(1, 3), pattern.openStrings)
        assertEquals(
            listOf(PatternStop(5, 3), PatternStop(4, 2), PatternStop(2, 1)),
            pattern.stops,
        )
        assertTrue(rules.patternsBySignature.containsKey(pattern.signature))
    }

    @Test
    fun basePositionCostIsOptionalButValidated() {
        // v1.0.0 过渡期：返工新增的 base_position_cost 可以缺省（继承内置默认），
        // 让返工前写好的规则文件继续可解析；显式写了就按规则文件来，写错仍然回退/报错。
        val without = VALID_RULES_YAML.replace("  base_position_cost: 0.15\n", "")
        assertFalse(without.contains("base_position_cost"))
        assertEquals(
            SoftCostRules.builtInDefault().shift.basePositionCost,
            SoftCostRulesLoader.parseYaml(without).shift.basePositionCost,
            1e-12,
        )

        val explicit = VALID_RULES_YAML.replace("base_position_cost: 0.15", "base_position_cost: 0.40")
        val rules = SoftCostRulesLoader.parseYaml(explicit)
        assertEquals(0.40, rules.shift.basePositionCost, 1e-12)

        val broken = VALID_RULES_YAML.replace("base_position_cost: 0.15", "base_position_cost: nope")
        val fallback = SoftCostRulesLoader.loadYaml(broken)
        assertTrue(fallback.isFallback)
        assertEquals(
            SoftCostRules.builtInDefault().shift.basePositionCost,
            fallback.shift.basePositionCost,
            1e-12,
        )
    }

    @Test
    fun parserSupportsCommentsQuotesAndFlowSequences() {
        // 文件里的注释/中文/空格/行内序列都走同一路径；这里再确认注释不会吃掉值。
        val withComments = """
            # 顶部注释
            version: "1.0.0"   # 行尾注释
            min_engine_version: "1.0.0"
            weights:
              shift: 0.18
              stretch: 0.28
              open_string: 0.12
              voice_leading: 0.12
              common_pattern: 0.18
              retention: 0.12
              righthand: 0.00
            shift:
              free_ratio: 0.6
              ratio_exponent: 1.5
              ratio_scale: 1.0
              large_jump_extra: 0.12
              base_position_cost: 0.15
            stretch:
              scale: 1.0
            open_string:
              timbre_penalty: 0.15
              control_penalty: 0.08
              melody_extra: 0.25
              sustained_extra: 0.15
              bass_relief: 0.15
              treble_extra: 0.06
              treble_max_string: 3
              stopped_opportunity: 0.20
              melody_stop_justification: 0.6
              string_reuse_damping: 0.10
            common_pattern:
              barre_scale: 1.0
              known_pattern_cost: 0.02
              unknown_pattern_cost: 0.65
            retention:
              per_release: 0.12
              per_move: 0.20
              per_fret_move: 0.05
              per_string_move: 0.06
              per_new_press: 0.08
            voice_leading:
              per_string_change: 0.30
              per_position_change: 0.15
              melody_factor: 1.0
              bass_factor: 0.5
              inner_factor: 0.7
              unknown_factor: 0.8
            patterns:
              - name: "C 大调开放和弦"
                open_strings: [1, 3]
                stops:
                  - string: 5
                    fret: 3
                  - string: 4
                    fret: 2
                  - string: 2
                    fret: 1
        """.trimIndent()

        val rules = SoftCostRulesLoader.loadYaml(withComments)
        assertFalse(rules.isFallback, "带注释的合法配置不应回退：${rules.fallbackReason}")
        assertEquals("C 大调开放和弦", rules.patterns.single().name)
    }

    // ── 坏配置回退 ────────────────────────────────────────────────────────

    @Test
    fun emptyConfigFallsBackToBuiltInDefaultWithoutThrowing() {
        val rules = SoftCostRulesLoader.loadYaml("")
        assertTrue(rules.isFallback)
        assertNotNull(rules.fallbackReason)
        assertEquals(cleared(rules), SoftCostRules.builtInDefault())
    }

    @Test
    fun brokenConfigsAllFallBackWithoutThrowing() {
        val cases = linkedMapOf(
            "缺必填字段" to VALID_RULES_YAML.replace("  righthand: 0.00\n", ""),
            "未知字段" to VALID_RULES_YAML + "\nbogus: 1\n",
            "负数权重" to VALID_RULES_YAML.replace("  shift: 0.18", "  shift: -0.18"),
            "权重和不是 1" to VALID_RULES_YAML.replace("  shift: 0.18", "  shift: 0.20"),
            "非数字" to VALID_RULES_YAML.replace("  stopped_opportunity: 0.20", "  stopped_opportunity: nope"),
            "折扣越界" to VALID_RULES_YAML.replace(
                "  melody_stop_justification: 0.6",
                "  melody_stop_justification: 1.5",
            ),
            "坏版本" to VALID_RULES_YAML.replace("version: \"1.0.0\"", "version: \"one\""),
            "空指型库" to VALID_RULES_YAML.substringBefore("patterns:").trimEnd() + "\npatterns: []\n",
            "YAML 语法错" to "version: \"1.0.0\"\n  bad: indent\n",
        )
        for ((name, text) in cases) {
            val rules = SoftCostRulesLoader.loadYaml(text)
            assertTrue(rules.isFallback, caseMessage(name))
            assertNotNull(rules.fallbackReason, caseMessage(name))
            assertEquals(cleared(rules), SoftCostRules.builtInDefault(), caseMessage(name))
        }
    }

    @Test
    fun strictParseThrowsForBrokenConfig() {
        assertFailsWith<SoftCostRulesException> { SoftCostRulesLoader.parseYaml("") }
        assertFailsWith<SoftCostRulesException> {
            SoftCostRulesLoader.parseYaml(
                VALID_RULES_YAML.replace("  shift: 0.18", "  shift: -0.18"),
            )
        }
        assertFailsWith<SoftCostRulesException> {
            SoftCostRulesLoader.parseYaml(VALID_RULES_YAML + "\nbogus: 1\n")
        }
    }

    @Test
    fun apostrophesInPlainScalarsDoNotBreakQuoteTracking() {
        // 规则作者写的英文缩写不应该被误判成「未闭合引号」。
        val root = YamlSubsetParser.parse("name: don't panic\n") as YamlNode.Mapping
        val value = root.entries.single().value as YamlNode.Scalar
        assertEquals("don't panic", value.text)
    }

    @Test
    fun unsupportedYamlFeaturesAreRejected() {
        // 制表符缩进。
        assertFailsWith<SoftCostRulesException> {
            SoftCostRulesLoader.parseYaml(VALID_RULES_YAML.replace("  shift: 0.18", "\tshift: 0.18"))
        }
        // 块标量。
        assertFailsWith<SoftCostRulesException> {
            SoftCostRulesLoader.parseYaml(
                VALID_RULES_YAML.replace(
                    "  stopped_opportunity: 0.20",
                    "  stopped_opportunity: |",
                ),
            )
        }
        // 锚点。
        assertFailsWith<SoftCostRulesException> {
            SoftCostRulesLoader.parseYaml(
                VALID_RULES_YAML.replace("  stopped_opportunity: 0.20", "  stopped_opportunity: &a 0.20"),
            )
        }
    }

    @Test
    fun engineVersionTooOldFallsBack() {
        val tooNew = VALID_RULES_YAML.replace(
            "min_engine_version: \"1.0.0\"",
            "min_engine_version: \"99.0.0\"",
        )
        val rules = SoftCostRulesLoader.loadYaml(tooNew)
        assertTrue(rules.isFallback)
        assertTrue(rules.fallbackReason.orEmpty().contains("min_engine_version"))
        assertEquals(cleared(rules), SoftCostRules.builtInDefault())

        // 1.0.0 引擎可以读 1.0.0；1.0 也按 1.0.0 处理（缺段补 0）。
        assertTrue(SoftCostRulesLoader.isEngineVersionSatisfied("1.0.0", "1.0.0"))
        assertTrue(SoftCostRulesLoader.isEngineVersionSatisfied("1.0", "1.0.0"))
        assertTrue(SoftCostRulesLoader.isEngineVersionSatisfied("1.0.0", "1.2.0"))
        assertFalse(SoftCostRulesLoader.isEngineVersionSatisfied("1.0.1", "1.0.0"))
        assertFalse(SoftCostRulesLoader.isEngineVersionSatisfied("x.y.z", "1.0.0"))
    }

    // ── 构造器校验 ────────────────────────────────────────────────────────

    @Test
    fun weightsMustBeNonNegativeAndSumToOne() {
        assertFailsWith<IllegalArgumentException> {
            FingeringCostWeights(0.2, 0.3, 0.1, 0.1, 0.2, 0.2, 0.0) // 1.1
        }
        assertFailsWith<IllegalArgumentException> {
            FingeringCostWeights(0.2, 0.3, 0.1, 0.1, 0.1, 0.1, 0.0) // 0.9
        }
        assertFailsWith<IllegalArgumentException> {
            FingeringCostWeights(-0.1, 0.3, 0.1, 0.1, 0.2, 0.2, 0.2)
        }
    }

    @Test
    fun builtInDefaultIsInternallyConsistent() {
        val rules = SoftCostRules.builtInDefault()
        assertFalse(rules.isFallback)
        assertNull(rules.fallbackReason)
        assertEquals(SoftCostRules.CURRENT_VERSION, rules.version)
        assertEquals(12, rules.patterns.size, "v1.0.0 登记 5 个开放大三 + 3 个开放小三 + 4 个横按")
        assertEquals(
            rules.patterns.size,
            rules.patterns.map { it.signature }.distinct().size,
            "标准指型签名必须唯一",
        )
        assertTrue(rules.patterns.none { it.name.isBlank() })
        assertTrue(rules.patternsBySignature.isNotEmpty())
    }

    private fun cleared(rules: SoftCostRules): SoftCostRules =
        rules.copy(isFallback = false, fallbackReason = null)

    private fun caseMessage(name: String): String = "用例「$name」应回退内置默认"

    companion object {
        /** 一份最小的合法规则文件（一个标准指型），覆盖全部必填字段。 */
        private val VALID_RULES_YAML = """
            version: "1.0.0"
            min_engine_version: "1.0.0"
            weights:
              shift: 0.18
              stretch: 0.28
              open_string: 0.12
              voice_leading: 0.12
              common_pattern: 0.18
              retention: 0.12
              righthand: 0.00
            shift:
              free_ratio: 0.6
              ratio_exponent: 1.5
              ratio_scale: 1.0
              large_jump_extra: 0.12
              base_position_cost: 0.15
            stretch:
              scale: 1.0
            open_string:
              timbre_penalty: 0.15
              control_penalty: 0.08
              melody_extra: 0.25
              sustained_extra: 0.15
              bass_relief: 0.15
              treble_extra: 0.06
              treble_max_string: 3
              stopped_opportunity: 0.20
              melody_stop_justification: 0.6
              string_reuse_damping: 0.10
            common_pattern:
              barre_scale: 1.0
              known_pattern_cost: 0.02
              unknown_pattern_cost: 0.65
            retention:
              per_release: 0.12
              per_move: 0.20
              per_fret_move: 0.05
              per_string_move: 0.06
              per_new_press: 0.08
            voice_leading:
              per_string_change: 0.30
              per_position_change: 0.15
              melody_factor: 1.0
              bass_factor: 0.5
              inner_factor: 0.7
              unknown_factor: 0.8
            patterns:
              - name: "C 大调开放和弦"
                open_strings: [1, 3]
                stops:
                  - string: 5
                    fret: 3
                  - string: 4
                    fret: 2
                  - string: 2
                    fret: 1
        """.trimIndent()
    }
}
