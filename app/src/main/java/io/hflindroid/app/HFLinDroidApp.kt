package io.hflindroid.app

import android.app.Application
import io.hflindroid.app.data.StorageRepository
import io.hflindroid.app.engine.QemuRuntime
import io.hflindroid.app.engine.VmSessionManager

class HFLinDroidApp : Application() {
    lateinit var repository: StorageRepository
        private set
    lateinit var runtime: QemuRuntime
        private set
    lateinit var sessionManager: VmSessionManager
        private set

    override fun onCreate() {
        super.onCreate()
        repository = StorageRepository(this)
        runtime = QemuRuntime(this)
        sessionManager = VmSessionManager(this, repository, runtime)
    }
}
