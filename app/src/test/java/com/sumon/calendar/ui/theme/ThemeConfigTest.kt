package com.sumon.calendar.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeConfigTest {

    @Test
    fun `all color palette presets have their own strings and previews`() {
        assertEquals(7, ColorPalettePreset.entries.size)

        ColorPalettePreset.entries.forEach { preset ->
            assertTrue("${preset.name} needs a title", preset.titleRes != 0)
            assertTrue("${preset.name} needs a subtitle", preset.subtitleRes != 0)
            assertNotEquals("${preset.name} reuses its title as subtitle", preset.titleRes, preset.subtitleRes)
            assertNotEquals(Color.Unspecified, preset.previewAccent)
            assertNotEquals(Color.Unspecified, preset.previewLightBackground)
            assertNotEquals(Color.Unspecified, preset.previewDarkBackground)
        }
        // Every preset names itself.
        assertEquals(ColorPalettePreset.entries.size, ColorPalettePreset.entries.map { it.titleRes }.toSet().size)
        assertEquals(ColorPalettePreset.entries.size, ColorPalettePreset.entries.map { it.subtitleRes }.toSet().size)
    }

    @Test
    fun `fallback to dynamic preset on invalid name`() {
        assertEquals(ColorPalettePreset.DYNAMIC, ColorPalettePreset.fromNameOrDefault(null))
        assertEquals(ColorPalettePreset.DYNAMIC, ColorPalettePreset.fromNameOrDefault("unknown_preset"))
        assertEquals(ColorPalettePreset.CATPPUCCIN, ColorPalettePreset.fromNameOrDefault("CATPPUCCIN"))
        assertEquals(ColorPalettePreset.NORDIC, ColorPalettePreset.fromNameOrDefault("nordic"))
        assertEquals(ColorPalettePreset.EVERFOREST, ColorPalettePreset.fromNameOrDefault("everforest"))
        assertEquals(ColorPalettePreset.TOKYO_NIGHT, ColorPalettePreset.fromNameOrDefault("TOKYO_NIGHT"))
        assertEquals(ColorPalettePreset.ROSE_PINE, ColorPalettePreset.fromNameOrDefault("rose_pine"))
        assertEquals(ColorPalettePreset.WARM_PAPER, ColorPalettePreset.fromNameOrDefault("warm_paper"))
    }

    @Test
    fun `theme modes has expected 4 options`() {
        val modes = ThemeMode.entries.map { it.name }
        assertEquals(listOf("SYSTEM", "LIGHT", "DARK", "OLED"), modes)
        ThemeMode.entries.forEach { mode ->
            assertTrue(mode.titleRes != 0)
        }
        assertEquals(ThemeMode.entries.size, ThemeMode.entries.map { it.titleRes }.toSet().size)
    }
}
