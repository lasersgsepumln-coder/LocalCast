package com.example

import android.app.Application
import com.example.localcast.core.crypto.LocalTlsManager
import com.example.localcast.core.data.db.LocalCastDatabase
import com.example.localcast.core.data.preferences.SettingsDataStore
import com.example.localcast.core.data.repository.LocalCastRepository
import com.example.localcast.core.network.LocalCastNotifier
import com.example.localcast.core.network.LocalNsdDiscoveryManager
import com.example.localcast.core.network.LocalTransportEngine
import com.example.localcast.core.network.WifiDirectManager

class LocalCastContainer(application: Application) {
    val database: LocalCastDatabase by lazy { LocalCastDatabase.getInstance(application) }
    val repository: LocalCastRepository by lazy { LocalCastRepository(database) }
    val settingsStore: SettingsDataStore by lazy { SettingsDataStore(application) }
    val tlsManager: LocalTlsManager by lazy { LocalTlsManager(application) }
    val notifier: LocalCastNotifier by lazy { LocalCastNotifier(application) }
    val nsdDiscovery: LocalNsdDiscoveryManager by lazy { LocalNsdDiscoveryManager(application) }
    val wifiDirectManager: WifiDirectManager by lazy { WifiDirectManager(application) }
    val transportEngine: LocalTransportEngine by lazy {
        LocalTransportEngine(
            context = application,
            repository = repository,
            settingsStore = settingsStore,
            tlsManager = tlsManager,
            notifier = notifier,
        )
    }
}

class LocalCastApplication : Application() {
    lateinit var container: LocalCastContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = LocalCastContainer(this)
    }
}
