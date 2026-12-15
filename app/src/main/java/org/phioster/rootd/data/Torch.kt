package org.phioster.rootd.data

import android.content.Context
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.util.Log
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit

/**
 * `:torch` (spec 7.17): the flash LED on or off through [CameraManager.setTorchMode], which needs no camera
 * permission. The camera with a flash unit (back-facing first) is looked up once; the LED's current state comes from
 * a [CameraManager.TorchCallback] registered at the first use (Android reports the state right after registering).
 * Created by the owner's first `:torch` only. Call [toggle] off the main thread; it never throws.
 */
class Torch(context: Context) {
    private val manager: CameraManager? = context.applicationContext.getSystemService(CameraManager::class.java)
    private val lock = Any()
    private var looked = false
    private var cameraId: String? = null
    @Volatile private var on: Boolean? = null
    private val firstState = CountDownLatch(1)

    private val callback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(id: String, enabled: Boolean) {
            if (id == cameraId) { on = enabled; firstState.countDown() }
        }
        override fun onTorchModeUnavailable(id: String) {
            if (id == cameraId) firstState.countDown()
        }
    }

    /** Switches the LED to the other state; null when done, else `no flashlight` or `flashlight busy`. */
    fun toggle(): String? = synchronized(lock) {
        try {
            val m = manager ?: return NO_FLASH
            if (!looked) {
                cameraId = findFlash(m)
                if (cameraId != null) {
                    m.registerTorchCallback(Executor { it.run() }, callback)
                    firstState.await(FIRST_STATE_MS, TimeUnit.MILLISECONDS)
                }
                looked = true // only once all of it worked; a failure above looks again next time
            }
            val id = cameraId ?: return NO_FLASH
            m.setTorchMode(id, on != true)
            null
        } catch (e: CameraAccessException) {
            Log.w(TAG, "torch: camera busy (${e.reason})")
            BUSY
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "torch: ${e.javaClass.name}")
            NO_FLASH
        } catch (t: Throwable) {
            Log.w(TAG, "torch: ${t.javaClass.name}")
            BUSY
        }
    }

    private fun findFlash(m: CameraManager): String? {
        val withFlash = m.cameraIdList.filter { id ->
            runCatching { m.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }.getOrDefault(false)
        }
        return withFlash.firstOrNull { id ->
            runCatching { m.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK }
                .getOrDefault(false)
        } ?: withFlash.firstOrNull()
    }

    private companion object {
        const val TAG = "Torch"
        const val NO_FLASH = "no flashlight"
        const val BUSY = "flashlight busy"
        const val FIRST_STATE_MS = 300L
    }
}
