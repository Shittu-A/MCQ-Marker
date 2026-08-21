package com.mcqmarker.app

import android.app.Application
import android.util.Log
import com.mcqmarker.app.data.Repository
import org.opencv.android.OpenCVLoader

class MarkerApp : Application() {

    lateinit var repository: Repository
        private set

    var openCvReady: Boolean = false
        private set

    override fun onCreate() {
        super.onCreate()
        repository = Repository(this)
        openCvReady = try {
            OpenCVLoader.initLocal().also {
                if (!it) Log.e("MarkerApp", "OpenCV initLocal returned false")
            }
        } catch (t: Throwable) {
            Log.e("MarkerApp", "OpenCV init failed", t)
            false
        }
    }
}
