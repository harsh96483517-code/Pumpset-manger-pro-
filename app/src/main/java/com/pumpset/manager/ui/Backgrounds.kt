package com.pumpset.manager.ui

import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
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
 * Decodes backgrounds off the main thread and keeps only the three most recent in memory.
 * A screen that is still waiting for its image shows a gradient, so navigation never blocks.
 */
class BackgroundCache(private val context: Context) {
    private val cache = LruCache<Int, ImageBitmap>(3)

    suspend fun load(res: Int): ImageBitmap? = withContext(Dispatchers.IO) {
        synchronized(cache) { cache.get(res) }?.let { return@withContext it }
        val decoded = try {
            BitmapFactory.decodeResource(context.resources, res)?.asImageBitmap()
        } catch (e: OutOfMemoryError) {
            null
        }
        if (decoded != null) synchronized(cache) { cache.put(res, decoded) }
        decoded
    }
}

@Composable
fun rememberBackground(bg: Bg): State<ImageBitmap?> {
    val cache = LocalContainer.current.backgrounds
    return produceState<ImageBitmap?>(initialValue = null, bg) { value = cache.load(bg.res) }
}
