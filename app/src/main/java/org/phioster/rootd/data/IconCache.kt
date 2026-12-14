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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import java.nio.ByteBuffer
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.phioster.rootd.core.AppEntry
import org.phioster.rootd.core.averageColor
import org.phioster.rootd.core.iconMask

/**
 * A rendered app icon. [monochrome] = [bitmap] is an alpha mask, the app's monochrome layer or one derived
 * from its colour icon (only its alpha counts);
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

    /**
     * Bumped whenever entries are evicted; icon composables read it, so icons already on screen
     * (the dock) reload too.
     */
    var generation by mutableIntStateOf(0)
        private set

    /** Drops both variants of every icon of [packageName] (app installed, updated or removed). */
    fun evict(packageName: String) {
        val stale = cache.snapshot().keys.filter { it.substringAfter(':').substringBefore('/') == packageName }
        stale.forEach { cache.remove(it) }
        if (stale.isNotEmpty()) generation++
    }

    /**
     * Whether the cache is below 90 % of its budget. The warm-up stops there, so it never evicts icons that
     * are on screen. An ALPHA_8 mask at 48 dp is about 20 KB at density 3 (200 of them about 4 MB); the
     * budget (1/16 of the heap, 4 to 64 MB) holds that; full-colour icons take four times as much.
     */
    fun hasRoom(): Boolean = cache.size() < cache.maxSize() / 10 * 9

    private fun cacheKey(app: AppEntry, preferMonochrome: Boolean) = (if (preferMonochrome) "m:" else "c:") + app.key

    /** Already rendered icon, without waiting; lets cells show it in their first frame. */
    fun peek(app: AppEntry, preferMonochrome: Boolean): AppIcon? = cache.get(cacheKey(app, preferMonochrome))

    /**
     * The icon of [app], rendered off the main thread; null when there is none. With [preferMonochrome]
     * the monochrome layer of an adaptive icon (API 33+) is used where the app has one, else a mask derived
     * from the colour icon; full colour only if that fails, or without [preferMonochrome].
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
                val mask = mono ?: if (preferMonochrome) derivedMaskOf(drawable) else null
                mask?.let { AppIcon(it.asImageBitmap(), monochrome = true) }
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
        // Only the alpha counts (it is tinted at draw time), so keep a quarter of the memory.
        val mask = bitmap.extractAlpha()
        bitmap.recycle()
        mask.takeIf { it.hasVisiblePixel() } ?: run { mask.recycle(); null }
    }.onFailure { Log.w(TAG, "monochrome layer failed", it) }.getOrNull()

    /**
     * For an icon without a monochrome layer: an ALPHA_8 mask derived from its colours ([iconMask]), or null
     * on any failure (the caller then keeps the colour icon). Adaptive icons give their foreground layer
     * (cropped like the monochrome layer) plus the average colour of their background layer; any other
     * icon is rendered whole, without a background.
     */
    private fun derivedMaskOf(drawable: Drawable): Bitmap? = runCatching {
        val adaptive = drawable as? AdaptiveIconDrawable
        val pixels: IntArray
        val background: Int?
        if (adaptive != null) {
            val foreground = adaptive.foreground ?: return@runCatching null
            pixels = renderLayer(foreground)
            background = adaptive.background?.let { averageColor(renderLayer(it)) }
        } else {
            pixels = render(drawable, 0)
            background = null
        }
        val alpha = iconMask(pixels, sizePx, sizePx, background)
        val mask = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ALPHA_8)
        // One byte per pixel; rows may be padded, so copy them to the bitmap's own row length.
        val rowBytes = mask.rowBytes
        val bytes = if (rowBytes == sizePx) alpha else ByteArray(rowBytes * sizePx).also { padded ->
            for (y in 0 until sizePx) System.arraycopy(alpha, y * sizePx, padded, y * rowBytes, sizePx)
        }
        mask.copyPixelsFromBuffer(ByteBuffer.wrap(bytes))
        mask
    }.onFailure { Log.w(TAG, "derived mask failed", it) }.getOrNull()

    /** An adaptive layer, cropped to its inner 66 of 108 dp like [monochromeOf]. */
    private fun renderLayer(layer: Drawable): IntArray {
        val canvasPx = sizePx * FULL_DP / GLYPH_DP
        return render(layer.mutate(), ((canvasPx - sizePx) / 2f).roundToInt())
    }

    /** [drawable] drawn into a [sizePx] square, its bounds grown by [inset] on every side; unpremultiplied ARGB. */
    private fun render(drawable: Drawable, inset: Int): IntArray {
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val old = drawable.copyBounds()
        try {
            drawable.setBounds(-inset, -inset, sizePx + inset, sizePx + inset)
            drawable.draw(Canvas(bitmap))
        } finally {
            drawable.bounds = old
        }
        val pixels = IntArray(sizePx * sizePx)
        bitmap.getPixels(pixels, 0, sizePx, 0, 0, sizePx, sizePx)
        bitmap.recycle()
        return pixels
    }

    /** Scans row by row with one small buffer and stops at the first pixel that is not fully transparent. */
    private fun Bitmap.hasVisiblePixel(): Boolean {
        val row = IntArray(width)
        for (y in 0 until height) {
            getPixels(row, 0, width, 0, y, width, 1)
            for (p in row) if ((p ushr 24) != 0) return true
        }
        return false
    }

    private companion object {
        const val TAG = "IconCache"
        const val FULL_DP = 108f
        const val GLYPH_DP = 66f
    }
}
