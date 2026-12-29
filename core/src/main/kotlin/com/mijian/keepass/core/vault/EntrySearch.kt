package com.mijian.keepass.core.vault

import java.util.Locale
import kotlin.math.abs

private val WHITESPACE_REGEX = Regex("\\s+")
private val WORD_SPLIT_REGEX = Regex("[\\s\\-_./:@?&=#+,;()\\[\\]{}\"'<>\\\\|]+")

/**
 * 模糊搜索匹配检查：支持大小写不敏感子串、空格多关键词组合、子序列模糊匹配、
 * 常见拼写容错（编辑距离）以及中文拼音（全拼 / 首字母 / 常见多音字）。
 */
fun EntryItem.matches(query: String): Boolean = matchScore(query) > 0

/**
 * 计算条目对 [query] 的模糊匹配相关性得分。
 * 返回 `0` 表示不匹配；分值越高表示越相关（空查询返回 `1`）。
 */
fun EntryItem.matchScore(query: String): Int {
    val trimmed = query.trim()
    if (trimmed.isEmpty()) return 1

    val tokens = trimmed.split(WHITESPACE_REGEX).filter { it.isNotEmpty() }
    if (tokens.isEmpty()) return 1

    var totalScore = 0
    for (rawToken in tokens) {
        val tokenScore = scoreSingleToken(rawToken.lowercase(Locale.ROOT))
        if (tokenScore == 0) return 0
        totalScore += tokenScore
    }

    // 多词查询若完整短语也命中单个字段，给予额外相关性加分
    if (tokens.size > 1) {
        val phraseBonus = scorePhrase(trimmed.lowercase(Locale.ROOT))
        totalScore += phraseBonus
    }

    return totalScore
}

/**
 * 过滤并按模糊匹配相关性降序排列条目；当 [query] 为空时按 [fallbackOrder] 排序。
 * 相同分值按 [fallbackOrder] 作为稳定次级排序依据。
 */
fun List<EntryItem>.searchFuzzy(
    query: String,
    fallbackOrder: EntrySortOrder = EntrySortOrder.TITLE_ASC,
    locale: Locale = Locale.CHINA
): List<EntryItem> {
    if (query.isBlank()) return sortedByOrder(fallbackOrder, locale)

    val ordered = sortedByOrder(fallbackOrder, locale)
    val scored = ArrayList<Pair<EntryItem, Int>>(ordered.size)
    for (entry in ordered) {
        val score = entry.matchScore(query)
        if (score > 0) {
            scored.add(entry to score)
        }
    }
    scored.sortByDescending { it.second }
    return scored.map { it.first }
}

/**
 * Filters a snapshot by [query] with fuzzy matching ranked by relevance;
 * a blank query returns every entry in its original order.
 */
fun VaultSnapshot.search(query: String): List<EntryItem> {
    if (query.isBlank()) return entries
    return entries
        .mapNotNull { entry ->
            val score = entry.matchScore(query)
            if (score > 0) entry to score else null
        }
        .sortedByDescending { it.second }
        .map { it.first }
}

private fun EntryItem.scoreSingleToken(tokenLower: String): Int {
    var best = 0

    best = maxOf(
        best,
        scoreField(
            text = title,
            tokenLower = tokenLower,
            weight = 100,
            allowSubsequence = true,
            allowBoundaryInitials = true,
            allowTypo = true
        )
    )
    best = maxOf(
        best,
        scoreField(
            text = username,
            tokenLower = tokenLower,
            weight = 75,
            allowSubsequence = true,
            allowBoundaryInitials = false,
            allowTypo = true
        )
    )
    best = maxOf(
        best,
        scoreField(
            text = url,
            tokenLower = tokenLower,
            weight = 70,
            allowSubsequence = true,
            allowBoundaryInitials = false,
            allowTypo = true
        )
    )
    for (tag in tags) {
        best = maxOf(
            best,
            scoreField(
                text = tag,
                tokenLower = tokenLower,
                weight = 65,
                allowSubsequence = true,
                allowBoundaryInitials = true,
                allowTypo = true
            )
        )
    }
    for (field in extraFields) {
        best = maxOf(
            best,
            scoreField(
                text = field.name,
                tokenLower = tokenLower,
                weight = 55,
                allowSubsequence = true,
                allowBoundaryInitials = true,
                allowTypo = true
            )
        )
        field.plainValue?.let { value ->
            best = maxOf(
                best,
                scoreField(
                    text = value,
                    tokenLower = tokenLower,
                    weight = 50,
                    allowSubsequence = false,
                    allowBoundaryInitials = false,
                    allowTypo = true
                )
            )
        }
    }
    best = maxOf(
        best,
        scoreField(
            text = notes,
            tokenLower = tokenLower,
            weight = 45,
            allowSubsequence = false,
            allowBoundaryInitials = false,
            allowTypo = true
        )
    )
    passkey?.let { pk ->
        best = maxOf(
            best,
            scoreField(
                text = pk.relyingParty,
                tokenLower = tokenLower,
                weight = 75,
                allowSubsequence = true,
                allowBoundaryInitials = false,
                allowTypo = true
            )
        )
        best = maxOf(
            best,
            scoreField(
                text = pk.username,
                tokenLower = tokenLower,
                weight = 70,
                allowSubsequence = true,
                allowBoundaryInitials = false,
                allowTypo = true
            )
        )
    }

    return best
}

private fun EntryItem.scorePhrase(phraseLower: String): Int {
    if (title.contains(phraseLower, ignoreCase = true)) return 25_000
    if (username.contains(phraseLower, ignoreCase = true)) return 15_000
    if (url.contains(phraseLower, ignoreCase = true)) return 12_000
    if (tags.any { it.contains(phraseLower, ignoreCase = true) }) return 10_000
    if (notes.contains(phraseLower, ignoreCase = true)) return 6_000
    return 0
}

private fun scoreField(
    text: String,
    tokenLower: String,
    weight: Int,
    allowSubsequence: Boolean,
    allowBoundaryInitials: Boolean,
    allowTypo: Boolean
): Int {
    if (text.isBlank()) return 0
    val lower = text.lowercase(Locale.ROOT)
    val baseScore = computeBaseScore(
        original = text,
        lower = lower,
        token = tokenLower,
        allowSubsequence = allowSubsequence,
        allowBoundaryInitials = allowBoundaryInitials,
        allowTypo = allowTypo
    )
    if (baseScore == 0) return 0
    return baseScore * weight
}

private fun computeBaseScore(
    original: String,
    lower: String,
    token: String,
    allowSubsequence: Boolean,
    allowBoundaryInitials: Boolean,
    allowTypo: Boolean
): Int {
    // 1. 精确相等
    if (lower == token) return 1000

    // 2. 前缀匹配（越接近原长得分越高）
    if (lower.startsWith(token)) {
        val lengthPenalty = ((lower.length - token.length) * 2).coerceAtMost(80)
        return 860 - lengthPenalty
    }

    // 3. 词边界子串 / 普通连续子串匹配
    val idx = lower.indexOf(token)
    if (idx >= 0) {
        val atBoundary = hasWordBoundaryOccurrence(original, lower, token, idx)
        val base = if (atBoundary) 730 else 630
        val posPenalty = minOf(idx, 40)
        return base - posPenalty
    }

    var best = 0

    // 4. 中文拼音匹配（全拼、首字母、全拼+首字母混合及常见多音字）
    val pinyinScore = ChinesePinyin.matchScore(
        text = original,
        tokenLower = token,
        allowInitialSkip = allowBoundaryInitials
    )
    if (pinyinScore > best) best = pinyinScore

    // 5. 子序列模糊匹配（如 gh -> GitHub, gthb -> GitHub, 路器 -> 路由器）
    if (allowSubsequence && token.length >= 2) {
        val subScore = subsequenceScore(original, lower, token, allowBoundaryInitials)
        if (subScore > best) best = subScore
    }

    // 6. 拼写容错匹配（Damerau-Levenshtein 编辑距离：支持漏字、多字、错字、相邻字母颠倒）
    if (allowTypo && best == 0) {
        val typoScore = typoMatchScore(lower, token)
        if (typoScore > best) best = typoScore
    }

    return best
}

private fun hasWordBoundaryOccurrence(
    original: String,
    lower: String,
    token: String,
    firstIdx: Int
): Boolean {
    var pos = firstIdx
    while (pos >= 0) {
        if (isWordBoundary(original, pos)) return true
        pos = lower.indexOf(token, pos + 1)
    }
    return false
}

private fun isWordBoundary(text: String, index: Int): Boolean {
    if (index == 0) return true
    val prev = text[index - 1]
    val curr = text[index]
    if (!prev.isLetterOrDigit()) return true
    if (prev.isLowerCase() && curr.isUpperCase()) return true
    if (prev.isDigit() != curr.isDigit()) return true
    if (ChinesePinyin.isCjk(curr) != ChinesePinyin.isCjk(prev)) return true
    return false
}

/**
 * 有界子序列模糊匹配：兼顾缩写首字母（`gh` -> `GitHub`、`gce` -> `Google Cloud Engine`）
 * 与紧凑跳字（`gthb` -> `GitHub`、`路器` -> `路由器`），同时避免在长文本中产生误匹配。
 */
private fun subsequenceScore(
    original: String,
    lower: String,
    token: String,
    allowBoundaryInitials: Boolean
): Int {
    val n = lower.length
    val m = token.length
    if (m < 2 || m > n) return 0

    var best = 0

    // 模式 A：仅命中词边界/驼峰首字母（如 `gc` -> `Google Cloud`, `gh` -> `GitHub`）
    if (allowBoundaryInitials) {
        val boundaryScore = matchBoundaryInitials(original, lower, token)
        if (boundaryScore > best) best = boundaryScore
    }

    // 模式 B：紧凑子序列扫描（每个字符与前一个匹配字符间隔受控，防止长字符串随机误命中）
    val maxGap = if (m == 2) 2 else 4
    val maxSpan = if (m == 2) 4 else m * 3

    for (start in 0..(n - m)) {
        if (lower[start] != token[0]) continue

        if (m == 2) {
            val endLimit = minOf(n - 1, start + maxSpan - 1)
            for (end in (start + 1)..endLimit) {
                if (lower[end] == token[1]) {
                    val gap = end - start - 1
                    val bothBoundaries = isWordBoundary(original, start) && isWordBoundary(original, end)
                    val score = scoreSubsequenceHit(
                        start = start,
                        span = end - start + 1,
                        tokenLen = 2,
                        boundaryHits = (if (isWordBoundary(original, start)) 1 else 0) +
                            (if (isWordBoundary(original, end)) 1 else 0),
                        consecutiveHits = if (gap == 0) 1 else 0,
                        allBoundaries = bothBoundaries
                    )
                    if (score > best) best = score
                }
            }
            continue
        }

        var prev = start
        var matched = true
        var boundaryHits = if (isWordBoundary(original, start)) 1 else 0
        var consecutiveHits = 0

        for (ti in 1 until m) {
            val target = token[ti]
            val searchLimit = minOf(n - 1, prev + maxGap + 1)
            var chosen = -1
            var boundaryChoice = -1
            for (ci in (prev + 1)..searchLimit) {
                if (lower[ci] == target) {
                    if (chosen == -1) chosen = ci
                    if (isWordBoundary(original, ci)) {
                        boundaryChoice = ci
                        break
                    }
                }
            }
            val nextIdx = if (boundaryChoice != -1) boundaryChoice else chosen
            if (nextIdx == -1) {
                matched = false
                break
            }
            if (nextIdx == prev + 1) consecutiveHits++
            if (isWordBoundary(original, nextIdx)) boundaryHits++
            prev = nextIdx
        }

        val span = prev - start + 1
        if (matched && span <= maxSpan) {
            val score = scoreSubsequenceHit(
                start = start,
                span = span,
                tokenLen = m,
                boundaryHits = boundaryHits,
                consecutiveHits = consecutiveHits,
                allBoundaries = boundaryHits == m
            )
            if (score > best) best = score
        }
    }

    return best
}

private fun matchBoundaryInitials(original: String, lower: String, token: String): Int {
    val boundaries = IntArray(lower.length)
    var bCount = 0
    for (i in lower.indices) {
        if (isWordBoundary(original, i) && lower[i].isLetterOrDigit()) {
            boundaries[bCount++] = i
        }
    }
    if (bCount < token.length) return 0

    val m = token.length
    var best = 0
    for (startBi in 0..(bCount - m)) {
        if (lower[boundaries[startBi]] != token[0]) continue
        var bi = startBi
        var matched = true
        var skippedBoundaries = 0
        for (ti in 1 until m) {
            var found = -1
            val lookEnd = minOf(bCount - 1, bi + 3) // 最多跳过 2 个词边界
            for (nextBi in (bi + 1)..lookEnd) {
                if (lower[boundaries[nextBi]] == token[ti]) {
                    found = nextBi
                    break
                }
            }
            if (found == -1) {
                matched = false
                break
            }
            skippedBoundaries += (found - bi - 1)
            bi = found
        }
        if (matched) {
            val startBonus = if (boundaries[startBi] == 0) 40 else 0
            val score = (520 + startBonus - skippedBoundaries * 25).coerceAtLeast(420)
            if (score > best) best = score
        }
    }
    return best
}

private fun scoreSubsequenceHit(
    start: Int,
    span: Int,
    tokenLen: Int,
    boundaryHits: Int,
    consecutiveHits: Int,
    allBoundaries: Boolean
): Int {
    val startBonus = if (start == 0) 35 else 0
    val boundaryBonus = boundaryHits * 20 + if (allBoundaries) 30 else 0
    val consecutiveBonus = consecutiveHits * 15
    val gapPenalty = ((span - tokenLen) * 12).coerceAtMost(90)
    return (420 + startBonus + boundaryBonus + consecutiveBonus - gapPenalty).coerceAtLeast(360)
}

/**
 * 拼写容错匹配（Optimal String Alignment / Damerau-Levenshtein 距离）。
 * - 英文/数字：长度 >= 4 允许 1 次编辑，长度 >= 7 允许 2 次编辑
 * - 含中文：长度 >= 3 允许 1 次编辑（如「路由起」->「路由器」），长度 >= 6 允许 2 次编辑
 */
private fun typoMatchScore(lower: String, token: String): Int {
    val hasCjk = ChinesePinyin.containsCjk(token)
    val maxDist = when {
        hasCjk && token.length >= 6 -> 2
        hasCjk && token.length >= 3 -> 1
        !hasCjk && token.length >= 7 -> 2
        !hasCjk && token.length >= 4 -> 1
        else -> return 0
    }

    var bestDist = maxDist + 1

    // 1) 与整段较短文本比较（覆盖中文短标题无空格的情况，如「路由器」vs「路由起」）
    if (lower.length <= token.length + maxDist + 2) {
        val d = boundedOsaDistance(token, lower, maxDist)
        if (d < bestDist) bestDist = d
    }

    // 2) 与每个分词段（及长词的等长前缀）比较
    if (bestDist > 1) {
        val parts = lower.split(WORD_SPLIT_REGEX)
        for (part in parts) {
            if (part.isEmpty()) continue
            val dFull = boundedOsaDistance(token, part, minOf(maxDist, bestDist - 1))
            if (dFull < bestDist) bestDist = dFull

            if (part.length > token.length + 1) {
                val prefixLen = minOf(part.length, token.length)
                val dPrefix = boundedOsaDistance(
                    token,
                    part.substring(0, prefixLen),
                    minOf(maxDist, bestDist - 1)
                )
                if (dPrefix < bestDist) bestDist = dPrefix
            }
            if (bestDist == 1) break
        }
    }

    if (bestDist > maxDist) return 0
    return when (bestDist) {
        1 -> 340
        2 -> 250
        else -> 0
    }
}

/**
 * 有界 Optimal String Alignment 距离（支持插入、删除、替换、相邻字符互换）。
 * 超过 [maxDist] 时提前终止并返回 `maxDist + 1`。
 */
internal fun boundedOsaDistance(a: String, b: String, maxDist: Int): Int {
    if (maxDist < 0) return 1
    val n = a.length
    val m = b.length
    if (abs(n - m) > maxDist) return maxDist + 1
    if (n == 0) return m
    if (m == 0) return n

    var prevPrev = IntArray(m + 1)
    var prev = IntArray(m + 1) { it }
    var curr = IntArray(m + 1)

    for (i in 1..n) {
        curr[0] = i
        var rowMin = i
        val ai = a[i - 1]
        for (j in 1..m) {
            val bj = b[j - 1]
            val cost = if (ai == bj) 0 else 1
            var value = minOf(
                prev[j] + 1,       // 删除
                curr[j - 1] + 1,   // 插入
                prev[j - 1] + cost // 替换
            )
            if (i > 1 && j > 1 && ai == b[j - 2] && a[i - 2] == bj) {
                value = minOf(value, prevPrev[j - 2] + 1) // 相邻交换
            }
            curr[j] = value
            if (value < rowMin) rowMin = value
        }
        if (rowMin > maxDist) return maxDist + 1
        val tmp = prevPrev
        prevPrev = prev
        prev = curr
        curr = tmp
    }
    return prev[m]
}
