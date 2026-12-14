package com.guitarscore.core.fingering

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * `rules/v1.0.0/fingering-weights.yaml` 与代码内置默认的一致性，以及「改 YAML 权重 →
 * 代价跟着变、算法不动」的证明。
 *
 * ## 文件怎么进到测试里
 *
 * `core/fingering/build.gradle.kts` 把仓库的 `rules/` 复制进 jvmTest 资源；本测试用
 * classpath 读，**不 import `java.io.File`**——G0 的平台依赖检查会拦 `core/` 下的
 * `java.io.File`，而生产代码确实不该碰文件系统。这样测试读的仍是仓库里的真实规则
 * 文件，不是测试里复制的一份字符串。
 *
 * 它跑的是 [SoftCostRulesLoader.parseYaml] 与内置默认的逐字段比较；任何一侧改了
 * YAML/默认值而没同步，这里都会红。
 */
class SoftCostRulesFileTest {

    @Test
    fun checkedInRulesFileParsesAndMatchesBuiltInDefaults() {
        val text = rulesYaml()
        val parsed = SoftCostRulesLoader.parseYaml(text)

        assertFalse(parsed.isFallback)
        assertEquals(
            SoftCostRules.builtInDefault(),
            parsed,
            "rules/v1.0.0/fingering-weights.yaml 与 SoftCostRulesDefaults 不同步；" +
                "改规则文件时必须同步改内置回退值。",
        )
        assertEquals(12, parsed.patterns.size)
        assertTrue(parsed.patterns.any { it.name.contains("C 大调") })
        assertTrue(parsed.patterns.any { it.name.contains("F 大调横按") })
    }

    @Test
    fun changingWeightsInYamlChangesCostWithoutTouchingCode() {
        val original = rulesYaml()
        val modified = original
            .replace("  shift: 0.18", "  shift: 0.36")
            .replace("  stretch: 0.28", "  stretch: 0.10")
        assertNotEquals(original, modified, "测试夹具必须真的改到权重")
        assertTrue(modified.contains("  shift: 0.36"))
        assertTrue(modified.contains("  stretch: 0.10"))

        val originalRules = SoftCostRulesLoader.parseYaml(original)
        val modifiedRules = SoftCostRulesLoader.parseYaml(modified)
        assertFalse(modifiedRules.isFallback, modifiedRules.fallbackReason)
        assertEquals(0.36, modifiedRules.weights.shift, 1e-12)
        assertEquals(0.10, modifiedRules.weights.stretch, 1e-12)
        assertEquals(1.0, modifiedRules.weights.sum, 1e-12)

        val originalModel = SoftCostModel(rules = originalRules)
        val modifiedModel = SoftCostModel(rules = modifiedRules)

        // 一个有非零换把的转移：C 大调（1 把位）→ 9 品单音（9 把位），200 ms。
        val from = t0201Step(cMajorShape(), onsetMs = 0.0)
        val to = t0201Step(singleNoteShape(1, 9), onsetMs = 200.0)
        val before = originalModel.evaluateTransition(from, to)
        val after = modifiedModel.evaluateTransition(from, to)

        assertTrue(before.raw.shift > 0.0)
        assertEquals(before.raw.shift, after.raw.shift, 1e-12, "原始六项不应随权重变化")
        assertEquals(before.raw.stretch, after.raw.stretch, 1e-12)
        assertEquals(before.raw.commonPattern, after.raw.commonPattern, 1e-12)

        assertEquals(0.18 * before.raw.shift, before.weighted.move, 1e-12)
        assertEquals(0.36 * after.raw.shift, after.weighted.move, 1e-12)
        assertTrue(after.weighted.move > before.weighted.move)
        assertNotEquals(before.weighted.total, after.weighted.total)

        // 静态项同样只由 YAML 权重驱动：C 大调的空弦分项原始值不变，position 权重翻倍。
        val staticText = original
            .replace("  open_string: 0.12", "  open_string: 0.24")
            .replace("  common_pattern: 0.18", "  common_pattern: 0.06")
        assertNotEquals(original, staticText)
        val staticRules = SoftCostRulesLoader.parseYaml(staticText)
        assertFalse(staticRules.isFallback, staticRules.fallbackReason)
        val staticModel = SoftCostModel(rules = staticRules)
        val cBefore = originalModel.evaluateShape(cMajorShape())
        val cAfter = staticModel.evaluateShape(cMajorShape())
        assertEquals(cBefore.raw.openString, cAfter.raw.openString, 1e-12)
        assertEquals(0.12 * cBefore.raw.openString, cBefore.weighted.position, 1e-12)
        assertEquals(0.24 * cAfter.raw.openString, cAfter.weighted.position, 1e-12)
        assertTrue(cAfter.weighted.position > cBefore.weighted.position)
    }

    @Test
    fun schemaFileExistsAndNamesEveryTopLevelField() {
        val schema = rulesSchema()
        for (key in listOf(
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
        )) {
            assertTrue(schema.contains("\"$key\""), "schema 缺少顶层字段 $key")
        }
        assertTrue(schema.contains("\"additionalProperties\": false"))
        assertTrue(schema.contains("\"\$schema\""))
    }

    private fun rulesYaml(): String = readResource("/v1.0.0/fingering-weights.yaml")

    private fun rulesSchema(): String = readResource("/v1.0.0/fingering-weights.schema.json")

    private fun readResource(path: String): String {
        val stream = SoftCostRulesFileTest::class.java.getResourceAsStream(path)
            ?: error(
                "找不到测试资源 $path；检查 core/fingering/build.gradle.kts 里的 " +
                    "jvmTest.resources.srcDir(rootProject.file(\"rules\")) 是否生效",
            )
        return stream.bufferedReader().use { it.readText() }
    }
}
