package ir.seros.ailin2

import android.app.Application
import ir.seros.ailin2.data.SettingsStore
import ir.seros.ailin2.engine.AvaEngine

class AvaApp : Application() {
    lateinit var settingsStore: SettingsStore
        private set
    lateinit var engine: AvaEngine
        private set

    override fun onCreate() {
        super.onCreate()
        settingsStore = SettingsStore(this)
        engine = AvaEngine.getInstance(this)
    }
}
