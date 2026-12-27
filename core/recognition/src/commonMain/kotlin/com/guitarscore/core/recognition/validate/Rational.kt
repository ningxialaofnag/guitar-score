package com.guitarscore.core.recognition.validate

/**
 * V21-301 只读规则校验用的最小精确有理数。
 *
 * 时值、onset 和拍号容量都必须用整数比计算，不能用 Double 比较（三连音、附点、
 * 复附点在二进制浮点下会出现伪差值）。只实现校验需要的加、乘和比较。
 */
internal class Rational private constructor(val numerator: Long, val denominator: Long) :
    Comparable<Rational> {

    override fun compareTo(other: Rational): Int =
        (numerator * other.denominator).compareTo(other.numerator * denominator)

    operator fun plus(other: Rational): Rational =
        of(numerator * other.denominator + other.numerator * denominator, denominator * other.denominator)

    operator fun times(other: Rational): Rational =
        of(numerator * other.numerator, denominator * other.denominator)

    val isPositive: Boolean get() = numerator > 0
    val isNonNegative: Boolean get() = numerator >= 0

    override fun toString(): String = if (denominator == 1L) "$numerator" else "$numerator/$denominator"

    override fun equals(other: Any?): Boolean =
        other is Rational && numerator == other.numerator && denominator == other.denominator

    override fun hashCode(): Int = 31 * numerator.hashCode() + denominator.hashCode()

    companion object {
        val ZERO = Rational(0, 1)

        fun of(numerator: Long, denominator: Long = 1): Rational {
            require(denominator != 0L) { "denominator 不能为 0" }
            val sign = if (denominator < 0) -1L else 1L
            val n = numerator * sign
            val d = denominator * sign
            if (n == 0L) return Rational(0, 1)
            val g = gcd(kotlin.math.abs(n), d)
            return Rational(n / g, d / g)
        }

        /** 与冻结 schema 的 rational 格式一致：整数或 `整数/正整数`，不接受小数、空格和 `+`。 */
        fun parse(text: String): Rational? {
            if (!Regex("^(0|-?[1-9][0-9]*)(/[1-9][0-9]*)?$").matches(text)) return null
            val slash = text.indexOf('/')
            return try {
                if (slash < 0) of(text.toLong(), 1) else of(
                    text.substring(0, slash).toLong(),
                    text.substring(slash + 1).toLong(),
                )
            } catch (_: NumberFormatException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            }
        }

        private fun gcd(a: Long, b: Long): Long {
            var x = a
            var y = b
            while (y != 0L) {
                val t = x % y
                x = y
                y = t
            }
            return x
        }
    }
}
