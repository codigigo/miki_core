package com.codigigo.miki.core.wiki

import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 지식 그래프 (Android/Web 공통).
 * - 노드: 지식 페이지 (원본·시스템 파일 제외)
 * - 간선: 본문의 [[위키링크]] 와 frontmatter `related:` 목록
 */
@Serializable
data class KnowledgeGraph(val nodes: List<Node>, val edges: List<Edge>) {
    @Serializable
    data class Node(
        val path: String,
        val title: String,
        val category: String,
        val degree: Int,
        val summary: String = "",
        val sources: Int = 0,
        val type: String = "",
        val label: String = title,
    )

    @Serializable
    enum class EdgeKind { WIKI_LINK, RELATED }

    @Serializable
    data class Edge(val a: Int, val b: Int, val kind: EdgeKind = EdgeKind.WIKI_LINK)

    val isEmpty get() = nodes.isEmpty()

    val categories: List<String> by lazy {
        nodes.groupingBy { it.category }.eachCount().entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key }).map { it.key }
    }

    val neighbors: List<Set<Int>> by lazy {
        val n = List(nodes.size) { HashSet<Int>() }
        edges.forEach { n[it.a].add(it.b); n[it.b].add(it.a) }
        n
    }

    fun indexOf(path: String) = nodes.indexOfFirst { it.path == path }

    val maxDegree: Int by lazy { max(1, nodes.maxOfOrNull { it.degree } ?: 1) }

    fun filter(category: String?): KnowledgeGraph =
        if (category == null) this else subgraph(nodes.indices.filter { nodes[it].category == category })

    fun ego(path: String): KnowledgeGraph {
        val i = indexOf(path); if (i < 0) return KnowledgeGraph(emptyList(), emptyList())
        return subgraph((neighbors[i] + i).sorted())
    }

    fun subgraph(keep: List<Int>): KnowledgeGraph {
        val map = keep.withIndex().associate { (newI, oldI) -> oldI to newI }
        val e = edges.mapNotNull { ed -> val a = map[ed.a]; val b = map[ed.b]; if (a != null && b != null) Edge(a, b, ed.kind) else null }
        val deg = IntArray(keep.size); e.forEach { deg[it.a]++; deg[it.b]++ }
        return KnowledgeGraph(keep.mapIndexed { i, o -> nodes[o].copy(degree = deg[i]) }, e)
    }

    fun secondHopNeighbors(i: Int): Set<Int> {
        val direct = neighbors.getOrNull(i) ?: return emptySet()
        val out = HashSet<Int>()
        for (nb in direct) {
            for (n2 in neighbors[nb]) {
                if (n2 != i && n2 !in direct) out.add(n2)
            }
        }
        return out
    }

    fun search(query: String, limit: Int = 6): List<Int> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        return nodes.indices.filter {
            nodes[it].title.lowercase().contains(q) || nodes[it].label.lowercase().contains(q) || nodes[it].path.lowercase().contains(q)
        }.sortedWith(compareBy<Int> { if (nodes[it].title.lowercase().startsWith(q)) 0 else 1 }.thenByDescending { nodes[it].degree }.thenBy { nodes[it].title })
            .take(limit)
    }

    companion object {
        const val ROOT_CATEGORY = "기타"

        fun categoryOf(p: WikiPage): String =
            p.frontmatter["category"]?.trim()?.takeIf { it.isNotEmpty() } ?: p.folder.substringBefore('/').ifBlank { ROOT_CATEGORY }

        fun compactLabel(title: String, explicit: String? = null): String {
            val base = explicit?.trim()?.takeIf { it.isNotEmpty() }
                ?: title.trim().substringBefore(" — ").substringBefore(" - ").substringBefore(": ").substringBefore(" (").trim()
            return if (base.length <= 14) base else base.take(13).trimEnd() + "…"
        }

        fun build(pages: List<WikiPage>): KnowledgeGraph {
            val content = pages.filter(DashboardStats::isContent).distinctBy { it.path }.sortedBy { it.path }
            val idx = DashboardStats.Companion.LinkIndex(content)
            val pos = content.withIndex().associate { it.value.path to it.index }
            val edgeMap = LinkedHashMap<Pair<Int, Int>, EdgeKind>()
            content.forEachIndexed { i, p ->
                p.wikiLinks.forEach { l ->
                    val j = idx.resolve(l)?.let { pos[it.path] } ?: return@forEach
                    if (j != i) edgeMap[min(i, j) to max(i, j)] = EdgeKind.WIKI_LINK
                }
                Frontmatter.list(p.frontmatter["related"]).forEach { raw ->
                    val l = raw.removePrefix("[[").removeSuffix("]]")
                    val j = idx.resolve(l)?.let { pos[it.path] } ?: return@forEach
                    if (j != i) {
                        val key = min(i, j) to max(i, j)
                        if (key !in edgeMap) edgeMap[key] = EdgeKind.RELATED
                    }
                }
            }
            val edges = edgeMap.entries.map { (k, kind) -> Edge(k.first, k.second, kind) }
            val deg = IntArray(content.size); edges.forEach { deg[it.a]++; deg[it.b]++ }
            val nodes = content.mapIndexed { i, p ->
                val explicit = p.frontmatter["label"] ?: p.frontmatter["keyword"]
                Node(p.path, p.title, categoryOf(p), deg[i], p.summary, p.sources.size, p.type, compactLabel(p.title, explicit))
            }
            return KnowledgeGraph(nodes, edges)
        }
    }
}

/**
 * 결정적 force-directed 배치 (Fruchterman–Reingold + 카테고리 클러스터링).
 * 좌표는 [-1, 1] 범위로 정규화되며 Android(JVM)와 Web(JS)에서 동일한 배치를 생성합니다.
 */
object GraphLayout {
    internal var CLUSTER_PULL = 0.35
    internal var SPACING = 1.1
    internal var CROSS_REPEL = 2.0
    internal var GRAVITY = 0.15
    internal var ANCHOR = 0.5
    internal var RING = 0.7
    internal var K_SCALE = 1.3
    internal var AXIS_FILL = 1.4

    fun iterationsFor(n: Int): Int = when {
        n <= 1 -> 0
        n <= 60 -> 300
        n <= 200 -> 200
        n <= 500 -> 120
        n <= 1500 -> 50
        else -> 20
    }

    private fun hash01(s: String, salt: Int): Double {
        var h = 1125899906842597L + salt
        s.forEach { h = 31 * h + it.code }
        h = h xor (h ushr 33); h *= -0x61c8864680b583ebL; h = h xor (h ushr 29)
        return ((h ushr 11).toDouble() / (1L shl 53).toDouble())
    }

    fun radial(g: KnowledgeGraph, center: String): FloatArray {
        val n = g.nodes.size
        val out = FloatArray(2 * n)
        val c = g.indexOf(center)
        if (c < 0) return layout(g)
        val cats = g.categories
        val others = (0 until n).filter { it != c }
            .sortedWith(compareBy<Int>({ cats.indexOf(g.nodes[it].category) }, { -g.nodes[it].degree }, { g.nodes[it].title }))
        val m = others.size
        val rings = if (m > 16) 2 else 1
        others.forEachIndexed { k, i ->
            val t = 2 * PI * k / max(1, m) - PI / 2
            val r = if (rings == 2 && k % 2 == 1) 0.5 else 0.78
            out[2 * i] = (r * cos(t)).toFloat(); out[2 * i + 1] = (r * sin(t)).toFloat()
        }
        return out
    }

    fun layout(g: KnowledgeGraph, iterations: Int = iterationsFor(g.nodes.size), isActive: () -> Boolean = { true }): FloatArray {
        val n = g.nodes.size
        val out = FloatArray(2 * n)
        if (n <= 1) return out
        val cats = g.categories
        val kc = cats.size
        val cat = IntArray(n) { cats.indexOf(g.nodes[it].category) }
        val counts = IntArray(kc).also { c -> cat.forEach { c[it]++ } }
        val clustered = kc > 1
        val ring = if (clustered) RING else 0.0
        val cross = Array(kc) { IntArray(kc) }
        for (e in g.edges) { val ca = cat[e.a]; val cb = cat[e.b]; if (ca != cb) { cross[ca][cb]++; cross[cb][ca]++ } }
        val order = arrayListOf(0)
        while (order.size < kc) {
            val last = order.last()
            val next = (0 until kc).filter { it !in order }.maxWith(compareBy<Int> { cross[last][it] }.thenBy { -it })
            order.add(next)
        }
        val slot = IntArray(kc).also { sl -> order.forEachIndexed { pos, c -> sl[c] = pos } }
        val ccx = DoubleArray(kc) { ring * cos(2 * PI * slot[it] / kc - PI / 2) }
        val ccy = DoubleArray(kc) { ring * sin(2 * PI * slot[it] / kc - PI / 2) }
        val x = DoubleArray(n); val y = DoubleArray(n)
        for (i in 0 until n) {
            val spread = if (clustered) 0.55 * sqrt(counts[cat[i]].toDouble() / n) + 0.05 else 1.0
            val r = spread * sqrt(0.05 + 0.95 * hash01(g.nodes[i].path, 1))
            val t = 2 * PI * hash01(g.nodes[i].path, 2)
            x[i] = ccx[cat[i]] + r * cos(t); y[i] = ccy[cat[i]] + r * sin(t)
        }
        val k = K_SCALE * sqrt(4.0 / n)
        val k2 = k * k
        val dx = DoubleArray(n); val dy = DoubleArray(n)
        val mx = DoubleArray(kc); val my = DoubleArray(kc)
        var temp = 0.2
        val cool = if (iterations > 0) temp / (iterations + 1) else 0.0
        for (it in 0 until iterations) {
            if (!isActive()) break
            dx.fill(0.0); dy.fill(0.0)
            for (i in 0 until n) for (j in i + 1 until n) {
                var ddx = x[i] - x[j]; var ddy = y[i] - y[j]
                var d2 = ddx * ddx + ddy * ddy
                if (d2 < 1e-9) {
                    ddx = 1e-3 * (1 + (i % 7)); ddy = 1e-3 * (1 + (j % 5)); d2 = ddx * ddx + ddy * ddy
                }
                val f = k2 / d2 * (if (cat[i] != cat[j]) CROSS_REPEL else 1.0)
                dx[i] += ddx * f; dy[i] += ddy * f
                dx[j] -= ddx * f; dy[j] -= ddy * f
            }
            for (e in g.edges) {
                val ddx = x[e.a] - x[e.b]; val ddy = y[e.a] - y[e.b]
                val d = sqrt(ddx * ddx + ddy * ddy)
                if (d < 1e-9) continue
                val f = d / k * (if (cat[e.a] == cat[e.b]) 1.0 else 0.25)
                dx[e.a] -= ddx * f; dy[e.a] -= ddy * f
                dx[e.b] += ddx * f; dy[e.b] += ddy * f
            }
            mx.fill(0.0); my.fill(0.0)
            for (i in 0 until n) { mx[cat[i]] += x[i]; my[cat[i]] += y[i] }
            for (c in 0 until kc) { mx[c] /= max(1, counts[c]); my[c] /= max(1, counts[c]) }
            for (i in 0 until n) {
                if (clustered) {
                    val ex = x[i] - mx[cat[i]]; val ey = y[i] - my[cat[i]]
                    val f = sqrt(ex * ex + ey * ey) / k * CLUSTER_PULL
                    dx[i] -= ex * f; dy[i] -= ey * f
                    dx[i] -= (mx[cat[i]] - ccx[cat[i]]) * ANCHOR; dy[i] -= (my[cat[i]] - ccy[cat[i]]) * ANCHOR
                }
                val gc = if (clustered) GRAVITY else 0.6
                dx[i] -= x[i] * gc * k; dy[i] -= y[i] * gc * k
                val d = sqrt(dx[i] * dx[i] + dy[i] * dy[i])
                if (d > 1e-12 && d.isFinite()) {
                    val s = min(d, temp) / d
                    x[i] += dx[i] * s; y[i] += dy[i] * s
                }
                if (!x[i].isFinite()) x[i] = 0.0
                if (!y[i].isFinite()) y[i] = 0.0
            }
            temp -= cool
        }
        if (n <= 1500) {
            val md = g.maxDegree.toDouble()
            val sz = DoubleArray(n) { 0.5 + 1.0 * sqrt(g.nodes[it].degree / md) }
            repeat(if (iterations > 0) 24 else 0) {
                if (!isActive()) return@repeat
                var moved = false
                for (i in 0 until n) for (j in i + 1 until n) {
                    val ddx = x[i] - x[j]; val ddy = y[i] - y[j]; val d2 = ddx * ddx + ddy * ddy
                    val minD = SPACING * k * (sz[i] + sz[j]) / 2
                    if (d2 >= minD * minD) continue
                    val d = sqrt(d2)
                    val ux = if (d > 1e-9) ddx / d else 1.0; val uy = if (d > 1e-9) ddy / d else 0.0
                    val push = (minD - d) / 2
                    x[i] += ux * push; y[i] += uy * push; x[j] -= ux * push; y[j] -= uy * push
                    moved = true
                }
                if (!moved) return@repeat
            }
        }
        val cx = x.average(); val cy = y.average()
        val absX = DoubleArray(n); val absY = DoubleArray(n)
        for (i in 0 until n) { x[i] -= cx; y[i] -= cy; absX[i] = abs(x[i]); absY[i] = abs(y[i]) }
        absX.sort(); absY.sort()
        fun pct(a: DoubleArray) = max(1e-9, if (n >= 50) a[((n - 1) * 0.98).toInt()] else a[n - 1])
        val m = max(pct(absX), pct(absY))
        val nx = max(pct(absX), m / AXIS_FILL); val ny = max(pct(absY), m / AXIS_FILL)
        for (i in 0 until n) {
            out[2 * i] = (x[i] / nx).toFloat().coerceIn(-1f, 1f)
            out[2 * i + 1] = (y[i] / ny).toFloat().coerceIn(-1f, 1f)
        }
        return out
    }
}
