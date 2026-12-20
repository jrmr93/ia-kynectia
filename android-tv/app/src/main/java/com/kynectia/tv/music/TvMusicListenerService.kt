package com.kynectia.tv.music

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

class TvMusicListenerService : NotificationListenerService() {
    override fun onListenerConnected() {
        super.onListenerConnected()
        TvMusicControlManager.refreshState(applicationContext)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        TvMusicControlManager.refreshState(applicationContext)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        super.onNotificationRemoved(sbn)
        TvMusicControlManager.refreshState(applicationContext)
    }
}
