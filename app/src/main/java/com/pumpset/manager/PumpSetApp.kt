package com.pumpset.manager

import android.app.Application
import com.pumpset.manager.data.PumpDb
import com.pumpset.manager.data.Repository
import com.pumpset.manager.ui.BackgroundCache
import com.pumpset.manager.ui.PerfController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

/** Process-wide singletons: the database repository and the decoded-background cache. */
class AppContainer(app: Application) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val repo = Repository(PumpDb(app), File(app.filesDir, "auto-backups"))
    val backgrounds = BackgroundCache(app)
    val perf = PerfController(app)

    init {
        scope.launch { repo.load() }
    }
}

class PumpSetApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }

    /** Decoded wallpapers are cheap to decode again, so they are the first thing given back when memory is short. */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (::container.isInitialized) container.backgrounds.onTrimMemory(level)
    }
}
