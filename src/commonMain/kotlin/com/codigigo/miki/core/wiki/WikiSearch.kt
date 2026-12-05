package com.codigigo.miki.core.wiki

import kotlinx.serialization.Serializable
import kotlin.math.ln

/**
 * BM25 기반 키워드 검색. 한글/한자/가나 토큰은 문자 바이그램으로도 색인하여
 * 조사가 붙은 단어("코루틴은", "코루틴을")도 매칭되도록 합니다.
 */
object WikiSearch {
    @Serializable
    data class Hit(val page: WikiPage, val score: Double)

    private val STOP = setOf(
        "the", "a", "an", "and", "or", "of", "to", "in", "is", "are", "for", "on", "with", "what", "how", "why",
        "이", "그", "저", "것", "수", "등", "및", "에", "의", "를", "을", "은", "는", "가", "도", "로", "으로",
        "뭐", "무엇", "어떻게", "왜", "알려줘", "알려", "줘", "대해", "대한", "있어", "있나", "있는",
    )

    private fun isCjk(c: Char) = c in '\uAC00'..'\uD7A3' || c in '\u3040'..'\u30FF' || c in '\u4E00'..'\u9FFF' || c in '\u3130'..'\u318F'

    private fun splitWords(text: String): List<String> {
        val out = ArrayList<String>()
        val cur = StringBuilder()
        for (c in text.lowercase()) {
            if (c.isLetterOrDigit()) {
                cur.append(c)
            } else if (cur.isNotEmpty()) {
                out.add(cur.toString())
                cur.setLength(0)
            }
        }
        if (cur.isNotEmpty()) out.add(cur.toString())
        return out
    }

    fun tokenize(text: String): List<String> {
        val out = ArrayList<String>()
        for (w in splitWords(text)) {
            if (w in STOP) continue
            if (w.any { isCjk(it) }) {
                if (w.length >= 2) {
                    for (i in 0 until w.length - 1) out.add(w.substring(i, i + 2))
                }
                out.add(w)
            } else if (w.length >= 2) {
                out.add(w)
            }
        }
        return out
    }

    fun search(pages: List<WikiPage>, query: String, limit: Int = 8, includeRaw: Boolean = true): List<Hit> {
        val qTokens = tokenize(query).distinct()
        if (qTokens.isEmpty() || pages.isEmpty()) return emptyList()
        val docs = pages.filter { (includeRaw || !it.isRaw) && it.path != "log.md" && it.path != "index.md" }
        val tokenized = docs.map { p -> tokenize(p.title + " " + p.title + " " + p.tags.joinToString(" ") + " " + p.body) }
        val avgLen = tokenized.map { it.size }.average().takeIf { it > 0 } ?: 1.0
        val df = HashMap<String, Int>()
        tokenized.forEach { toks -> toks.toSet().forEach { df[it] = (df[it] ?: 0) + 1 } }
        val n = docs.size
        val k1 = 1.5
        val b = 0.75
        val hits = docs.mapIndexed { i, page ->
            val toks = tokenized[i]
            val tf = HashMap<String, Int>()
            toks.forEach { tf[it] = (tf[it] ?: 0) + 1 }
            var score = 0.0
            for (q in qTokens) {
                val f = tf[q] ?: continue
                val d = df[q] ?: 0
                val idf = ln(1 + (n - d + 0.5) / (d + 0.5))
                score += idf * (f * (k1 + 1)) / (f + k1 * (1 - b + b * toks.size / avgLen))
            }
            val titleL = page.title.lowercase()
            if (qTokens.any { it.length >= 2 && titleL.contains(it) }) score += 3.0
            if (page.isRaw) score *= 0.6
            Hit(page, score)
        }.filter { it.score > 0 }.sortedByDescending { it.score }
        return hits.take(limit)
    }

    /** 검색 결과 + 링크로 연결된 이웃 페이지까지 확장 */
    fun searchWithGraph(pages: List<WikiPage>, query: String, limit: Int = 8): List<Hit> {
        val base = search(pages, query, limit)
        if (base.isEmpty()) return base
        val byKey = HashMap<String, WikiPage>()
        pages.forEach { p ->
            byKey[p.slug.lowercase()] = p
            byKey[p.path.removeSuffix(".md").lowercase()] = p
            byKey[p.title.lowercase()] = p
        }
        val result = LinkedHashMap<String, Hit>()
        base.forEach { result[it.page.path] = it }
        for (h in base.take(4)) {
            for (link in h.page.wikiLinks) {
                val target = byKey[link.lowercase()] ?: continue
                if (target.path !in result) result[target.path] = Hit(target, h.score * 0.4)
            }
        }
        return result.values.sortedByDescending { it.score }.take(limit)
    }
}
