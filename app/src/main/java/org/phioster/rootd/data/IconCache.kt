package org.phioster.rootd.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.os.Process
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.phioster.rootd.core.AppEntry

/** App icons rendered at 48 dp, kept in memory (LRU, about 1/16 of the heap). */
class IconCache(context: Context) {
    private val appContext = context.applicationContext
    private val launcherApps = appContext.getSystemService(LauncherApps::class.java)
    private val sizePx = (48 * appContext.resources.displayMetrics.density).roundToInt().coerceAtLeast(1)

    private val cache = object : LruCache<String, ImageBitmap>(
        (Runtime.getRuntime().maxMemory() / 16).coerceIn(4L shl 20, 64L shl 20).toInt()
    ) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = value.asAndroidBitmap().byteCount
    }

    /** Already rendered icon, without waiting; lets list rows show it in their first frame. */
    fun peek(app: AppEntry): ImageBitmap? = cache.get(app.key)

    suspend fun icon(app: AppEntry): ImageBitmap? {
        cache.get(app.key)?.let { return it }
        return withContext(Dispatchers.IO) {
            runCatching {
                val intent = Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_LAUNCHER)
                    .setComponent(ComponentName(app.packageName, app.activityName))
                val info = launcherApps.resolveActivity(intent, Process.myUserHandle()) ?: return@runCatching null
                val drawable = info.getIcon(appContext.resources.displayMetrics.densityDpi)
                drawable.toBitmap(sizePx, sizePx).asImageBitmap()
            }.getOrNull()?.also { cache.put(app.key, it) }
        }
    }
}
