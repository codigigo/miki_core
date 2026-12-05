package com.codigigo.miki.core.theme

import kotlinx.serialization.Serializable

/** Android Compose 와 Web CSS 에서 동일한 컬러 팔레트를 공유하기 위한 테마 토큰 */
@Serializable
data class MikiThemeToken(
    val id: String,
    val displayName: String,
    val englishName: String,
    val isLight: Boolean,
    val background: String,
    val surfaceLow: String,
    val surface: String,
    val surfaceHigh: String,
    val border: String,
    val text: String,
    val textMuted: String,
    val primary: String,
    val secondary: String,
    val emerald: String,
    val amber: String,
    val gradientStart: String,
    val gradientEnd: String,
)

object MikiThemeTokens {
    val presets: List<MikiThemeToken> = listOf(
        MikiThemeToken(
            id = "NOVA_COSMIC", displayName = "노바 코스믹", englishName = "Nova Cosmic", isLight = false,
            background = "#090A0F", surfaceLow = "#10111A", surface = "#141522", surfaceHigh = "#1A1C2C",
            border = "#26283C", text = "#F1F1F8", textMuted = "#B4B7CE",
            primary = "#A78BFA", secondary = "#818CF8", emerald = "#34D399", amber = "#F59E0B",
            gradientStart = "#8B5CF6", gradientEnd = "#4F46E5",
        ),
        MikiThemeToken(
            id = "OBSIDIAN_FOREST", displayName = "옵시디언 포레스트", englishName = "Obsidian Forest", isLight = false,
            background = "#070D0B", surfaceLow = "#0E1714", surface = "#111C18", surfaceHigh = "#15231E",
            border = "#20362E", text = "#ECF7F2", textMuted = "#9DBAB0",
            primary = "#34D399", secondary = "#2DD4BF", emerald = "#34D399", amber = "#F59E0B",
            gradientStart = "#10B981", gradientEnd = "#0D9488",
        ),
        MikiThemeToken(
            id = "MIDNIGHT_OCEAN", displayName = "미드나잇 오션", englishName = "Midnight Ocean", isLight = false,
            background = "#070B14", surfaceLow = "#0E1424", surface = "#121A2E", surfaceHigh = "#17223B",
            border = "#213052", text = "#EEF4FF", textMuted = "#9EB2D4",
            primary = "#60A5FA", secondary = "#38BDF8", emerald = "#34D399", amber = "#FBBF24",
            gradientStart = "#3B82F6", gradientEnd = "#0284C7",
        ),
        MikiThemeToken(
            id = "PAPER_LIGHT", displayName = "페이퍼 라이트", englishName = "Paper Light", isLight = true,
            background = "#F6F5F0", surfaceLow = "#FFFFFF", surface = "#FBFBF8", surfaceHigh = "#EFECE4",
            border = "#E2DFD5", text = "#1A1B25", textMuted = "#64667A",
            primary = "#6D28D9", secondary = "#4F46E5", emerald = "#059669", amber = "#D97706",
            gradientStart = "#7C3AED", gradientEnd = "#4F46E5",
        ),
    )

    fun byId(id: String): MikiThemeToken = presets.firstOrNull { it.id == id } ?: presets.first()
}
