package app.autoclicker

import android.app.Activity
import android.app.Application
import android.os.Bundle
import app.autoclicker.data.MacroStore

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        MacroStore.init(this)
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) {
                visibleScreens++
            }

            override fun onActivityStopped(activity: Activity) {
                visibleScreens = (visibleScreens - 1).coerceAtLeast(0)
            }

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
    }

    companion object {
        /** How many Auto Clicker screens are on screen now. Only changed on the main thread. */
        @Volatile
        var visibleScreens = 0
            private set
    }
}
