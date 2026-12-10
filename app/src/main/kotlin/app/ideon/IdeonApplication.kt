package app.ideon

import android.app.Application
import app.ideon.core.storage.IdeonRepository
import app.ideon.update.AppUpdater

class AppContainer(application: Application) {
    val repository: IdeonRepository = IdeonRepository(application)
    val updater: AppUpdater = AppUpdater(application)
}

class IdeonApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
