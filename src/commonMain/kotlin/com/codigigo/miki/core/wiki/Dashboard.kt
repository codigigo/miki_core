package com.codigigo.miki.core.wiki

import kotlinx.serialization.Serializable

/** 홈 대시보드 '지식 성장' 카드에 쓰는 실제 위키 통계 (플랫폼 중립) */
@Serializable
data class DashboardStats(
    val pageCount: Int,
    val linkCount: Int,
    val sourceCount: Int,
    val weekPages: Int,
    val weekSources: Int,
    val sparkline: List<Int>,
    val breakdown: List<BreakdownItem>,
    val recent: List<Recent>,
) {
    @Serializable
    data class BreakdownItem(val label: String, val count: Int)

    @Serializable
    data class Recent(val path: String, val title: String, val time: Long, val isRaw: Boolean, val isNew: Boolean)

    val isEmpty get() = pageCount == 0 && sourceCount == 0

    companion object {
        const val DAY = 24L * 60 * 60 * 1000

        val TYPE_LABELS = linkedMapOf(
            "url" to "웹", "youtube" to "유튜브", "text" to "메모", "voice" to "음성", "audio" to "오디오", "document" to "문서",
        )

        /** 그레고리력 날짜(yyyy-MM-dd [HH:mm]) → UTC epoch ms (KMP 순수 구현) */
        internal fun parseIsoDate(s: String?, tzOffsetMs: Long = 0L): Long? {
            if (s.isNullOrBlank()) return null
            val m = Regex("^(\\d{4})-(\\d{2})-(\\d{2})(?:[ T](\\d{2}):?(\\d{2}))?").find(s.trim()) ?: return null
            val y = m.groupValues[1].toIntOrNull() ?: return null
            val mo = m.groupValues[2].toIntOrNull()?.takeIf { it in 1..12 } ?: return null
            val d = m.groupValues[3].toIntOrNull()?.takeIf { it in 1..31 } ?: return null
            val hh = m.groupValues[4].toIntOrNull()?.takeIf { it in 0..23 } ?: 0
            val mm = m.groupValues[5].toIntOrNull()?.takeIf { it in 0..59 } ?: 0
            // Civil-from-days 역공식 (Howard Hinnant)
            val yr = if (mo <= 2) y - 1 else y
            val era = (if (yr >= 0) yr else yr - 399) / 400
            val yoe = yr - era * 400
            val doy = (153 * (mo + (if (mo > 2) -3 else 9)) + 2) / 5 + d - 1
            val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
            val days = era.toLong() * 146097L + doe.toLong() - 719468L
            return days * DAY + hh * 3600_000L + mm * 60_000L - tzOffsetMs
        }

        fun createdAt(p: WikiPage, mtime: Long, tzOffsetMs: Long = 0L): Long =
            parseIsoDate(p.frontmatter["captured"], tzOffsetMs)
                ?: parseIsoDate(p.frontmatter["created"], tzOffsetMs)
                ?: Regex("^(\\d{4}-\\d{2}-\\d{2})-(\\d{4})").find(p.fileName)?.let { m ->
                    parseIsoDate("${m.groupValues[1]} ${m.groupValues[2]}", tzOffsetMs)
                }
                ?: mtime

        fun isContent(p: WikiPage) = !p.isRaw && !p.isSystem && p.type != "raw"

        class LinkIndex(pages: List<WikiPage>) {
            private val byPath = pages.associateBy { it.path.removeSuffix(".md").lowercase() }
            private val bySlug = pages.groupBy { it.slug.lowercase() }.mapValues { it.value.first() }
            private val byTitle = pages.groupBy { it.title.lowercase() }.mapValues { it.value.first() }
            fun resolve(link: String): WikiPage? {
                val key = link.substringBefore('|').substringBefore('#').trim().removeSuffix(".md").lowercase()
                return byPath[key] ?: bySlug[key] ?: byTitle[key]
            }
        }

        fun links(pages: List<WikiPage>): Set<Pair<String, String>> {
            val content = pages.filter(::isContent)
            val idx = LinkIndex(content)
            val out = HashSet<Pair<String, String>>()
            content.forEach { a ->
                a.wikiLinks.forEach { l ->
                    val b = idx.resolve(l) ?: return@forEach
                    if (b.path != a.path) out.add(if (a.path < b.path) a.path to b.path else b.path to a.path)
                }
            }
            return out
        }

        fun compute(pages: List<WikiPage>, mtimes: Map<String, Long>, now: Long, tzOffsetMs: Long = 0L): DashboardStats {
            val content = pages.filter(::isContent)
            val raw = pages.filter { it.isRaw }
            val created = pages.associate { it.path to createdAt(it, mtimes[it.path] ?: 0L, tzOffsetMs) }
            val weekAgo = now - 7 * DAY
            val todayEnd = ((now + tzOffsetMs) / DAY + 1) * DAY - tzOffsetMs
            val spark = (27 downTo 0).map { d ->
                val end = todayEnd - d * DAY
                content.count { (created[it.path] ?: 0L) < end }
            }
            val breakdown = raw.groupingBy { it.frontmatter["source_type"].orEmpty().lowercase().ifBlank { "text" } }
                .eachCount()
                .map { (k, v) -> (TYPE_LABELS[k] ?: k) to v }
                .groupBy({ it.first }, { it.second }).map { BreakdownItem(it.key, it.value.sum()) }
                .sortedWith(compareByDescending<BreakdownItem> { it.count }.thenBy { it.label })
            val recent = (content + raw)
                .map { p ->
                    val t = maxOf(mtimes[p.path] ?: 0L, created[p.path] ?: 0L)
                    Recent(p.path, p.title, t, p.isRaw, isNew = (created[p.path] ?: 0L) >= weekAgo)
                }
                .sortedWith(compareByDescending<Recent> { it.time }.thenBy { it.path })
                .take(6)
            return DashboardStats(
                pageCount = content.size,
                linkCount = links(pages).size,
                sourceCount = raw.size,
                weekPages = content.count { (created[it.path] ?: 0L) >= weekAgo },
                weekSources = raw.count { (created[it.path] ?: 0L) >= weekAgo },
                sparkline = spark,
                breakdown = breakdown,
                recent = recent,
            )
        }
    }
}

@Serializable
data class Insight(val kind: Kind, val a: WikiPage, val b: WikiPage?, val reason: String) {
    @Serializable
    enum class Kind { SHARED_SOURCE, SHARED_TAGS, ORPHAN }

    val prompt: String
        get() = when {
            b != null -> "「${a.title}」와 「${b.title}」의 공통점과 차이점, 둘을 연결하면 어떤 새로운 통찰이 나오는지 위키를 근거로 정리해 줘."
            else -> "「${a.title}」이 내 위키의 다른 어떤 주제들과 연결될 수 있는지 찾아서 정리해 줘."
        }
}

/** LLM 없이 로컬 위키 구조만으로 '오늘의 연결' 후보를 계산 */
object InsightFinder {
    fun candidates(pages: List<WikiPage>): List<Insight> {
        val content = pages.filter(DashboardStats::isContent).sortedBy { it.path }
        if (content.isEmpty()) return emptyList()
        val linked = DashboardStats.links(pages)
        fun isLinked(a: WikiPage, b: WikiPage) = (if (a.path < b.path) a.path to b.path else b.path to a.path) in linked
        val out = ArrayList<Insight>()
        for (i in content.indices) {
            val a = content[i]
            val aSrc = a.sources.toSet()
            val aTags = a.tags.map { it.lowercase() }.toSet()
            for (j in i + 1 until content.size) {
                val b = content[j]
                if (isLinked(a, b)) continue
                val sharedSrc = aSrc.intersect(b.sources.toSet())
                if (sharedSrc.isNotEmpty()) {
                    out.add(Insight(Insight.Kind.SHARED_SOURCE, a, b, "같은 원본 자료에서 나왔지만 아직 서로 연결되지 않았어요."))
                    continue
                }
                val sharedTags = aTags.intersect(b.tags.map { it.lowercase() }.toSet())
                if (sharedTags.isNotEmpty()) {
                    out.add(Insight(Insight.Kind.SHARED_TAGS, a, b, "공통 태그(#${sharedTags.first()})를 갖고 있지만 아직 이어지지 않았어요."))
                }
            }
        }
        val degree = HashMap<String, Int>()
        linked.forEach { (a, b) -> degree[a] = (degree[a] ?: 0) + 1; degree[b] = (degree[b] ?: 0) + 1 }
        content.filter { (degree[it.path] ?: 0) == 0 }.forEach { p ->
            out.add(Insight(Insight.Kind.ORPHAN, p, null, "아직 다른 페이지와 연결되지 않은 고립된 페이지예요."))
        }
        return out
    }

    fun pick(pages: List<WikiPage>, now: Long): Insight? {
        val list = candidates(pages)
        if (list.isEmpty()) return null
        val day = (now / DashboardStats.DAY).toInt()
        return list[((day % list.size) + list.size) % list.size]
    }
}
