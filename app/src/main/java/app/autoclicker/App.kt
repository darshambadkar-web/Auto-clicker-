package app.autoclicker

import android.app.Application
import app.autoclicker.data.MacroStore

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        MacroStore.init(this)
    }
}
