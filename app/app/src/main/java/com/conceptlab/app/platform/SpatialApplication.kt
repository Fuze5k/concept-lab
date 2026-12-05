package com.conceptlab.app.platform

import android.app.Application
import com.pico.spatial.ui.foundation.dsl.launch
import com.conceptlab.app.mainApp

class SpatialApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        launch(::mainApp)
    }
}
