package org.gobovr.openhome

import android.app.Application
import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import org.gobovr.openhome.apps.AppCatalog
import org.gobovr.openhome.data.LauncherRepository
import org.gobovr.openhome.data.SharedPreferencesStorage
import org.gobovr.openhome.data.ThemeMode

class LauncherApp : Application() {
    lateinit var repository: LauncherRepository
        private set
    lateinit var appCatalog: AppCatalog
        private set

    override fun onCreate() {
        super.onCreate()
        repository = LauncherRepository(
            SharedPreferencesStorage(getSharedPreferences("launcher_prefs", Context.MODE_PRIVATE)),
        )
        appCatalog = AppCatalog(this)
        ThemeManager.apply(repository.state.settings.theme)
    }

    /** Returns the repository. Keeps casts out of activities. */
    fun repo(): LauncherRepository = repository

    /** Returns the app catalog. */
    fun catalog(): AppCatalog = appCatalog

    /** Shared theme switching and bar-icon contrast. */
    object ThemeManager {
        fun apply(mode: ThemeMode) {
            val nightMode = when (mode) {
                ThemeMode.SYSTEM -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
                ThemeMode.LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
                ThemeMode.DARK -> AppCompatDelegate.MODE_NIGHT_YES
            }
            if (AppCompatDelegate.getDefaultNightMode() != nightMode) {
                AppCompatDelegate.setDefaultNightMode(nightMode)
            }
        }

        fun isNight(context: Context): Boolean {
            val mask = context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK
            return mask == android.content.res.Configuration.UI_MODE_NIGHT_YES
        }
    }
}

/** Convenience for places that only have a Context. */
fun launchRepository(context: Context): LauncherRepository = (context.applicationContext as LauncherApp).repository

/** Convenience for places that only have a Context. */
fun launchCatalog(context: Context): AppCatalog = (context.applicationContext as LauncherApp).appCatalog
