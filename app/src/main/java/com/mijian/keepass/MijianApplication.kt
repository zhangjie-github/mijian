package com.mijian.keepass

import android.app.Application
import com.mijian.keepass.data.VaultRepository

class MijianApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        VaultRepository.initialize(this)
    }
}
