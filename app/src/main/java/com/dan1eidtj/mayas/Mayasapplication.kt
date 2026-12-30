/* Copyright (C) 2026 dan1eIDT */
package com.dan1eidtj.mayas

import android.os.Build
import android.util.Log
import android.widget.Toast
import androidx.annotation.RequiresApi
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.multidex.MultiDexApplication
import com.dan1eidtj.data.ShopRepository
import com.dan1eidtj.mayas.core_ui.emoji.EmojiStyleState
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.PersistentCacheSettings
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class MayasApplication : MultiDexApplication(), CallManagerProvider {

    override val callManager: CallManager by lazy {
        CallManager(
            callRepository = FirestoreCallRepository(),
            webRtcClient = WebRtcClientImpl(applicationContext),
            audioController = SystemAudioController(applicationContext),
            callFeedbackController = CallFeedbackController(applicationContext),
            callPushNotifier = CallPushNotifier(),
            currentUserIdProvider = { FirebaseAuth.getInstance().currentUser?.uid.orEmpty() },
            showError = { message ->

                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    Toast.makeText(applicationContext, message, Toast.LENGTH_LONG).show()
                }

            }
        )
    }



    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)



    private val connectionPrefsListener =
        android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == com.dan1eidtj.data.NotificationPrefs.KEY_KEEP_ALIVE ||
                key == com.dan1eidtj.data.NotificationPrefs.KEY_PUSH_ENABLED
            ) {
                MayasConnectionService.sync(this)
            }
        }


    private fun setupPersistentConnection() {
        getSharedPreferences(com.dan1eidtj.data.NotificationPrefs.PREFS_FILE, MODE_PRIVATE)
            .registerOnSharedPreferenceChangeListener(connectionPrefsListener)
        com.google.firebase.auth.FirebaseAuth.getInstance().addAuthStateListener { MayasConnectionService.sync(this) }
        MayasConnectionService.sync(this)
    }

    private fun installAppCheck() {
        runCatching {
            com.google.firebase.FirebaseApp.initializeApp(this)
            val debugFactory = if (BuildConfig.DEBUG) {
                runCatching {
                    Class.forName("com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory")
                        .getMethod("getInstance").invoke(null) as com.google.firebase.appcheck.AppCheckProviderFactory
                }.getOrNull()
            } else {
                null
            }
            com.google.firebase.appcheck.FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                debugFactory
                    ?: com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory.getInstance()
            )
        }.onFailure { android.util.Log.w("MayasApp", "App Check не инициализирован", it) }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    override fun onCreate() {
        super.onCreate()
        installAppCheck()
        com.dan1eidtj.data.cache.ImageCacheManager.build(this)
        setupPersistentConnection()
        EmojiStyleState.ensureInit(this)
        com.dan1eidtj.data.plugins.PluginManager.init(this)
        com.dan1eidtj.mayas.mesh.MeshManager.init(this)
        configureOfflineCache()
        if (BuildConfig.DEBUG) com.dan1eidtj.mayas.net.FirestoreDiagnostics.runOnceAfterSignIn()
        com.dan1eidtj.mayas.feature.OutboxManager.start(this)
        Thread {
            try {
                com.dan1eidtj.mayas.storage.MediaFileCache.cleanStale(this)
                kotlinx.coroutines.runBlocking { com.dan1eidtj.mayas.storage.MediaFileCache.applyPolicy(this@MayasApplication) }
            } catch (e: Exception) {
                Log.w("MayasApplication", "Не удалось очистить устаревшие временные файлы", e)
            }
        }.start()
        observeAppForegroundState()
        observeOutgoingCallsToStartService()
    }


    private fun configureOfflineCache() {
        try {
            FirebaseFirestore.getInstance().firestoreSettings = FirebaseFirestoreSettings.Builder()
                .setLocalCacheSettings(
                    PersistentCacheSettings.newBuilder()
                        .setSizeBytes(FIRESTORE_CACHE_BYTES)
                        .build()
                )
                .build()
        } catch (e: Exception) {
            Log.w("MayasApplication", "Не удалось настроить офлайн-кэш Firestore", e)
        }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun observeAppForegroundState() {
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                CallUiVisibility.setAppForeground(true)
                com.dan1eidtj.mayas.mesh.MeshManager.onAppForegroundChanged(true)
            }

            override fun onStop(owner: LifecycleOwner) {
                CallUiVisibility.setAppForeground(false)
                com.dan1eidtj.mayas.mesh.MeshManager.onAppForegroundChanged(false)
            }
        })
    }


    private fun observeOutgoingCallsToStartService() {
        appScope.launch {
            callManager.callState.collect { state ->
                if (state == CallState.OUTGOING) {
                    val session = callManager.activeCall.value ?: return@collect
                    CallConnectionService.startOutgoing(
                        applicationContext,
                        callId = session.callId,
                        receiverId = session.receiverId
                    )
                }
            }
        }
    }
}

private const val FIRESTORE_CACHE_BYTES = 200L * 1024L * 1024L
