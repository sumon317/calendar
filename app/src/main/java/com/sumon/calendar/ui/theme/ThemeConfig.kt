package com.sumon.calendar.ui.theme

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.Color
import com.sumon.calendar.R

enum class ThemeMode(
    @StringRes val titleRes: Int,
) {
    SYSTEM(R.string.theme_mode_system),
    LIGHT(R.string.theme_mode_light),
    DARK(R.string.theme_mode_dark),
    OLED(R.string.theme_mode_oled),
}

enum class ColorPalettePreset(
    @StringRes val titleRes: Int,
    @StringRes val subtitleRes: Int,
    val previewAccent: Color,
    val previewLightBackground: Color,
    val previewDarkBackground: Color,
) {
    DYNAMIC(
        titleRes = R.string.palette_dynamic,
        subtitleRes = R.string.palette_dynamic_desc,
        previewAccent = Color(0xFF4458C7),
        previewLightBackground = Color(0xFFF4F5FB),
        previewDarkBackground = Color(0xFF1B1B1F),
    ),
    NORDIC(
        titleRes = R.string.palette_nordic,
        subtitleRes = R.string.palette_nordic_desc,
        previewAccent = Color(0xFF88C0D0),
        previewLightBackground = Color(0xFFECEFF4),
        previewDarkBackground = Color(0xFF2E3440),
    ),
    CATPPUCCIN(
        titleRes = R.string.palette_catppuccin,
        subtitleRes = R.string.palette_catppuccin_desc,
        previewAccent = Color(0xFFCBA6F7),
        previewLightBackground = Color(0xFFEFF1F5),
        previewDarkBackground = Color(0xFF1E1E2E),
    ),
    EVERFOREST(
        titleRes = R.string.palette_everforest,
        subtitleRes = R.string.palette_everforest_desc,
        previewAccent = Color(0xFFA7C080),
        previewLightBackground = Color(0xFFFDF6E3),
        previewDarkBackground = Color(0xFF272E33),
    ),
    TOKYO_NIGHT(
        titleRes = R.string.palette_tokyo_night,
        subtitleRes = R.string.palette_tokyo_night_desc,
        previewAccent = Color(0xFF7AA2F7),
        previewLightBackground = Color(0xFFF2F3F7),
        previewDarkBackground = Color(0xFF1A1B26),
    ),
    ROSE_PINE(
        titleRes = R.string.palette_rose_pine,
        subtitleRes = R.string.palette_rose_pine_desc,
        previewAccent = Color(0xFFEBBCBA),
        previewLightBackground = Color(0xFFFAF4ED),
        previewDarkBackground = Color(0xFF191724),
    ),
    WARM_PAPER(
        titleRes = R.string.palette_warm_paper,
        subtitleRes = R.string.palette_warm_paper_desc,
        previewAccent = Color(0xFFE28766),
        previewLightBackground = Color(0xFFF7F5F0),
        previewDarkBackground = Color(0xFF1F1D1B),
    );

    companion object {
        fun fromNameOrDefault(name: String?): ColorPalettePreset {
            return entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: DYNAMIC
        }
    }
}
