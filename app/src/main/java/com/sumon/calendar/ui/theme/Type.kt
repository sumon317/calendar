package com.sumon.calendar.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import com.sumon.calendar.data.settings.FontChoice

/** Platform typefaces; no fonts are bundled. */
fun fontFamilyFor(choice: FontChoice): FontFamily = when (choice) {
    FontChoice.System -> FontFamily.Default
    FontChoice.Serif -> FontFamily.Serif
    FontChoice.Monospace -> FontFamily.Monospace
    FontChoice.Cursive -> FontFamily.Cursive
    FontChoice.Condensed -> FontFamily(
        android.graphics.Typeface.create("sans-serif-condensed", android.graphics.Typeface.NORMAL),
    )
}

private fun TextStyle.withFamily(family: FontFamily): TextStyle = copy(fontFamily = family)

/** The default type scale with every role moved to [family]. */
fun typographyFor(choice: FontChoice): Typography {
    if (choice == FontChoice.System) return Typography()
    val family = fontFamilyFor(choice)
    val base = Typography()
    return Typography(
        displayLarge = base.displayLarge.withFamily(family),
        displayMedium = base.displayMedium.withFamily(family),
        displaySmall = base.displaySmall.withFamily(family),
        headlineLarge = base.headlineLarge.withFamily(family),
        headlineMedium = base.headlineMedium.withFamily(family),
        headlineSmall = base.headlineSmall.withFamily(family),
        titleLarge = base.titleLarge.withFamily(family),
        titleMedium = base.titleMedium.withFamily(family),
        titleSmall = base.titleSmall.withFamily(family),
        bodyLarge = base.bodyLarge.withFamily(family),
        bodyMedium = base.bodyMedium.withFamily(family),
        bodySmall = base.bodySmall.withFamily(family),
        labelLarge = base.labelLarge.withFamily(family),
        labelMedium = base.labelMedium.withFamily(family),
        labelSmall = base.labelSmall.withFamily(family),
    )
}
