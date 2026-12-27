package org.gobovr.openhome

import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import org.gobovr.openhome.apps.AppCatalog
import org.gobovr.openhome.data.LauncherRepository

abstract class BaseActivity : AppCompatActivity() {
    protected val repo: LauncherRepository get() = (application as LauncherApp).repo()
    protected val catalog: AppCatalog get() = (application as LauncherApp).catalog()

    override fun onCreate(savedInstanceState: Bundle?) {
        LauncherApp.ThemeManager.apply(repo.state.settings.theme)
        super.onCreate(savedInstanceState)
    }

    /**
     * Draws edge to edge and pads [root] for the status bar, navigation bar, cutout and (when
     * [handleIme] is true) the keyboard. The window background still shows behind the bars.
     */
    protected fun applyInsets(root: View, handleIme: Boolean = false) {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val imeBottom = if (handleIme) insets.getInsets(WindowInsetsCompat.Type.ime()).bottom else 0
            view.setPadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, imeBottom))
            insets
        }
        val controller = WindowInsetsControllerCompat(window, root)
        val night = LauncherApp.ThemeManager.isNight(this)
        controller.isAppearanceLightStatusBars = !night
        controller.isAppearanceLightNavigationBars = !night
        ViewCompat.requestApplyInsets(root)
    }
}
