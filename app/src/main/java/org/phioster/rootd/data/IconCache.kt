package org.phioster.rootd.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Process
import android.util.Log
import android.util.LruCache
import androidx.annotation.RequiresApi
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.phioster.rootd.core.AppEntry

/**
 * A rendered app icon. [monochrome] = [bitmap] is the untinted monochrome layer (only its alpha counts);
 * draw it with `ColorFilter.tint(accent)`, so a palette change needs no reload. Otherwise full colour.
 */
class AppIcon(val bitmap: ImageBitmap, val monochrome: Boolean)

/** App icons rendered at 48 dp, kept in memory (LRU, about 1/16 of the heap). */
class IconCache(context: Context) {
    private val appContext = context.applicationContext
    private val launcherApps = appContext.getSystemService(LauncherApps::class.java)
    private val sizePx = (48 * appContext.resources.displayMetrics.density).roundToInt().coerceAtLeast(1)

    private val cache = object : LruCache<String, AppIcon>(
        (Runtime.getRuntime().maxMemory() / 16).coerceIn(4L shl 20, 64L shl 20).toInt()
    ) {
        override fun sizeOf(key: String, value: AppIcon): Int = value.bitmap.asAndroidBitmap().byteCount
    }

    private fun cacheKey(app: AppEntry, preferMonochrome: Boolean) = (if (preferMonochrome) "m:" else "c:") + app.key

    /** Already rendered icon, without waiting; lets cells show it in their first frame. */
    fun peek(app: AppEntry, preferMonochrome: Boolean): AppIcon? = cache.get(cacheKey(app, preferMonochrome))

    /**
     * The icon of [app], rendered off the main thread; null when there is none. With [preferMonochrome]
     * the monochrome layer of an adaptive icon (API 33+) is used where the app has one, else full colour.
     */
    suspend fun icon(app: AppEntry, preferMonochrome: Boolean): AppIcon? {
        val key = cacheKey(app, preferMonochrome)
        cache.get(key)?.let { return it }
        return withContext(Dispatchers.IO) {
            runCatching {
                val intent = Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_LAUNCHER)
                    .setComponent(ComponentName(app.packageName, app.activityName))
                val info = launcherApps.resolveActivity(intent, Process.myUserHandle()) ?: return@runCatching null
                val drawable = info.getIcon(appContext.resources.displayMetrics.densityDpi)
                val mono = if (preferMonochrome && Build.VERSION.SDK_INT >= 33) monochromeOf(drawable) else null
                mono?.let { AppIcon(it.asImageBitmap(), monochrome = true) }
                    ?: AppIcon(drawable.toBitmap(sizePx, sizePx).asImageBitmap(), monochrome = false)
            }.onFailure { Log.w(TAG, "no icon for ${app.key}", it) }.getOrNull()?.also { cache.put(key, it) }
        }
    }

    /**
     * The monochrome layer as a bitmap, or null (no adaptive icon, no layer, nothing drawn, any failure).
     * The layer is a 108 dp canvas whose glyph lies in the inner 66 dp; only that part is kept, so the
     * glyph fills the bitmap instead of sitting tiny in its middle.
     */
    @RequiresApi(33)
    private fun monochromeOf(drawable: Drawable): Bitmap? = runCatching {
        val layer = (drawable as? AdaptiveIconDrawable)?.monochrome?.mutate() ?: return@runCatching null
        val canvasPx = sizePx * FULL_DP / GLYPH_DP
        val inset = ((canvasPx - sizePx) / 2f).roundToInt()
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        // Explicit bounds: works for layers with zero or odd intrinsic sizes.
        layer.setBounds(-inset, -inset, sizePx + inset, sizePx + inset)
        layer.draw(Canvas(bitmap))
        bitmap.takeIf { it.hasVisiblePixel() } ?: run { bitmap.recycle(); null }
    }.onFailure { Log.w(TAG, "monochrome layer failed", it) }.getOrNull()

    private fun Bitmap.hasVisiblePixel(): Boolean {
        val pixels = IntArray(width * height)
        getPixels(pixels, 0, width, 0, 0, width, height)
        return pixels.any { (it ushr 24) != 0 }
    }

    private companion object {
        const val TAG = "IconCache"
        const val FULL_DP = 108f
        const val GLYPH_DP = 66f
    }
}
