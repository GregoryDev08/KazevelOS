package com.kazevel.air

import android.app.Application
import com.kazevel.air.data.PreferencesRepository
import com.kazevel.air.data.SppClientManager

class KazevelAirApp : Application() {

    lateinit var preferencesRepository: PreferencesRepository
        private set

    override fun onCreate() {
        super.onCreate()
        preferencesRepository = PreferencesRepository(this)
        SppClientManager.init(this, preferencesRepository)
    }
}
