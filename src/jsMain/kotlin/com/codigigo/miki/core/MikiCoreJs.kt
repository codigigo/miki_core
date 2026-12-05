@file:OptIn(ExperimentalJsExport::class)

package com.codigigo.miki.core

import com.codigigo.miki.core.llm.CloudModels
import com.codigigo.miki.core.llm.ProviderType
import com.codigigo.miki.core.theme.MikiThemeTokens
import com.codigigo.miki.core.wiki.DashboardStats
import com.codigigo.miki.core.wiki.GraphLayout
import com.codigigo.miki.core.wiki.InsightFinder
import com.codigigo.miki.core.wiki.KnowledgeGraph
import com.codigigo.miki.core.wiki.WikiPage
import com.codigigo.miki.core.wiki.WikiSearch
import com.codigigo.miki.core.wiki.WikiUtils
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.js.ExperimentalJsExport
import kotlin.js.JsExport

private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

@Serializable
private data class RawPageInput(val path: String, val raw: String, val mtime: Long = 0L)

@Serializable
private data class GraphBundle(val graph: KnowledgeGraph, val positions: List<Float>)

/**
 * Web(TypeScript/React) 에서 직접 호출할 수 있는 @JsExport 퍼사드.
 * 복잡한 Kotlin 컬렉션 대신 JSON 직렬화 문자열을 주고받아 번들 크기를 줄이고 TS 타입 호환성을 보장합니다.
 */
@JsExport
object MikiCoreJs {
    fun version(): String = "0.0.1"

    fun sanitizePath(path: String): String? = WikiUtils.sanitize(path)

    fun slugify(title: String): String = WikiUtils.slugify(title)

    fun mergeLogs(remote: String, local: String): String = WikiUtils.mergeLogs(remote, local)

    fun parseWikiPageJson(path: String, raw: String): String =
        json.encodeToString(WikiPage.parse(path, raw))

    fun searchWikiJson(pagesJson: String, query: String, limit: Int = 10): String {
        val inputs = json.decodeFromString<List<RawPageInput>>(pagesJson)
        val pages = inputs.map { WikiPage.parse(it.path, it.raw) }
        return json.encodeToString(WikiSearch.searchWithGraph(pages, query, limit))
    }

    fun buildGraphWithLayoutJson(pagesJson: String): String {
        val inputs = json.decodeFromString<List<RawPageInput>>(pagesJson)
        val pages = inputs.map { WikiPage.parse(it.path, it.raw) }
        val g = KnowledgeGraph.build(pages)
        val pos = GraphLayout.layout(g).toList()
        return json.encodeToString(GraphBundle(g, pos))
    }

    fun computeDashboardJson(pagesJson: String, nowMs: Double, tzOffsetMs: Double = 0.0): String {
        val inputs = json.decodeFromString<List<RawPageInput>>(pagesJson)
        val pages = inputs.map { WikiPage.parse(it.path, it.raw) }
        val mtimes = inputs.associate { it.path to it.mtime }
        return json.encodeToString(DashboardStats.compute(pages, mtimes, nowMs.toLong(), tzOffsetMs.toLong()))
    }

    fun pickInsightJson(pagesJson: String, nowMs: Double): String? {
        val inputs = json.decodeFromString<List<RawPageInput>>(pagesJson)
        val pages = inputs.map { WikiPage.parse(it.path, it.raw) }
        val insight = InsightFinder.pick(pages, nowMs.toLong()) ?: return null
        return json.encodeToString(insight)
    }

    fun modelCandidatesJson(providerName: String): String {
        val p = ProviderType.entries.firstOrNull { it.name.equals(providerName, ignoreCase = true) } ?: ProviderType.GEMINI
        return json.encodeToString(CloudModels.candidates(p))
    }

    fun themePresetsJson(): String = json.encodeToString(MikiThemeTokens.presets)
}
