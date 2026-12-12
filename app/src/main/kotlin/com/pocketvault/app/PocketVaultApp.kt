package com.pocketvault.app

import android.app.Application
import com.pocketvault.app.data.VaultRepository

class PocketVaultApp : Application() {
    lateinit var repository: VaultRepository
        private set

    override fun onCreate() {
        super.onCreate()
        repository = VaultRepository(this)
    }
}
