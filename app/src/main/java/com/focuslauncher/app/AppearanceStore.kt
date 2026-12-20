package com.focuslauncher.app

import android.content.Context

private const val PREFS_NAME = "focus_launcher_prefs"
private const val KEY_STYLE = "appearance_style"
private const val KEY_BACKGROUND = "appearance_background"
private const val KEY_RING_MODE = "appearance_ring_mode"

/** Overall look of the launcher: fonts, clock and outline treatment. */
enum class LauncherStyle(val title: String) {
    SOFT("Soft"),
    DOT_MATRIX("Dot matrix"),
    MONO("Mono"),
    SERIF("Serif"),
    STACK("Stack"),
}

/** What sits behind the launcher. [argb] is unused for [WALLPAPER]. */
enum class BackgroundChoice(val title: String, val argb: Long) {
    BLACK("Black", 0xFF000000),
    WALLPAPER("Wallpaper", 0xFF000000),
    CHARCOAL("Charcoal", 0xFF141414),
    MIDNIGHT("Midnight", 0xFF0A0F1F),
    FOREST("Forest", 0xFF0A1712),
    PLUM("Plum", 0xFF170D18),
}

/** What each circle on the ring shows. */
enum class RingMode(val title: String) {
    ICONS("Icons"),
    ICONS_AND_NAMES("Icons + names"),
    LETTERS("Letters"),
}

data class Appearance(
    val style: LauncherStyle = LauncherStyle.SOFT,
    val background: BackgroundChoice = BackgroundChoice.BLACK,
    val ringMode: RingMode = RingMode.ICONS,
)

object AppearanceStore {
    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun get(context: Context): Appearance {
        val p = prefs(context)
        return Appearance(
            style = p.getString(KEY_STYLE, null)
                ?.let { runCatching { LauncherStyle.valueOf(it) }.getOrNull() } ?: LauncherStyle.SOFT,
            background = p.getString(KEY_BACKGROUND, null)
                ?.let { runCatching { BackgroundChoice.valueOf(it) }.getOrNull() } ?: BackgroundChoice.BLACK,
            ringMode = p.getString(KEY_RING_MODE, null)
                ?.let { runCatching { RingMode.valueOf(it) }.getOrNull() } ?: RingMode.ICONS,
        )
    }

    fun set(context: Context, appearance: Appearance) {
        prefs(context).edit()
            .putString(KEY_STYLE, appearance.style.name)
            .putString(KEY_BACKGROUND, appearance.background.name)
            .putString(KEY_RING_MODE, appearance.ringMode.name)
            .apply()
    }
}
