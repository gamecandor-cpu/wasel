package com.wasel.app

import android.app.Application
import com.wasel.app.data.Repository
import com.wasel.app.fcm.FcmChannels
import com.wasel.app.telecom.TelecomHelper
import com.wasel.app.webrtc.CallManager
import com.google.firebase.FirebaseApp

class WaselApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        FirebaseApp.initializeApp(this)
        FcmChannels.ensure(this)
        Repository.init(this)
        TelecomHelper.register(this)
        CallManager.ensure(this)
    }
}
