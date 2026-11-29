package com.example.smartfileexplorer

import android.app.Application
import com.example.smartfileexplorer.core.di.AppContainer

class SmartFileExplorerApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
