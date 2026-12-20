package com.kynectia.app.music

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * Servicio ligero opcional que permite a Kynectia leer título, artista, carátula
 * y estado exacto de reproducción desde Spotify, Apple Music, YouTube Music o cualquier
 * reproductor activo del dispositivo mediante MediaSessionManager.
 */
class KynectiaMusicListenerService : NotificationListenerService() {
    override fun onListenerConnected() {
        super.onListenerConnected()
        MusicControlManager.refreshState(applicationContext)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        MusicControlManager.refreshState(applicationContext)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        super.onNotificationRemoved(sbn)
        MusicControlManager.refreshState(applicationContext)
    }
}
