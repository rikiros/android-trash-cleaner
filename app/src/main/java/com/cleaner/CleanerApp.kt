package com.cleaner

import android.app.Application
import android.content.Context
import com.cleaner.root.RootBridgeClient
import com.topjohnwu.superuser.Shell

class CleanerApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(applicationContext)
    }

    companion object {
        init {
            Shell.enableVerboseLogging = BuildConfig.DEBUG
            Shell.setDefaultBuilder(
                Shell.Builder.create()
                    .setFlags(Shell.FLAG_MOUNT_MASTER)
                    .setTimeout(10L)
            )
        }
    }
}

class AppContainer(
    val appContext: Context
) {
    val rootBridgeClient: RootBridgeClient = RootBridgeClient(appContext)
}
