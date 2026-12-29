package com.example

import android.app.Application
import com.example.data.VesperRepository
import com.example.data.ai.SmartRouter
import com.example.data.local.PreferencesRepository
import com.example.data.local.VesperDatabase
import com.example.security.ApiKeyStore

class VesperApp : Application() {

    lateinit var keyStore: ApiKeyStore
        private set

    lateinit var preferencesRepo: PreferencesRepository
        private set

    lateinit var database: VesperDatabase
        private set

    lateinit var repository: VesperRepository
        private set

    override fun onCreate() {
        super.onCreate()
        keyStore = ApiKeyStore(this)
        preferencesRepo = PreferencesRepository(this)
        database = VesperDatabase.getInstance(this)
        val smartRouter = SmartRouter(keyStore)
        repository = VesperRepository(
            dao = database.vesperDao(),
            keyStore = keyStore,
            preferencesRepo = preferencesRepo,
            smartRouter = smartRouter,
        )
    }
}
