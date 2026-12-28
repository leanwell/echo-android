package com.leanwell.echo

import android.app.Application
import android.content.ComponentCallbacks2
import coil3.ImageLoader
import coil3.SingletonImageLoader
import com.leanwell.echo.data.CrashReportStore
import com.leanwell.echo.di.EchoAppContainer

class EchoApplication : Application(), SingletonImageLoader.Factory {
    lateinit var container: EchoAppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        CrashReportStore.installUncaughtExceptionHandler(applicationContext)
        container = EchoAppContainer(applicationContext)
    }

    override fun newImageLoader(context: android.content.Context): ImageLoader {
        return container.imageLoader
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN ||
            level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW
        ) {
            container.trimMemory()
        }
    }
}
