package com.leanwell.echo.di

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.PowerManager
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import coil3.ImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.request.crossfade
import com.leanwell.echo.audio.AiStemSeparator
import com.leanwell.echo.data.EchoCoreRepository
import com.leanwell.echo.data.MotionArtManager
import okio.Path.Companion.toOkioPath
import java.io.File

private const val COIL_MAX_RAM_BYTES = 12L * 1024L * 1024L
private const val COIL_MAX_DISK_BYTES = 50L * 1024L * 1024L

class EchoAppContainer(private val appContext: Context) {
    val repository: EchoCoreRepository = EchoCoreRepository(appContext)
    val motionArtManager: MotionArtManager = MotionArtManager(appContext)
    val aiStemSeparator: AiStemSeparator = AiStemSeparator(appContext)

    val imageLoader: ImageLoader = ImageLoader.Builder(appContext)
        .crossfade(true)
        .memoryCache {
            MemoryCache.Builder()
                .maxSizeBytes(COIL_MAX_RAM_BYTES)
                .build()
        }
        .diskCache {
            val cacheDir = File(appContext.cacheDir, "coil_images").apply { mkdirs() }
            DiskCache.Builder()
                .directory(cacheDir.toOkioPath())
                .maxSizeBytes(COIL_MAX_DISK_BYTES)
                .build()
        }
        .build()

    private val connectivityManager =
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val powerManager =
        appContext.getSystemService(Context.POWER_SERVICE) as PowerManager

    init {
        registerLifecycleObserver()
        registerNetworkAndPowerObservers()
        pushNetworkAndPowerPolicy()
    }

    fun trimMemory() {
        imageLoader.memoryCache?.clear()
        aiStemSeparator.unloadSession()
    }

    private fun registerLifecycleObserver() {
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                repository.setAppForeground(true)
            }

            override fun onStop(owner: LifecycleOwner) {
                repository.setAppForeground(false)
            }
        })
    }

    private fun registerNetworkAndPowerObservers() {
        connectivityManager.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                pushNetworkAndPowerPolicy()
            }

            override fun onCapabilitiesChanged(
                network: Network,
                networkCapabilities: NetworkCapabilities,
            ) {
                pushNetworkAndPowerPolicy()
            }

            override fun onLost(network: Network) {
                pushNetworkAndPowerPolicy()
            }
        })

        val powerFilter = IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
        appContext.registerReceiver(
            object : BroadcastReceiver() {
                override fun onReceive(context: Context?, intent: Intent?) {
                    pushNetworkAndPowerPolicy()
                }
            },
            powerFilter,
        )
    }

    private fun pushNetworkAndPowerPolicy() {
        val activeNetwork = connectivityManager.activeNetwork
        val caps = activeNetwork?.let { connectivityManager.getNetworkCapabilities(it) }
        val isOffline = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) != true
        val isUnmetered = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == true
        val isMetered = connectivityManager.isActiveNetworkMetered || !isUnmetered
        val isBatterySaver = powerManager.isPowerSaveMode
        repository.setNetworkPolicy(isMetered = isMetered, isBatterySaver = isBatterySaver)
        repository.setNetworkOffline(isOffline)
    }
}
