package app.ottostore

import android.app.Application

class OttostoreApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Store.init(this)
        Notifications.createChannel(this)
        UpdateWorker.schedule(this)
        PushService.subscribe()
    }
}
