package com.codigigo.miki.core.llm

import kotlinx.serialization.Serializable

@Serializable
enum class ProviderType(val label: String, val isCloud: Boolean) {
    GROK("Grok (xAI)", true),
    OPENAI("OpenAI", true),
    CLAUDE("Claude (Anthropic)", true),
    GEMINI("Gemini (Google)", true),
    ON_DEVICE("온디바이스 (Gemma 4)", false),
}

@Serializable
data class ChatMessage(val role: Role, val content: String) {
    @Serializable
    enum class Role { USER, ASSISTANT }
}

/**
 * 제공자별 내장 모델 후보 및 최신 버전 판별 규칙 (Android/Web 공통).
 */
object CloudModels {
    fun candidates(p: ProviderType): List<String> = when (p) {
        ProviderType.GROK -> listOf("grok-4.7", "grok-4.6", "grok-4.3", "grok-4.20-0309-non-reasoning")
        ProviderType.OPENAI -> listOf("gpt-6.1-sol", "gpt-6.1-terra", "gpt-6-luna")
        ProviderType.CLAUDE -> listOf("claude-sonnet-5-5", "claude-haiku-5-5", "claude-sonnet-5", "claude-sonnet-4-6")
        ProviderType.GEMINI -> listOf(
            "gemini-3.8-flash", "gemini-3.6-flash", "gemini-3.5-flash",
            "gemini-3.5-flash-lite", "gemini-flash-latest", "gemini-flash-lite-latest",
        )
        ProviderType.ON_DEVICE -> emptyList()
    }

    val openAiTranscribe = listOf("gpt-transcribe", "whisper-1")

    private fun family(p: ProviderType): Regex? = when (p) {
        ProviderType.GROK -> Regex("^grok-(\\d+(?:\\.\\d+)?)$")
        ProviderType.OPENAI -> Regex("^gpt-(\\d+(?:\\.\\d+)?)-sol$")
        ProviderType.CLAUDE -> Regex("^claude-sonnet-(\\d+)(?:-(\\d+))?$")
        ProviderType.GEMINI -> Regex("^gemini-(\\d+(?:\\.\\d+)?)-flash$")
        ProviderType.ON_DEVICE -> null
    }

    private fun version(p: ProviderType, id: String): Double? {
        val m = family(p)?.find(id) ?: return null
        val a = m.groupValues[1]
        val b = m.groupValues.getOrNull(2).orEmpty()
        return (if (b.isNotEmpty()) "$a.$b" else a).toDoubleOrNull()
    }

    fun newerThanBuiltIn(p: ProviderType, listed: List<String>): List<String> {
        val best = candidates(p).mapNotNull { version(p, it) }.maxOrNull() ?: return emptyList()
        return listed.filter { (version(p, it) ?: 0.0) > best }
            .sortedByDescending { version(p, it) }
            .take(2)
    }

    private val NON_CHAT = Regex(
        "(embed|tts|audio|realtime|live|image|imagine|video|transcribe|whisper|moderation|search|dall-e|sora|robotics|computer-use|aqa|veo|lyria|banana|voice|codex|babbage|davinci|instruct)",
        RegexOption.IGNORE_CASE,
    )

    fun chatLikeFromList(p: ProviderType, listed: List<String>): List<String> {
        val prefix = when (p) {
            ProviderType.GROK -> "grok-"; ProviderType.OPENAI -> "gpt-"; ProviderType.CLAUDE -> "claude-"
            ProviderType.GEMINI -> "gemini-"; ProviderType.ON_DEVICE -> return emptyList()
        }
        return listed.filter { it.startsWith(prefix) && !NON_CHAT.containsMatchIn(it) && !it.contains("preview") && !it.contains("exp") }
            .sortedDescending().take(3)
    }
}
