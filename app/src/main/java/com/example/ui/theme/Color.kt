package com.example.ui.theme

import androidx.compose.ui.graphics.Color

enum class OrbColorTheme(
    val id: String,
    val displayName: String,
    val dotColor: Color,
    val primaryGlow: Color,
    val secondaryGlow: Color,
    val deepShadow: Color,
    val ambientBgTop: Color,
    val ambientBgMid: Color,
    val ambientBgBottom: Color,
    val accent: Color
) {
    CYBER_NEON(
        id = "CYBER_NEON",
        displayName = "Cyber Neon",
        dotColor = Color(0xFF06B6D4),
        primaryGlow = Color(0xFF22D3EE),
        secondaryGlow = Color(0xFF0284C7),
        deepShadow = Color(0xFF082F49),
        ambientBgTop = Color(0xFF051822),
        ambientBgMid = Color(0xFF062535),
        ambientBgBottom = Color(0xFF030B10),
        accent = Color(0xFF06B6D4)
    ),
    ULTRA_VIOLET(
        id = "ULTRA_VIOLET",
        displayName = "Ultra Violet",
        dotColor = Color(0xFFA855F7),
        primaryGlow = Color(0xFFC084FC),
        secondaryGlow = Color(0xFF7C3AED),
        deepShadow = Color(0xFF2E1065),
        ambientBgTop = Color(0xFF140924),
        ambientBgMid = Color(0xFF1E0D36),
        ambientBgBottom = Color(0xFF090412),
        accent = Color(0xFFA855F7)
    ),
    CRIMSON_FIRE(
        id = "CRIMSON_FIRE",
        displayName = "Crimson Fire",
        dotColor = Color(0xFFEF4444),
        primaryGlow = Color(0xFFF87171),
        secondaryGlow = Color(0xFFDC2626),
        deepShadow = Color(0xFF450A0A),
        ambientBgTop = Color(0xFF1E070A),
        ambientBgMid = Color(0xFF2B0B10),
        ambientBgBottom = Color(0xFF0F0406),
        accent = Color(0xFFEF4444)
    ),
    EMERALD_PULSE(
        id = "EMERALD_PULSE",
        displayName = "Emerald Pulse",
        dotColor = Color(0xFF10B981),
        primaryGlow = Color(0xFF34E8B6),
        secondaryGlow = Color(0xFF059669),
        deepShadow = Color(0xFF063B2C),
        ambientBgTop = Color(0xFF061E16),
        ambientBgMid = Color(0xFF092A20),
        ambientBgBottom = Color(0xFF040F0B),
        accent = Color(0xFF14C88E)
    ),
    SUNSET_GOLD(
        id = "SUNSET_GOLD",
        displayName = "Sunset Gold",
        dotColor = Color(0xFFF59E0B),
        primaryGlow = Color(0xFFFCD34D),
        secondaryGlow = Color(0xFFD97706),
        deepShadow = Color(0xFF451A03),
        ambientBgTop = Color(0xFF1E1304),
        ambientBgMid = Color(0xFF2B1B06),
        ambientBgBottom = Color(0xFF0E0902),
        accent = Color(0xFFF59E0B)
    ),
    STEALTH_ICE(
        id = "STEALTH_ICE",
        displayName = "Stealth Ice",
        dotColor = Color(0xFFCBD5E1),
        primaryGlow = Color(0xFFF1F5F9),
        secondaryGlow = Color(0xFF64748B),
        deepShadow = Color(0xFF1E293B),
        ambientBgTop = Color(0xFF0D131A),
        ambientBgMid = Color(0xFF151E28),
        ambientBgBottom = Color(0xFF06090D),
        accent = Color(0xFF94A3B8)
    );

    companion object {
        fun fromId(raw: String?): OrbColorTheme =
            entries.firstOrNull { it.id == raw || it.name == raw } ?: EMERALD_PULSE
    }
}

val GlassSurface = Color(0xCC121916)
val GlassCardFill = Color(0x14FFFFFF)
val GlassCardFillElevated = Color(0x1FFFFFFF)
val GlassBorder = Color(0x24FFFFFF)
val TextPrimary = Color(0xFFF5F8F6)
val TextSecondary = Color(0xFF9CAFA6)
val TextMuted = Color(0xFF6F827A)
val DangerRed = Color(0xFFF87171)
