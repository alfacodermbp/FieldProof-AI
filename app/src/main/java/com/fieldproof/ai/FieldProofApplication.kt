package com.fieldproof.ai

import android.app.Application
import com.fieldproof.ai.di.AppContainer

class FieldProofApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(applicationContext)
    }
}
