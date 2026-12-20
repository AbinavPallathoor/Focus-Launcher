package com.focuslauncher.app.ui

import android.content.ComponentName
import android.content.Context
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.core.graphics.drawable.toBitmap
import com.focuslauncher.app.AppInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** App icons, loaded once off the main thread and kept in memory (keyed by app + size). */
object AppIconCache {
    private val cache = LruCache<String, ImageBitmap>(48)

    fun cached(app: AppInfo, sizePx: Int): ImageBitmap? = cache.get("${app.key}@$sizePx")

    suspend fun load(context: Context, app: AppInfo, sizePx: Int): ImageBitmap? {
        cached(app, sizePx)?.let { return it }
        return withContext(Dispatchers.IO) {
            runCatching {
                context.packageManager
                    .getActivityIcon(ComponentName(app.packageName, app.activityName))
                    .toBitmap(sizePx, sizePx)
                    .asImageBitmap()
            }.getOrNull()?.also { cache.put("${app.key}@$sizePx", it) }
        }
    }
}

private val greyscale = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })

/** Warms the cache for [apps] so their icons appear instantly later. */
@Composable
fun PreloadAppIcons(apps: List<AppInfo>, size: Dp) {
    val context = LocalContext.current
    val sizePx = with(LocalDensity.current) { size.roundToPx() }
    LaunchedEffect(apps, sizePx) {
        apps.forEach { AppIconCache.load(context, it, sizePx) }
    }
}

/** The app's icon in black and white; draws nothing until it has loaded. */
@Composable
fun GreyscaleAppIcon(app: AppInfo, size: Dp, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val sizePx = with(LocalDensity.current) { size.roundToPx() }
    val icon by produceState(AppIconCache.cached(app, sizePx), app.key, sizePx) {
        value = AppIconCache.load(context, app, sizePx)
    }
    icon?.let {
        Image(bitmap = it, contentDescription = null, colorFilter = greyscale, modifier = modifier)
    }
}
