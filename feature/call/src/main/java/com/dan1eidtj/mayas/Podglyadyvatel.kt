package com.dan1eidtj.mayas

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import kotlinx.coroutines.flow.MutableStateFlow
import org.webrtc.VideoTrack

object Zamochnaya {
    var client: WebRtcClientImpl? = null
    val remoteVideo = MutableStateFlow<VideoTrack?>(null)
    val canShare = MutableStateFlow(false)
    val sharing = MutableStateFlow(false)
    val theirs = MutableStateFlow(false)
    val reconnecting = MutableStateFlow(false)

    fun reset() {
        client = null
        remoteVideo.value = null
        canShare.value = false
        sharing.value = false
        theirs.value = false
        reconnecting.value = false
    }
}

class Podglyadyvatel : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    @Suppress("DEPRECATION")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val permission = intent?.getParcelableExtra<Intent>("permission")
        if (permission == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        val builder = if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel("demka", "Демонстрация экрана", NotificationManager.IMPORTANCE_LOW)
            )
            Notification.Builder(this, "demka")
        } else Notification.Builder(this)
        val current = getSystemService(NotificationManager::class.java)
            .activeNotifications
            .firstOrNull { it.id == CallNotifications.CALL_NOTIFICATION_ID }
            ?.notification
        val notification = current ?: builder
            .setContentTitle("Идёт демка")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .build()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(CallNotifications.CALL_NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(CallNotifications.CALL_NOTIFICATION_ID, notification)
        }
        runCatching { Zamochnaya.client?.startDemo(permission) }
            .onFailure {
                android.util.Log.e("Demka", "start failed", it)
                android.widget.Toast.makeText(this, "Демка не запустилась: ${it.message}", android.widget.Toast.LENGTH_LONG).show()
                stopSelf()
            }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        Zamochnaya.client?.stopDemo()
        super.onDestroy()
    }
}

