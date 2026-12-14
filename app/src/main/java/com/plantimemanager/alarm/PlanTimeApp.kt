package com.plantimemanager.alarm

import android.app.Application
import com.plantimemanager.alarm.di.AppContainer

class PlanTimeApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.notificationHelper.ensureChannels()
    }
}
