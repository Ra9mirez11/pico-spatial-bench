package com.picospatialbench.app.platform

import android.app.Application
import com.pico.spatial.ui.foundation.dsl.launch
import com.picospatialbench.app.mainApp

class SpatialApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        launch(::mainApp)
    }
}
