package com.codigigo.miki.core.wiki

import kotlinx.serialization.Serializable

/** 위키 마크다운 파일 하나. [path] 는 위키 루트 기준 상대 경로 (예: "기술/kotlin-coroutines.md"). */
@Serializable
data class WikiPage(
    val path: String,
    val frontmatter: Map<String, String>,
    val body: String,
    val raw: String,
) {
    val fileName: String get() = path.substringAfterLast('/')
    val slug: String get() = fileName.removeSuffix(".md")
    val folder: String get() = if (path.contains('/')) path.substringBeforeLast('/') else ""
    val title: String get() = frontmatter["title"]?.takeIf { it.isNotBlank() }
        ?: H1_RE.find(body)?.groupValues?.get(1)?.trim()
        ?: slug
    val summary: String get() = frontmatter["summary"].orEmpty()
    val type: String get() = frontmatter["type"].orEmpty()
    val tags: List<String> get() = Frontmatter.list(frontmatter["tags"])
    val sources: List<String> get() = Frontmatter.list(frontmatter["sources"])
    val isRaw: Boolean get() = path.startsWith("raw/")
    val isSystem: Boolean get() = path in WikiUtils.SYSTEM_FILES
    val wikiLinks: List<String> get() = WIKILINK.findAll(body).map { it.groupValues[1].substringBefore('|').trim() }.toList()

    companion object {
        val WIKILINK = Regex("\\[\\[([^\\]]+)\\]\\]")
        private val H1_RE = Regex("^#\\s+(.+)$", RegexOption.MULTILINE)

        fun parse(path: String, raw: String): WikiPage {
            val (fm, body) = Frontmatter.split(raw)
            return WikiPage(path, fm, body, raw)
        }
    }
}

/** 단순 YAML frontmatter 파서 및 직렬화기 (key: value, 리스트는 [a, b] 또는 블록 리스트). */
object Frontmatter {
    private val KEY_RE = Regex("^([A-Za-z0-9_\\-]+):\\s*(.*)$")

    fun split(text: String): Pair<Map<String, String>, String> {
        val t = text.replace("\r\n", "\n")
        if (!t.startsWith("---\n")) return emptyMap<String, String>() to t
        val end = t.indexOf("\n---", 4)
        if (end < 0) return emptyMap<String, String>() to t
        val header = t.substring(4, end)
        val bodyStart = t.indexOf('\n', end + 4).let { if (it < 0) t.length else it + 1 }
        val map = LinkedHashMap<String, String>()
        var lastKey: String? = null
        for (line in header.lines()) {
            if (line.isBlank()) continue
            val m = KEY_RE.find(line)
            if (m != null) {
                lastKey = m.groupValues[1]
                map[lastKey] = unquote(m.groupValues[2].trim())
            } else if (lastKey != null && line.trimStart().startsWith("- ")) {
                val item = unquote(line.trimStart().removePrefix("- ").trim())
                val cur = map[lastKey].orEmpty().removePrefix("[").removeSuffix("]").trim()
                map[lastKey] = "[" + (if (cur.isEmpty()) item else "$cur, $item") + "]"
            }
        }
        return map to t.substring(bodyStart)
    }

    fun list(v: String?): List<String> {
        if (v.isNullOrBlank()) return emptyList()
        val inner = v.trim().removePrefix("[").removeSuffix("]")
        val items = mutableListOf<String>()
        val cur = StringBuilder()
        var quote: Char? = null
        var esc = false
        for (c in inner) {
            if (esc) { cur.append(c); esc = false; continue }
            if (c == '\\' && quote == '"') { cur.append(c); esc = true; continue }
            if (quote != null) {
                cur.append(c)
                if (c == quote) quote = null
            } else when (c) {
                '"', '\'' -> { quote = c; cur.append(c) }
                ',' -> {
                    val item = unquote(cur.toString().trim())
                    if (item.isNotEmpty()) items.add(item)
                    cur.setLength(0)
                }
                else -> cur.append(c)
            }
        }
        val tail = unquote(cur.toString().trim())
        if (tail.isNotEmpty()) items.add(tail)
        return items
    }

    private fun unquote(s: String): String {
        if (s.length >= 2 && s.startsWith('"') && s.endsWith('"')) {
            return s.substring(1, s.length - 1).replace("\\\"", "\"").replace("\\\\", "\\")
        }
        return s.removeSurrounding("'")
    }

    fun quote(s: String): String {
        val clean = s.replace("\n", " ").trim()
        return if (clean.any { it in ":#[]{},\"'&*!|>%@`" } || clean.isEmpty()) "\"" + clean.replace("\"", "\\\"") + "\"" else clean
    }

    fun build(fields: List<Pair<String, String>>): String = buildString {
        append("---\n")
        fields.forEach { (k, v) -> append(k).append(": ").append(v).append('\n') }
        append("---\n")
    }

    fun listValue(items: List<String>): String = items.joinToString(", ", "[", "]") { quote(it) }
}
