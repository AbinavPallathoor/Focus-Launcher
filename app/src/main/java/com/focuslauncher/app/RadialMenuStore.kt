package com.focuslauncher.app

import android.content.Context

private const val PREFS_NAME = "focus_launcher_prefs"
private const val SLOT_SEPARATOR = "|"

/** The single home dot holds up to this many apps. */
const val MAX_DOT_APPS = 12

// The old two-dial layout (6 + 6 slots). Only read now, to migrate into the single dot list,
// and left in place so nothing is lost if an older build is ever reinstalled.
private const val LEGACY_SLOTS_PER_GROUP = 6
private const val LEGACY_GROUP_BOTTOM = 0
private const val LEGACY_GROUP_UPPER = 1
private fun legacyKey(group: Int) = "radial_group_${group}_slots"

private const val KEY_DOT_APPS = "dot_apps_v2"

private const val KEY_VERTICAL_OFFSET_DP = "radial_dial_vertical_offset_dp"
const val RADIAL_OFFSET_MIN_DP = 0f
const val RADIAL_OFFSET_MAX_DP = 160f
const val RADIAL_OFFSET_DEFAULT_DP = 0f

/**
 * Persists the ordered list of apps on the home dot (app keys, "packageName/activityName",
 * at most [MAX_DOT_APPS]) and how far up the dot is nudged from its default position.
 */
object RadialMenuStore {

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getDotAppKeys(context: Context): List<String> {
        val prefs = prefs(context)
        val raw = prefs.getString(KEY_DOT_APPS, null) ?: return migrateLegacy(context)
        return raw.split(SLOT_SEPARATOR).filter { it.isNotEmpty() }.take(MAX_DOT_APPS)
    }

    fun setDotAppKeys(context: Context, keys: List<String>) {
        val cleaned = keys.filter { it.isNotEmpty() }.distinct().take(MAX_DOT_APPS)
        prefs(context).edit().putString(KEY_DOT_APPS, cleaned.joinToString(SLOT_SEPARATOR)).apply()
    }

    fun addApp(context: Context, appKey: String) {
        setDotAppKeys(context, getDotAppKeys(context) + appKey)
    }

    fun replaceAt(context: Context, index: Int, appKey: String) {
        val keys = getDotAppKeys(context).toMutableList()
        if (index !in keys.indices) return addApp(context, appKey)
        keys.remove(appKey) // moving an app that's already on the dot, not duplicating it
        keys.add(index.coerceAtMost(keys.size), appKey)
        setDotAppKeys(context, keys)
    }

    fun removeAt(context: Context, index: Int) {
        val keys = getDotAppKeys(context).toMutableList()
        if (index in keys.indices) keys.removeAt(index)
        setDotAppKeys(context, keys)
    }

    fun move(context: Context, from: Int, to: Int) {
        val keys = getDotAppKeys(context).toMutableList()
        if (from !in keys.indices || to !in keys.indices) return
        keys.add(to, keys.removeAt(from))
        setDotAppKeys(context, keys)
    }

    /**
     * One-time merge of the two old 6-slot dials into the dot list: the bottom dial's apps
     * first, then the upper dial's, each in slot order, skipping empty slots. Written to the
     * new key immediately so it only ever runs once.
     */
    private fun migrateLegacy(context: Context): List<String> {
        val prefs = prefs(context)
        fun legacySlots(group: Int): List<String> =
            prefs.getString(legacyKey(group), null)
                ?.split(SLOT_SEPARATOR)
                ?.take(LEGACY_SLOTS_PER_GROUP)
                ?.filter { it.isNotEmpty() }
                .orEmpty()
        val merged = (legacySlots(LEGACY_GROUP_BOTTOM) + legacySlots(LEGACY_GROUP_UPPER))
            .distinct()
            .take(MAX_DOT_APPS)
        setDotAppKeys(context, merged)
        return merged
    }

    fun getVerticalOffsetDp(context: Context): Float =
        prefs(context).getFloat(KEY_VERTICAL_OFFSET_DP, RADIAL_OFFSET_DEFAULT_DP)

    fun setVerticalOffsetDp(context: Context, offsetDp: Float) {
        prefs(context).edit().putFloat(KEY_VERTICAL_OFFSET_DP, offsetDp.coerceIn(RADIAL_OFFSET_MIN_DP, RADIAL_OFFSET_MAX_DP)).apply()
    }
}
