package com.example

import android.app.Activity
import android.app.Application
import android.os.Build
import android.os.Bundle
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import coil.decode.VideoFrameDecoder
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.example.data.MqttManager
import com.example.data.SettingsRepository
import com.example.service.WdmsgPresenceService
import okhttp3.Credentials
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

class WdmsgApp : Application(), ImageLoaderFactory, Application.ActivityLifecycleCallbacks {
    lateinit var settingsRepository: SettingsRepository
        private set
    lateinit var mqttManager: MqttManager
        private set

    private var activityReferences = 0
    private var isActivityChangingConfigurations = false

    override fun onCreate() {
        super.onCreate()
        settingsRepository = SettingsRepository.getInstance(this)
        mqttManager = MqttManager.getInstance(settingsRepository)

        registerActivityLifecycleCallbacks(this)

        val user = settingsRepository.currentUserFlow.value
        if (user != null) {
            WdmsgPresenceService.start(this)
        }
    }

    override fun newImageLoader(): ImageLoader {
        val okHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val original = chain.request()
                val config = settingsRepository.configFlow.value
                val user = settingsRepository.currentUserFlow.value
                val authUser = if (config.webDavUsername.trim().isNotEmpty()) config.webDavUsername.trim() else user?.username?.trim() ?: ""
                val authPass = if (config.webDavPassword.isNotEmpty()) config.webDavPassword else user?.password ?: ""

                val builder = original.newBuilder()
                if (authUser.isNotEmpty() && authPass.isNotEmpty() && original.header("Authorization") == null) {
                    builder.header("Authorization", Credentials.basic(authUser, authPass))
                }
                chain.proceed(builder.build())
            }
            .build()

        return ImageLoader.Builder(this)
            .okHttpClient(okHttpClient)
            .components {
                if (Build.VERSION.SDK_INT >= 28) {
                    add(ImageDecoderDecoder.Factory())
                } else {
                    add(GifDecoder.Factory())
                }
                add(VideoFrameDecoder.Factory())
            }
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.25)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(cacheDir, "image_cache"))
                    .maxSizePercent(0.05)
                    .build()
            }
            .respectCacheHeaders(false)
            .crossfade(false)
            .build()
    }

    override fun onActivityStarted(activity: Activity) {
        if (++activityReferences == 1 && !isActivityChangingConfigurations) {
            // App entered foreground: Connect MQTT for live typing, presence and real-time chat
            WdmsgPresenceService.isAppInForeground = true
            val user = settingsRepository.currentUserFlow.value
            if (user != null) {
                mqttManager.connect(user.username)
                mqttManager.publishPresence(user.username, true)
                mqttManager.queryPresence(user.username)
            }
        }
    }

    override fun onActivityStopped(activity: Activity) {
        isActivityChangingConfigurations = activity.isChangingConfigurations
        if (--activityReferences == 0 && !isActivityChangingConfigurations) {
            // App entered background:
            WdmsgPresenceService.isAppInForeground = false

            val config = settingsRepository.configFlow.value
            val user = settingsRepository.currentUserFlow.value

            // If ntfy is enabled, disconnect MQTT socket to avoid battery drain & radio wakeups.
            // NtfyPushService will handle notifications and awaken a short fetch when new messages arrive.
            if (config.ntfyEnabled) {
                android.util.Log.d("WdmsgApp", "App entered background with ntfy enabled: Disconnecting persistent MQTT to save battery.")
                if (user != null) {
                    try {
                        mqttManager.publishPresence(user.username, false)
                    } catch (_: Exception) {}
                }
                mqttManager.disconnect()
                com.example.service.NtfyPushService.start(this)
            }
        }
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
    override fun onActivityResumed(activity: Activity) {}
    override fun onActivityPaused(activity: Activity) {}
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
    override fun onActivityDestroyed(activity: Activity) {}
}
