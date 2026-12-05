package com.codigigo.miki.core

import com.codigigo.miki.core.llm.CloudModels
import com.codigigo.miki.core.llm.ProviderType
import com.codigigo.miki.core.theme.MikiThemeTokens
import com.codigigo.miki.core.wiki.DashboardStats
import com.codigigo.miki.core.wiki.Frontmatter
import com.codigigo.miki.core.wiki.GraphLayout
import com.codigigo.miki.core.wiki.InsightFinder
import com.codigigo.miki.core.wiki.KnowledgeGraph
import com.codigigo.miki.core.wiki.WikiPage
import com.codigigo.miki.core.wiki.WikiSearch
import com.codigigo.miki.core.wiki.WikiUtils
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MikiCoreTest {
    private val samplePages = listOf(
        WikiPage.parse(
            "개념/llm-wiki.md",
            """
            ---
            title: "LLM 위키"
            type: concept
            tags: [AI, "지식, 관리"]
            sources: [raw/s1.md]
            created: 2026-12-01
            ---
            # LLM 위키
            [[개념/rag|RAG]] 와 다르게 위키는 지식을 누적합니다.
            """.trimIndent(),
        ),
        WikiPage.parse(
            "개념/rag.md",
            """
            ---
            title: "RAG"
            type: concept
            tags: [AI]
            sources: [raw/s1.md]
            related: [기술/graph]
            created: 2026-12-02
            ---
            # RAG
            검색 증강 생성 기법입니다.
            """.trimIndent(),
        ),
        WikiPage.parse(
            "기술/graph.md",
            """
            ---
            title: "지식 그래프"
            type: concept
            tags: [시각화]
            created: 2026-12-03
            ---
            # 지식 그래프
            노드와 간선으로 관계를 표현합니다.
            """.trimIndent(),
        ),
        WikiPage.parse(
            "raw/2026-12-01-0900-s1.md",
            """
            ---
            title: "원본 자료"
            type: raw
            source_type: url
            captured: "2026-12-01 09:00"
            ---
            원본 본문
            """.trimIndent(),
        ),
    )

    @Test
    fun parseFrontmatterWithQuotedCommaAndEscape() {
        val p = samplePages[0]
        assertEquals("LLM 위키", p.title)
        assertEquals(listOf("AI", "지식, 관리"), p.tags)
        assertEquals(listOf("개념/rag"), p.wikiLinks)
        val quoted = Frontmatter.quote("a: \"b\"")
        val parsed = Frontmatter.split("---\ntitle: $quoted\n---\nbody").first["title"]
        assertEquals("a: \"b\"", parsed)
    }

    @Test
    fun sanitizeAndSlugifyAndMergeLogs() {
        assertEquals("개념/test.md", WikiUtils.sanitize("/개념\\test.md/"))
        assertNull(WikiUtils.sanitize("../secret.md"))
        assertEquals("코루틴-정리-2026", WikiUtils.slugify("코루틴 정리 (2026)!"))
        val merged = WikiUtils.mergeLogs(
            "# log\n\n## [2026-12-01 10:00] ingest | A\n- a\n",
            "# log\n\n## [2026-12-01 09:00] ingest | B\n- b\n\n## [2026-12-01 10:00] ingest | A\n- a\n",
        )
        assertTrue(merged.indexOf("ingest | B") < merged.indexOf("ingest | A"))
    }

    @Test
    fun searchBm25KoreanBigramAndGraphExpansion() {
        val hits = WikiSearch.searchWithGraph(samplePages, "위키 누적")
        assertTrue(hits.isNotEmpty())
        assertEquals("개념/llm-wiki.md", hits.first().page.path)
        assertTrue(hits.any { it.page.path == "개념/rag.md" })
    }

    @Test
    fun knowledgeGraphEdgesSecondHopAndDeterministicLayout() {
        val g = KnowledgeGraph.build(samplePages)
        assertEquals(3, g.nodes.size)
        assertEquals(2, g.edges.size)
        assertTrue(g.edges.any { it.kind == KnowledgeGraph.EdgeKind.WIKI_LINK })
        assertTrue(g.edges.any { it.kind == KnowledgeGraph.EdgeKind.RELATED })
        val llmIdx = g.indexOf("개념/llm-wiki.md")
        val graphIdx = g.indexOf("기술/graph.md")
        assertTrue(graphIdx in g.secondHopNeighbors(llmIdx))

        val pos1 = GraphLayout.layout(g)
        val pos2 = GraphLayout.layout(g)
        assertEquals(pos1.toList(), pos2.toList())
        assertTrue(pos1.all { it in -1f..1f })
    }

    @Test
    fun dashboardStatsAndInsightFinder() {
        val now = DashboardStats.parseIsoDate("2026-12-05 12:00")!!
        val stats = DashboardStats.compute(samplePages, emptyMap(), now)
        assertEquals(3, stats.pageCount)
        assertEquals(1, stats.sourceCount)
        assertEquals(1, stats.linkCount)
        assertEquals(28, stats.sparkline.size)
        assertEquals(3, stats.sparkline.last())
        assertNotNull(InsightFinder.pick(samplePages, now))
    }

    @Test
    fun cloudModelsAndThemeTokens() {
        assertTrue(CloudModels.candidates(ProviderType.GEMINI).isNotEmpty())
        val newer = CloudModels.newerThanBuiltIn(ProviderType.GEMINI, listOf("gemini-4.0-flash", "gemini-3.5-flash"))
        assertEquals(listOf("gemini-4.0-flash"), newer)
        assertEquals("NOVA_COSMIC", MikiThemeTokens.byId("NOVA_COSMIC").id)
    }
}
