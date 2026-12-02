package dev.ytmlite

import android.app.Application

class YtmApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Store.init(this)
    }
}
