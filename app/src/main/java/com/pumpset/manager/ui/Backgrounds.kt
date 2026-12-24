package com.pumpset.manager.ui

import android.content.ComponentCallbacks2
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.pumpset.manager.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The 16 per-screen backgrounds, stored as 720x1280 WebP (about 40-90 KB each) to keep the APK and memory small. */
enum class Bg(@DrawableRes val res: Int) {
    SPLASH(R.drawable.bg_splash),
    DASHBOARD(R.drawable.bg_dashboard),
    CUSTOMER_PROFILE(R.drawable.bg_customer_profile),
    LIVE_TIMER(R.drawable.bg_live_timer),
    TIME_CALCULATOR(R.drawable.bg_time_calculator),
    BILL_INVOICE(R.drawable.bg_bill_invoice),
    REPORTS(R.drawable.bg_reports),
    SETTINGS(R.drawable.bg_settings),
    CUSTOMER_LIST(R.drawable.bg_customer_list),
    OIL_EXPENSES(R.drawable.bg_oil_expenses),
    PAYMENT_HISTORY(R.drawable.bg_payment_history),
    ADD_CUSTOMER(R.drawable.bg_add_customer),
    ADD_PUMP_RECORD(R.drawable.bg_add_pump_record),
    BACKUP_RESTORE(R.drawable.bg_backup_restore),
    ABOUT(R.drawable.bg_about),
    EMPTY_STATE(R.drawable.bg_empty_state),
}

/**
 * Decodes backgrounds off the main thread and keeps the most recent ones in memory, limited by their size in bytes
 * (not by their number), so a phone with a small heap keeps fewer of them.
 *
 * [lowMemory] decodes as RGB_565 (2 bytes per pixel instead of 4). The wallpapers are soft photographic scenes under
 * a readability scrim, so the colour banding of 565 is not visible there. A screen that is still waiting for its image
 * shows a gradient, so navigation never blocks. Android's trim-memory callbacks empty the cache.
 */
class BackgroundCache(private val context: Context) {
    private val maxBytes = (Runtime.getRuntime().maxMemory() / 16L).coerceIn(MIN_CACHE_BYTES, MAX_CACHE_BYTES).toInt()
    private val cache = object : LruCache<Long, ImageBitmap>(maxBytes) {
        override fun sizeOf(key: Long, value: ImageBitmap): Int = value.asAndroidBitmap().allocationByteCount
    }

    suspend fun load(res: Int, lowMemory: Boolean = false): ImageBitmap? = withContext(Dispatchers.IO) {
        val key = res.toLong() * 2L + (if (lowMemory) 1L else 0L)
        synchronized(cache) {
            // Entries decoded at the other quality are dead weight after the user changes the performance mode.
            cache.snapshot().keys.filter { (it and 1L) != (key and 1L) }.forEach { cache.remove(it) }
            cache.get(key)
        }?.let { return@withContext it }
        val options = BitmapFactory.Options().apply {
            inPreferredConfig = if (lowMemory) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888
        }
        val decoded = try {
            BitmapFactory.decodeResource(context.resources, res, options)?.asImageBitmap()
        } catch (e: OutOfMemoryError) {
            // Give the cache back and let the screen keep its gradient rather than crash.
            synchronized(cache) { cache.evictAll() }
            null
        }
        if (decoded != null) synchronized(cache) { cache.put(key, decoded) }
        decoded
    }

    /** Called from Application.onTrimMemory: the UI is hidden or the system is short on memory. */
    fun onTrimMemory(level: Int) {
        synchronized(cache) {
            when {
                level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> cache.evictAll()
                level >= TRIM_RUNNING_LOW -> cache.trimToSize(maxBytes / 2)
            }
        }
    }

    private companion object {
        const val MIN_CACHE_BYTES = 8L * 1024 * 1024
        const val MAX_CACHE_BYTES = 24L * 1024 * 1024
        /** ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW (deprecated constant, same value on every release). */
        const val TRIM_RUNNING_LOW = 10
    }
}

@Composable
fun rememberBackground(bg: Bg): State<ImageBitmap?> {
    val cache = LocalContainer.current.backgrounds
    val lowMemory = LocalPerfProfile.current.lowMemoryImages
    return produceState<ImageBitmap?>(initialValue = null, bg, lowMemory) { value = cache.load(bg.res, lowMemory) }
}
