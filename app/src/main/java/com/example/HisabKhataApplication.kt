package com.example

import android.app.Application
import com.example.admin.AdminPreferencesManager
import com.example.admin.AdminSupabaseClient
import com.example.data.local.HisabKhataDatabase
import com.example.data.local.PreferencesManager
import com.example.data.remote.SupabaseClient
import com.example.data.repository.ShopRepository
import com.example.data.sync.ConnectivityObserver
import com.example.data.sync.SyncManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Application entry point for Hisab Khata (User/Seller and Admin dependencies).
 */
class HisabKhataApplication : Application() {
    // 1. User / Seller App dependencies (isolated session)
    lateinit var prefs: PreferencesManager
        private set
    lateinit var database: HisabKhataDatabase
        private set
    lateinit var supabaseClient: SupabaseClient
        private set
    lateinit var connectivityObserver: ConnectivityObserver
        private set
    lateinit var syncManager: SyncManager
        private set
    lateinit var repository: ShopRepository
        private set

    // 2. Separate Admin Panel dependencies (completely isolated admin session)
    lateinit var adminPrefs: AdminPreferencesManager
        private set
    lateinit var adminSupabaseClient: AdminSupabaseClient
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        prefs = PreferencesManager(this)
        database = HisabKhataDatabase.getInstance(this)
        supabaseClient = SupabaseClient(prefs)
        connectivityObserver = ConnectivityObserver(this)
        syncManager = SyncManager(database, prefs, supabaseClient, connectivityObserver)
        repository = ShopRepository(database, prefs, supabaseClient, syncManager)

        adminPrefs = AdminPreferencesManager(this)
        adminSupabaseClient = AdminSupabaseClient(adminPrefs)

        appScope.launch {
            repository.ensureDaeCatalogSeeded(applicationContext)
        }
    }
}
