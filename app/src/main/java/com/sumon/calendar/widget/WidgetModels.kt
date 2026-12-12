package com.sumon.calendar.widget

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.sumon.calendar.data.settings.WidgetBackground
import com.sumon.calendar.data.settings.WidgetStyle
import com.sumon.calendar.data.settings.WidgetTextSize
import com.sumon.calendar.data.settings.WidgetTheme
import java.time.LocalDate

/** The nine home-screen widgets, in the order they are listed in the app. */
enum class WidgetKind(val key: String) {
    Agenda("agenda"),
    Month("month"),
    MonthDay("month_day"),
    Today("today"),
    Upcoming("upcoming"),
    WeekStrip("week_strip"),
    Countdown("countdown"),
    Date("date"),
    QuickAdd("quick_add");

    companion object {
        fun fromKey(raw: String?): WidgetKind? = entries.firstOrNull { it.key == raw }
    }
}

/**
 * Per-widget settings, stored in the widget's Glance state. A widget that was
 * never configured uses these defaults.
 */
data class WidgetConfig(
    val background: WidgetBackground = WidgetBackground.Tinted,
    /** 0..1; ignored when the background is transparent. */
    val opacity: Float = 1f,
    val theme: WidgetTheme = WidgetTheme.System,
    /** Empty = every calendar that is enabled in the app. */
    val calendarIds: Set<Long> = emptySet(),
    val textSize: WidgetTextSize = WidgetTextSize.Medium,
    /** How far ahead agenda-style widgets look. */
    val rangeDays: Int = 7,
    val style: WidgetStyle = WidgetStyle.Lines,
    /** Dark text on a transparent background instead of light text. */
    val invertText: Boolean = false,
    /** "next" for the next event, or an event id as text. */
    val countdownTarget: String = COUNTDOWN_NEXT,
    /** Pages the month widgets away from the current month. */
    val monthOffset: Int = 0,
    /** Day shown under the month grid (epoch day); null = today. */
    val selectedEpochDay: Long? = null,
    /** How many events ahead of "next" the countdown widget looks. */
    val countdownSkip: Int = 0,
) {
    fun isDark(systemDark: Boolean): Boolean = when (theme) {
        WidgetTheme.System -> systemDark
        WidgetTheme.Light -> false
        WidgetTheme.Dark -> true
    }

    /** Multiplier applied to every text size. */
    val textScale: Float
        get() = when (textSize) {
            WidgetTextSize.Small -> 0.85f
            WidgetTextSize.Medium -> 1f
            WidgetTextSize.Large -> 1.2f
        }

    val selectedDate: LocalDate?
        get() = selectedEpochDay?.let { LocalDate.ofEpochDay(it) }

    fun writeTo(prefs: MutablePreferences) {
        prefs[Keys.BACKGROUND] = background.key
        prefs[Keys.OPACITY] = opacity.coerceIn(0f, 1f)
        prefs[Keys.THEME] = theme.key
        prefs[Keys.CALENDARS] = calendarIds.joinToString(",")
        prefs[Keys.TEXT_SIZE] = textSize.key
        prefs[Keys.RANGE_DAYS] = rangeDays.coerceIn(1, 31)
        prefs[Keys.STYLE] = style.key
        prefs[Keys.INVERT_TEXT] = invertText
        prefs[Keys.COUNTDOWN_TARGET] = countdownTarget
        // monthOffset, selectedEpochDay and countdownSkip are runtime state, not settings.
    }

    fun palette(context: Context): WidgetPalette = WidgetPalette.of(this, isSystemDark(context), context)

    companion object {
        const val COUNTDOWN_NEXT = "next"
        const val MAX_RANGE_DAYS = 31

        fun fromPrefs(prefs: Preferences): WidgetConfig = WidgetConfig(
            background = WidgetBackground.fromKey(prefs[Keys.BACKGROUND]),
            opacity = (prefs[Keys.OPACITY] ?: 1f).coerceIn(0f, 1f),
            theme = WidgetTheme.fromKey(prefs[Keys.THEME]),
            calendarIds = prefs[Keys.CALENDARS].orEmpty().split(',').mapNotNull { it.toLongOrNull() }.toSet(),
            textSize = WidgetTextSize.fromKey(prefs[Keys.TEXT_SIZE]),
            rangeDays = (prefs[Keys.RANGE_DAYS] ?: 7).coerceIn(1, MAX_RANGE_DAYS),
            style = WidgetStyle.fromKey(prefs[Keys.STYLE]),
            invertText = prefs[Keys.INVERT_TEXT] ?: false,
            countdownTarget = prefs[Keys.COUNTDOWN_TARGET] ?: COUNTDOWN_NEXT,
            monthOffset = prefs[Keys.MONTH_OFFSET] ?: 0,
            selectedEpochDay = prefs[Keys.SELECTED_DAY],
            countdownSkip = (prefs[Keys.COUNTDOWN_SKIP] ?: 0).coerceAtLeast(0),
        )

        fun isSystemDark(context: Context): Boolean =
            (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

        /**
         * Rewrites a configuration into the stored state, keeping the runtime
         * state (month page, selected day). A changed calendar set or range
         * resets the paging so nothing points outside the new data.
         */
        fun applyTo(previous: WidgetConfig, next: WidgetConfig, prefs: MutablePreferences) {
            next.writeTo(prefs)
            if (previous.calendarIds != next.calendarIds) {
                prefs.remove(Keys.MONTH_OFFSET)
                prefs.remove(Keys.SELECTED_DAY)
            }
        }
    }

    object Keys {
        val BACKGROUND = stringPreferencesKey("background")
        val OPACITY = floatPreferencesKey("opacity")
        val THEME = stringPreferencesKey("theme")
        val CALENDARS = stringPreferencesKey("calendars")
        val TEXT_SIZE = stringPreferencesKey("text_size")
        val RANGE_DAYS = intPreferencesKey("range_days")
        val STYLE = stringPreferencesKey("style")
        val INVERT_TEXT = booleanPreferencesKey("invert_text")
        val COUNTDOWN_TARGET = stringPreferencesKey("countdown_target")
        val MONTH_OFFSET = intPreferencesKey("month_offset")
        val SELECTED_DAY = longPreferencesKey("selected_day")
        val COUNTDOWN_SKIP = intPreferencesKey("countdown_skip")
    }
}

/** The colours a widget is drawn with, already resolved for its theme and background style. */
data class WidgetPalette(
    /** Null = nothing drawn behind the content. */
    val background: Color?,
    val onBackground: Color,
    val onBackgroundVariant: Color,
    val accent: Color,
    val onAccent: Color,
    /** Fill of event cards and today's cell. */
    val card: Color,
    val divider: Color,
    val isDark: Boolean,
) {
    companion object {
        private const val ACCENT_LIGHT = 0xFF4458C7
        private const val ACCENT_DARK = 0xFFBAC3FF

        fun of(config: WidgetConfig, systemDark: Boolean, context: Context? = null): WidgetPalette {
            val dark = config.isDark(systemDark)
            val accent = accentColor(context, dark)
            val lightText = Color(0xFF1C1B1F)
            val darkText = Color(0xFFE6E1E5)
            val lightVariant = Color(0xFF55525E)
            val darkVariant = Color(0xFFB4B0BC)

            val base: WidgetPalette = when (config.background) {
                WidgetBackground.Transparent -> {
                    // Text sits on the wallpaper; light text is the default, "invert" flips it.
                    val onBg = if (config.invertText) lightText else Color.White
                    val variant = if (config.invertText) lightVariant else Color(0xFFE2E0E6)
                    WidgetPalette(
                        background = null,
                        onBackground = onBg,
                        onBackgroundVariant = variant,
                        accent = if (config.invertText) accent else Color.White,
                        onAccent = if (config.invertText) Color.White else lightText,
                        card = (if (config.invertText) Color.White else Color.Black).copy(alpha = 0.22f),
                        divider = variant.copy(alpha = 0.35f),
                        isDark = dark,
                    )
                }
                WidgetBackground.Tinted -> WidgetPalette(
                    background = if (dark) Color(0xFF34315C) else Color(0xFFE1DFFF),
                    onBackground = if (dark) Color(0xFFE5DFFF) else Color(0xFF15114F),
                    onBackgroundVariant = if (dark) Color(0xFFBDB6E8) else Color(0xFF4A4678),
                    accent = if (dark) Color(ACCENT_DARK) else Color(0xFF3F4FBF),
                    onAccent = if (dark) Color(0xFF1A2470) else Color.White,
                    card = if (dark) Color(0x33FFFFFF) else Color(0x59FFFFFF),
                    divider = if (dark) Color(0x33FFFFFF) else Color(0x33000000),
                    isDark = dark,
                )
                WidgetBackground.Solid -> WidgetPalette(
                    background = if (dark) Color(0xFF1C1B1F) else Color.White,
                    onBackground = if (dark) darkText else lightText,
                    onBackgroundVariant = if (dark) darkVariant else lightVariant,
                    accent = if (dark) Color(ACCENT_DARK) else Color(ACCENT_LIGHT),
                    onAccent = if (dark) Color(0xFF1A2470) else Color.White,
                    card = if (dark) Color(0xFF2A2930) else Color(0xFFF1F0F6),
                    divider = if (dark) Color(0xFF3A383F) else Color(0xFFE2E0E8),
                    isDark = dark,
                )
            }
            if (config.opacity >= 0.999f) return base
            val alpha = config.opacity.coerceIn(0f, 1f)
            return base.copy(
                background = base.background?.copy(alpha = base.background.alpha * alpha),
                card = base.card.copy(alpha = base.card.alpha * alpha),
            )
        }

        /** Material You accent where the system has one. */
        private fun accentColor(context: Context?, dark: Boolean): Color {
            val fallback = if (dark) Color(ACCENT_DARK) else Color(ACCENT_LIGHT)
            if (context == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return fallback
            val resId = if (dark) android.R.color.system_accent1_200 else android.R.color.system_accent1_600
            return runCatching { Color(context.resources.getColor(resId, context.theme)) }.getOrDefault(fallback)
        }
    }
}

/** A colour as the launcher sees it, for widget preview bitmaps. */
fun Color.toWidgetArgb(): Int = toArgb()
