package com.codigigo.miki.core.wiki

/** 위키 경로 정규화, 슬러그 생성, log.md 병합 등 플랫폼 중립 유틸리티 */
object WikiUtils {
    val SYSTEM_FILES: Set<String> = setOf("index.md", "log.md", "SCHEMA.md", "purpose.md", "overview.md", "README.md")

    /** 위키 루트 밖으로 나가지 못하도록 경로 정리. 잘못된 경로면 null. */
    fun sanitize(path: String): String? {
        val p = path.trim().replace('\\', '/').trim('/')
        if (p.isEmpty() || p.split('/').any { it.isBlank() || it == "." || it == ".." || it.startsWith(".") }) return null
        return p
    }

    /** 제목을 안전한 파일 슬러그로 변환 (한글/영문/숫자 보존) */
    fun slugify(s: String): String {
        val sb = StringBuilder()
        var lastDash = true
        for (c in s.lowercase()) {
            if (c.isLetterOrDigit()) {
                sb.append(c)
                lastDash = false
            } else if (!lastDash) {
                sb.append('-')
                lastDash = true
            }
        }
        val base = sb.toString().trim('-').take(60).trim('-')
        return base.ifEmpty { "page" }
    }

    /**
     * 두 작업 기록(log.md)을 합침: 원격 머리말 + 양쪽 항목(중복 제거)을 시각 순으로 정렬.
     * 항목은 "## [YYYY-MM-DD HH:mm] ..." 로 시작하는 블록.
     */
    fun mergeLogs(remote: String, local: String): String {
        fun split(t: String): Pair<String, List<String>> {
            val norm = t.replace("\r\n", "\n")
            val lines = norm.split('\n')
            val headLines = ArrayList<String>()
            val entries = ArrayList<String>()
            var cur: StringBuilder? = null
            for (line in lines) {
                if (line.startsWith("## [")) {
                    cur?.let { entries.add(it.toString().trimEnd()) }
                    cur = StringBuilder(line)
                } else if (cur != null) {
                    cur.append('\n').append(line)
                } else {
                    headLines.add(line)
                }
            }
            cur?.let { entries.add(it.toString().trimEnd()) }
            return headLines.joinToString("\n") to entries
        }
        val (rHead, rEntries) = split(remote)
        val (_, lEntries) = split(local)
        val seen = rEntries.toHashSet()
        val extra = lEntries.filter { it !in seen }
        if (extra.isEmpty()) return remote
        fun ts(e: String): String {
            val start = e.indexOf('[')
            val end = e.indexOf(']')
            return if (start >= 0 && end > start) e.substring(start + 1, end) else ""
        }
        val all = (rEntries.map { 0 to it } + extra.map { 1 to it }).withIndex()
            .sortedWith(compareBy({ ts(it.value.second) }, { it.index }))
            .map { it.value.second }
        return rHead.trimEnd() + "\n\n" + all.joinToString("\n\n") + "\n"
    }
}
