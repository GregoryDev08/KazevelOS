package com.gresoft.remote

import android.app.Application
import com.gresoft.remote.data.PreferencesRepository
import com.gresoft.remote.data.SppClientManager

class GreSoftRemoteApp : Application() {

    lateinit var preferencesRepository: PreferencesRepository
        private set

    override fun onCreate() {
        super.onCreate()
        preferencesRepository = PreferencesRepository(this)
        SppClientManager.init(this, preferencesRepository)
    }
}
