package com.guitarscore.app.telemetry

/**
 * T-0602：崩溃与关键埋点采集器（现仅用于内部测试；R53 起 AppTelemetry 不再采集）。
 *
 * 设计口径（对应《详细方案》§15.3）：
 * - **只上报非功能性数据**：事件名 + 计数/耗时/结果码 + 设备环境。不采集谱面内容、
 *   文件名、批注文字、录音、用户标识，也不做设备指纹。见 docs/handoff/telemetry.md 埋点表。
 * - **测试工具**：R53 起产品版 `AppTelemetry` 强制关闭采集；采集器仅供单测验证。
 * - **不拖垮应用**：所有存储失败静默忽略，不抛异常进界面；队列有上限（默认 500 条，
 *   超了丢最旧的）。
 * - 存储格式是一行一条 JSON（JSONL），字段全部是字符串，便于跨端复用与人工导出。
 */

/** 事件名（埋点表的一行一个；`wire` 是落盘/上报用的稳定字符串，不改名）。 */
enum class TelemetryEventType(val wire: String) {
    /** 打开谱面（解析 + 展开 + 求解 + 排版）：成功率、失败原因、端到端耗时。 */
    SCORE_OPEN("score_open"),

    /** 指法求解：耗时分布、候选数、算法版本。 */
    FINGERING_SOLVE("fingering_solve"),

    /** 指法编辑（改指法 / 锁定 / 解锁）：手动修改率的分子分母。 */
    FINGERING_EDIT("fingering_edit"),

    /** 开始一次听音校准。 */
    PRACTICE_START("practice_start"),

    /** 结束一次听音校准：完成率、忽略误报率、正确率。 */
    PRACTICE_FINISH("practice_finish"),

    /** 崩溃/未捕获异常：核心逻辑符号、机型、系统、版本。 */
    CRASH("crash"),
}

/** 一条埋点事件。`fields` 的值一律是字符串（数字/布尔/枚举由调用方按埋点表格式化）。 */
data class TelemetryEvent(
    val name: String,
    val atMillis: Long,
    val fields: Map<String, String>,
)

/** 设备环境（无用户标识）。写入每条事件，崩溃机型分布依赖 [model]。 */
data class DeviceInfo(
    val model: String,
    val osVersion: String,
    val appVersion: String,
)

/**
 * 事件队列的落点。平台实现负责持久化（iOS：`Documents/Telemetry/events.jsonl`；
 * jvm：内存实现）。所有方法都不得抛异常：失败返回 false / 空。
 */
interface TelemetrySink {
    /** 追加一行；失败返回 false。 */
    fun append(line: String): Boolean

    /** 读回已存的行（损坏的行也在里面，由解码方跳过）。 */
    fun readLines(): List<String>

    /** 清空队列（关闭开关时调用）。 */
    fun clear(): Boolean
}

/** 开关的持久化。仅供内部采集器测试；产品版已不再加入这个开关（R53）。 */
interface TelemetrySettings {
    fun isEnabled(): Boolean

    fun setEnabled(enabled: Boolean)
}

/** 内存实现：jvm 测试与平台默认回退用。 */
class InMemoryTelemetrySink : TelemetrySink {
    private val lines = ArrayList<String>()

    override fun append(line: String): Boolean {
        lines.add(line)
        return true
    }

    override fun readLines(): List<String> = lines.toList()

    override fun clear(): Boolean {
        lines.clear()
        return true
    }
}

class InMemoryTelemetrySettings(initial: Boolean = true) : TelemetrySettings {
    private var enabled: Boolean = initial

    override fun isEnabled(): Boolean = enabled

    override fun setEnabled(enabled: Boolean) {
        this.enabled = enabled
    }
}

/**
 * JSONL 编解码：只处理本包自己的 `{name, at, fields}` 形状，不依赖第三方 JSON 库。
 *
 * 为什么手写而不引库：core/ 的依赖表很紧、app 外壳也不该为几百行序列化多带一个依赖；
 * 输入只有本机自己写的内容，但仍按「坏行返回 null、不崩」处理（旧的/损坏的文件跳过）。
 */
object TelemetryCodec {

    fun encode(event: TelemetryEvent): String {
        val sb = StringBuilder(128)
        sb.append("{\"name\":\"")
        sb.append(escape(event.name))
        sb.append("\",\"at\":")
        sb.append(event.atMillis)
        sb.append(",\"fields\":{")
        var first = true
        for (key in event.fields.keys.sorted()) {
            if (!first) sb.append(',')
            first = false
            sb.append('"').append(escape(key)).append("\":\"")
            sb.append(escape(event.fields.getValue(key))).append('"')
        }
        sb.append("}}")
        return sb.toString()
    }

    /** 解析一行；不是本格式（或截断/损坏）返回 null，不抛异常。 */
    fun decode(line: String): TelemetryEvent? {
        val reader = Reader(line)
        if (!reader.expect('{')) return null
        var name: String? = null
        var at: Long? = null
        var fields: Map<String, String>? = null
        if (!reader.expect('}')) {
            while (true) {
                val key = reader.string() ?: return null
                if (!reader.expect(':')) return null
                when (key) {
                    "name" -> name = reader.string() ?: return null
                    "at" -> at = reader.long() ?: return null
                    "fields" -> fields = reader.stringMap() ?: return null
                    else -> return null
                }
                if (reader.peek() == ',') {
                    reader.advance()
                    continue
                }
                break
            }
            if (!reader.expect('}')) return null
        }
        if (reader.hasMore()) return null
        val parsedName = name ?: return null
        val parsedAt = at ?: return null
        return TelemetryEvent(parsedName, parsedAt, fields ?: emptyMap())
    }

    private fun escape(text: String): String {
        val sb = StringBuilder(text.length + 8)
        for (ch in text) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (ch.code < 0x20) {
                    sb.append("\\u")
                    sb.append(ch.code.toString(16).padStart(4, '0'))
                } else {
                    sb.append(ch)
                }
            }
        }
        return sb.toString()
    }

    private class Reader(private val s: String) {
        private var i = 0

        fun advance() {
            i += 1
        }

        fun peek(): Char? = s.getOrNull(i)

        fun hasMore(): Boolean {
            skipWs()
            return i < s.length
        }

        private fun skipWs() {
            while (i < s.length && s[i] == ' ') i += 1
        }

        fun expect(c: Char): Boolean {
            skipWs()
            if (s.getOrNull(i) != c) return false
            i += 1
            return true
        }

        fun string(): String? {
            skipWs()
            if (s.getOrNull(i) != '"') return null
            i += 1
            val sb = StringBuilder()
            while (i < s.length) {
                val c = s[i]
                i += 1
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        val e = s.getOrNull(i) ?: return null
                        i += 1
                        when (e) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'u' -> {
                                if (i + 4 > s.length) return null
                                val code = s.substring(i, i + 4).toIntOrNull(16) ?: return null
                                sb.append(code.toChar())
                                i += 4
                            }
                            else -> return null
                        }
                    }
                    else -> sb.append(c)
                }
            }
            return null
        }

        fun long(): Long? {
            skipWs()
            val start = i
            while (i < s.length && (s[i].isDigit() || (i == start && s[i] == '-'))) i += 1
            if (i == start) return null
            return s.substring(start, i).toLongOrNull()
        }

        fun stringMap(): Map<String, String>? {
            skipWs()
            if (s.getOrNull(i) != '{') return null
            i += 1
            val map = LinkedHashMap<String, String>()
            skipWs()
            if (s.getOrNull(i) == '}') {
                i += 1
                return map
            }
            while (true) {
                val key = string() ?: return null
                if (!expect(':')) return null
                val value = string() ?: return null
                map[key] = value
                if (peek() == ',') {
                    i += 1
                    continue
                }
                break
            }
            if (!expect('}')) return null
            return map
        }
    }
}
