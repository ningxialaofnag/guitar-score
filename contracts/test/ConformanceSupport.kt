@file:Suppress("unused")

package com.guitarscore.contract

/**
 * 极小断言助手，只用 Kotlin 标准库。
 *
 * 目的不是取代测试框架，而是让契约骨架不依赖任何第三方库也能表达
 * “期望什么”。A8 接好 kotlin-test 后，这些函数可以直接替换成
 * `assertEquals` / `assertTrue` / `assertFailsWith`，语义一一对应。
 */
object ContractCheck {

    fun fail(message: String): Nothing = throw AssertionError(message)

    fun expect(condition: Boolean, message: String) {
        if (!condition) fail(message)
    }

    fun <T> expectEquals(expected: T, actual: T, what: String) {
        if (expected != actual) fail("$what: expected=<$expected> actual=<$actual>")
    }

    fun expectClose(expected: Double, actual: Double, tolerance: Double, what: String) {
        if (kotlin.math.abs(expected - actual) > tolerance) {
            fail("$what: expected=<$expected> actual=<$actual> tolerance=<$tolerance>")
        }
    }

    inline fun <reified T : Throwable> expectThrows(what: String, block: () -> Unit): T {
        try {
            block()
        } catch (t: Throwable) {
            if (t is T) return t
            fail("$what: expected ${T::class}, got ${t::class}: ${t.message}")
        }
        fail("$what: expected ${T::class}, but nothing was thrown")
    }

    fun expectNoThrow(what: String, block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            fail("$what: expected no throw, got ${t::class}: ${t.message}")
        }
    }
}
