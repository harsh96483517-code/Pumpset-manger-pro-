package com.pumpset.manager

import android.app.Application
import com.pumpset.manager.data.PumpDb
import com.pumpset.manager.data.Repository
import com.pumpset.manager.ui.BackgroundCache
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
}
