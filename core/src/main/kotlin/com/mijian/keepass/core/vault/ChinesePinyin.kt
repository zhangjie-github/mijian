package com.mijian.keepass.core.vault

import java.io.BufferedReader
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets

/**
 * 轻量纯 JVM 中文拼音映射（基于内嵌 UTF-8 词表，无外部依赖，不依赖 `jdk.charsets`）。
 *
 * 用于密码库模糊搜索：支持全拼、拼音首字母、混合中英文（如 `qqyx` -> `QQ邮箱`）以及常见多音字。
 */
internal object ChinesePinyin {

    private const val RESOURCE_PATH = "/com/mijian/keepass/core/vault/pinyin-l1.txt"
    private const val MAX_SCAN_CHARS = 120

    /**
     * 高频多音字补充（保证「招商银行」既能用 `zsyh`/`yinhang` 也能用 `xing` 搜到）。
     */
    private val POLYPHONES: Map<Char, List<String>> = mapOf(
        '行' to listOf("xing", "hang"),
        '重' to listOf("chong", "zhong"),
        '长' to listOf("chang", "zhang"),
        '乐' to listOf("le", "yue"),
        '藏' to listOf("cang", "zang"),
        '卡' to listOf("ka", "qia"),
        '调' to listOf("diao", "tiao"),
        '都' to listOf("dou", "du"),
        '给' to listOf("gei", "ji"),
        '还' to listOf("hai", "huan"),
        '解' to listOf("jie", "xie"),
        '觉' to listOf("jue", "jiao"),
        '曾' to listOf("zeng", "ceng"),
        '单' to listOf("dan", "shan"),
        '区' to listOf("qu", "ou"),
        '奇' to listOf("qi", "ji"),
        '查' to listOf("cha", "zha"),
        '传' to listOf("chuan", "zhuan"),
        '便' to listOf("bian", "pian"),
        '省' to listOf("sheng", "xing"),
        '校' to listOf("xiao", "jiao"),
        '降' to listOf("jiang", "xiang"),
        '朝' to listOf("chao", "zhao"),
        '盛' to listOf("sheng", "cheng"),
        '角' to listOf("jiao", "jue"),
        '绿' to listOf("lv", "lu"),
        '弹' to listOf("dan", "tan"),
        '提' to listOf("ti", "di"),
        '秘' to listOf("mi", "bi"),
        '厦' to listOf("sha", "xia"),
        '阿' to listOf("a", "e"),
        '会' to listOf("hui", "kuai"),
        '系' to listOf("xi", "ji"),
        '圈' to listOf("quan", "juan"),
        '率' to listOf("lv", "shuai"),
        '嗯' to listOf("en"),
        '呗' to listOf("bei"),
    )

    private val primaryTable: Map<Char, String> by lazy { loadTable() }

    private fun loadTable(): Map<Char, String> {
        val stream = ChinesePinyin::class.java.getResourceAsStream(RESOURCE_PATH)
            ?: return emptyMap()
        val result = HashMap<Char, String>(4096)
        BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8)).use { reader ->
            reader.forEachLine { line ->
                val sep = line.indexOf(':')
                if (sep > 0 && sep + 1 < line.length) {
                    val syllable = line.substring(0, sep)
                    for (i in (sep + 1) until line.length) {
                        result[line[i]] = syllable
                    }
                }
            }
        }
        return result
    }

    fun isCjk(ch: Char): Boolean = ch in '\u4E00'..'\u9FFF'

    fun containsCjk(text: String): Boolean {
        for (i in text.indices) {
            if (isCjk(text[i])) return true
        }
        return false
    }

    fun syllablesOf(ch: Char): List<String> {
        POLYPHONES[ch]?.let { return it }
        primaryTable[ch]?.let { return listOf(it) }
        return emptyList()
    }

    /**
     * 将包含中文的文本切分为拼音/词段序列，用于匹配纯字母拼音查询。
     *
     * 例如 `"QQ邮箱"` -> `[["qq"], ["you"], ["xiang"]]`，
     * `"招商银行"` -> `[["zhao"], ["shang"], ["yin"], ["xing", "hang"]]`。
     */
    private fun toSegments(text: String): List<List<String>> {
        val limit = minOf(text.length, MAX_SCAN_CHARS)
        val segments = ArrayList<List<String>>(limit)
        val asciiBuf = StringBuilder()

        fun flushAscii() {
            if (asciiBuf.isNotEmpty()) {
                segments.add(listOf(asciiBuf.toString()))
                asciiBuf.setLength(0)
            }
        }

        for (i in 0 until limit) {
            val ch = text[i]
            when {
                isCjk(ch) -> {
                    flushAscii()
                    val syls = syllablesOf(ch)
                    if (syls.isNotEmpty()) {
                        segments.add(syls)
                    }
                }
                ch in 'a'..'z' || ch in 'A'..'Z' || ch in '0'..'9' -> {
                    if (asciiBuf.isNotEmpty() && ch.isUpperCase() && asciiBuf.last().isLowerCase()) {
                        flushAscii()
                    }
                    asciiBuf.append(ch.lowercaseChar())
                }
                else -> flushAscii()
            }
        }
        flushAscii()
        return segments
    }

    /**
     * 尝试以拼音（全拼、首字母、全拼+首字母混合，以及可选的首字母跳字模糊）匹配 [tokenLower]。
     * 返回 0 表示不匹配，正值表示匹配得分。
     */
    fun matchScore(text: String, tokenLower: String, allowInitialSkip: Boolean): Int {
        if (tokenLower.isEmpty() || !isAsciiLettersOrDigits(tokenLower)) return 0
        if (!containsCjk(text)) return 0

        val segments = toSegments(text)
        if (segments.isEmpty()) return 0

        var bestScore = 0
        // 1) 连续音节匹配（允许全拼、首字母、末尾音节任意前缀）
        for (start in segments.indices) {
            val fullCount = matchContiguous(segments, start, tokenLower)
            if (fullCount >= 0) {
                val base = if (start == 0) 700 else 620
                val fullBonus = minOf(fullCount * 20, 80)
                val score = base + fullBonus
                if (score > bestScore) bestScore = score
            }
        }
        if (bestScore > 0) return bestScore

        // 2) 首字母模糊子序列（允许跳过最多 2 个字，如 `zyh` -> `招商银行`，仅对短标题/标签启用）
        if (allowInitialSkip && tokenLower.length >= 2) {
            val skipScore = matchSkippedInitials(segments, tokenLower)
            if (skipScore > bestScore) bestScore = skipScore
        }

        // 3) 全拼拼写容错（如 `jianguyun` -> `坚果云`，仅对短标题/标签且查询长度 >= 5 启用）
        if (bestScore == 0 && allowInitialSkip && tokenLower.length >= 5 && segments.size <= 12) {
            val maxDist = if (tokenLower.length >= 8) 2 else 1
            val joined = segments.joinToString(separator = "") { it.first() }
            val dist = boundedOsaDistance(tokenLower, joined, maxDist)
            if (dist <= maxDist) {
                bestScore = if (dist == 1) 330 else 240
            }
        }

        return bestScore
    }

    /**
     * 从 [startSeg] 起连续消费音节匹配整个 [query]。
     * 返回匹配中命中的完整音节数（>= 0），无法匹配返回 -1。
     */
    private fun matchContiguous(
        segments: List<List<String>>,
        startSeg: Int,
        query: String
    ): Int {
        val segCount = segments.size - startSeg
        val qLen = query.length
        // memo[(relSeg) * (qLen + 1) + pos]: -2 未计算, -1 失败, >=0 完整音节命中数
        val memo = IntArray((segCount + 1) * (qLen + 1)) { -2 }

        fun dfs(relSeg: Int, pos: Int): Int {
            if (pos == qLen) return 0
            if (relSeg >= segCount) return -1
            val key = relSeg * (qLen + 1) + pos
            val cached = memo[key]
            if (cached != -2) return cached

            var best = -1
            val options = segments[startSeg + relSeg]
            val remaining = qLen - pos
            for (syl in options) {
                // 选项 A：消费完整音节
                if (remaining >= syl.length && query.regionMatches(pos, syl, 0, syl.length)) {
                    val sub = dfs(relSeg + 1, pos + syl.length)
                    if (sub >= 0) {
                        val candidate = sub + 1
                        if (candidate > best) best = candidate
                    }
                }
                // 选项 B：消费首字母进入下一个音节
                if (query[pos] == syl[0]) {
                    val sub = dfs(relSeg + 1, pos + 1)
                    if (sub > best) best = sub
                }
                // 选项 B2：支持 zh / ch / sh 双字母声母简拼（如 `zhsh` -> `招商`）
                if (remaining >= 2 && syl.length >= 2 && syl[1] == 'h' &&
                    (syl[0] == 'z' || syl[0] == 'c' || syl[0] == 's') &&
                    query[pos] == syl[0] && query[pos + 1] == 'h'
                ) {
                    val sub = dfs(relSeg + 1, pos + 2)
                    if (sub > best) best = sub
                }
                // 选项 C：最后剩余查询是当前音节的前缀（如 `youx` -> `you` + `x`，`gongs` -> `gong` + `s`）
                if (remaining < syl.length && syl.startsWith(query.substring(pos))) {
                    if (0 > best) best = 0
                }
            }
            memo[key] = best
            return best
        }

        return dfs(0, 0)
    }

    /**
     * 在音节首字母上执行有界跳字匹配（最大间隔 <= 2）。
     */
    private fun matchSkippedInitials(segments: List<List<String>>, query: String): Int {
        val qLen = query.length
        var bestScore = 0
        for (start in segments.indices) {
            if (!matchesInitial(segments[start], query[0])) continue
            var segIdx = start
            var matched = true
            var totalGaps = 0
            for (qi in 1 until qLen) {
                val target = query[qi]
                var found = -1
                val maxLook = minOf(segments.size - 1, segIdx + 3) // 最多跳过 2 个音节
                for (next in (segIdx + 1)..maxLook) {
                    if (matchesInitial(segments[next], target)) {
                        found = next
                        break
                    }
                }
                if (found < 0) {
                    matched = false
                    break
                }
                totalGaps += (found - segIdx - 1)
                segIdx = found
            }
            if (matched) {
                val startBonus = if (start == 0) 30 else 0
                val score = (480 + startBonus - totalGaps * 20).coerceAtLeast(380)
                if (score > bestScore) bestScore = score
            }
        }
        return bestScore
    }

    private fun matchesInitial(options: List<String>, ch: Char): Boolean {
        for (syl in options) {
            if (syl.isNotEmpty() && syl[0] == ch) return true
        }
        return false
    }

    private fun isAsciiLettersOrDigits(s: String): Boolean {
        for (i in s.indices) {
            val ch = s[i]
            if (ch !in 'a'..'z' && ch !in '0'..'9') return false
        }
        return true
    }
}
