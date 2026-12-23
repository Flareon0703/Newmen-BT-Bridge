package com.newmen.btbridge.service

import android.app.Application
import com.newmen.btbridge.engine.BridgeEngine

/** Application entry point; owns the single BridgeEngine instance. */
class NewmenApp : Application() {
    lateinit var engine: BridgeEngine
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        engine = BridgeEngine(this)
    }

    companion object {
        lateinit var instance: NewmenApp
            private set
    }
}
