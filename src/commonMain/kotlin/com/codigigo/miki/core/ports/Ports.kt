package com.codigigo.miki.core.ports

import com.codigigo.miki.core.llm.ChatMessage

/** 플랫폼별 위키 파일 저장소 어댑터 (Android: File, Web: IndexedDB) */
interface WikiStorage {
    suspend fun listPaths(): List<String>
    suspend fun readText(path: String): String?
    suspend fun writeText(path: String, content: String)
    suspend fun delete(path: String)
    suspend fun lastModified(path: String): Long
}

/** 플랫폼별 HTTP 어댑터 (Android: OkHttp, Web: fetch) */
interface HttpTransport {
    suspend fun request(
        method: String,
        url: String,
        headers: Map<String, String> = emptyMap(),
        body: String? = null,
    ): HttpResponse
}

data class HttpResponse(
    val status: Int,
    val body: String,
    val headers: Map<String, String> = emptyMap(),
) {
    val isSuccessful: Boolean get() = status in 200..299
}

/** 플랫폼별 LLM 추론 어댑터 (클라우드 API / Android 온디바이스) */
interface LlmTransport {
    val name: String
    val contextCharBudget: Int get() = 120_000
    suspend fun complete(
        system: String,
        messages: List<ChatMessage>,
        maxOutputTokens: Int = 4096,
        temperature: Double = 0.3,
    ): String
}
