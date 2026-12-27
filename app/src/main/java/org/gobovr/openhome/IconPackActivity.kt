package org.gobovr.openhome

import android.content.res.ColorStateList
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.widget.AppCompatImageView
import androidx.core.content.ContextCompat
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.checkbox.MaterialCheckBox
import org.gobovr.openhome.core.SearchUrls
import org.gobovr.openhome.icons.IconPackManager
import org.gobovr.openhome.icons.IconPackSummary
import org.gobovr.openhome.ui.Ui
import java.util.concurrent.Executors

/** Pick the system icons or an installed standard icon pack (including Icon Pack Studio APK exports). */
class IconPackActivity : BaseActivity() {
    private lateinit var scrollRoot: LinearLayout
    private lateinit var toolbar: MaterialToolbar
    private lateinit var scroll: ScrollView
    private lateinit var content: LinearLayout

    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var generation = 0
    private var installed: List<IconPackSummary> = emptyList()
    private var loading = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_scroll)
        scrollRoot = findViewById(R.id.scrollRoot)
        toolbar = findViewById(R.id.toolbar)
        scroll = findViewById(R.id.scroll)
        content = findViewById(R.id.content)
        applyInsets(scrollRoot)
        toolbar.title = "Icon pack"
        toolbar.setNavigationOnClickListener { finish() }
    }

    override fun onResume() {
        super.onResume()
        loadPacks()
    }

    override fun onDestroy() {
        generation++
        io.shutdownNow()
        super.onDestroy()
    }

    private fun loadPacks() {
        val request = ++generation
        loading = true
        render()
        val appContext = applicationContext
        io.execute {
            val packs = runCatching { IconPackManager.discover(appContext) }.getOrDefault(emptyList())
            main.post {
                if (isDestroyed || request != generation) return@post
                installed = packs
                loading = false
                render()
            }
        }
    }

    private fun render() {
        content.removeAllViews()
        val selectedPack = repo.state.settings.iconPackPackage

        content.addView(Ui.sectionHeader(this, "Icon Pack Studio"))
        content.addView(buildIpsCard())
        content.addView(Ui.sectionHeader(this, "Installed icon packs"))

        content.addView(
            packRow(
                name = "System icons",
                summary = "Use each app's own icon",
                icon = ContextCompat.getDrawable(this, android.R.drawable.sym_def_app_icon),
                selected = selectedPack == null,
                onClick = {
                    repo.setIconPack(null)
                    render()
                },
            ),
        )

        when {
            loading -> {
                content.addView(noteText("Looking for installed icon packs…", top = 12))
            }
            installed.isEmpty() -> {
                content.addView(noteText("No icon packs found. Install an icon-pack APK, then come back to this screen.", top = 12))
            }
            else -> {
                for (pack in installed) {
                    content.addView(
                        packRow(
                            name = pack.label,
                            summary = pack.packageName,
                            icon = pack.icon,
                            selected = selectedPack == pack.packageName,
                            onClick = {
                                if (selectedPack != pack.packageName) {
                                    repo.setIconPack(pack.packageName)
                                    render()
                                    Toast.makeText(this, "Icon pack applied", Toast.LENGTH_SHORT).show()
                                }
                            },
                        ),
                    )
                }
            }
        }

        content.addView(
            noteText(
                "This launcher reads appfilter.xml from res/xml, res/raw or assets, plus iconback, iconupon, iconmask and scale. " +
                    "No pack permissions are needed. Packs that only exist inside Smart Launcher's private format cannot be read by other launchers.",
                top = 16,
            ),
        )
    }

    private fun buildIpsCard(): View {
        val card = MaterialCardView(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            setCardBackgroundColor(Ui.themeColor(this@IconPackActivity, com.google.android.material.R.attr.colorSurfaceContainerLow))
            strokeWidth = 0
            cardElevation = 0f
            radius = Ui.dp(this@IconPackActivity, 16).toFloat()
        }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(this@IconPackActivity, 16), Ui.dp(this@IconPackActivity, 14), Ui.dp(this@IconPackActivity, 16), Ui.dp(this@IconPackActivity, 12))
        }
        body.addView(TextView(this).apply {
            text = "Icon Pack Studio can export a pack as a standard icon-pack APK. Install Icon Pack Studio Universal, or Icon Pack Studio with its Exporter plugin, export the pack, then choose it below. " +
                "The Play Store version that only works inside Smart Launcher is not readable here."
            textSize = 14f
            setTextColor(Ui.colorOnSurface(this@IconPackActivity))
            setLineSpacing(0f, 1.12f)
        })
        body.addView(tonalButton("Get Icon Pack Studio Universal") {
            Ui.openUrl(this, SearchUrls.IPS_UNIVERSAL_URL)
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = Ui.dp(this@IconPackActivity, 10)
        })
        val launch = runCatching { packageManager.getLaunchIntentForPackage(IPS_PACKAGE) }.getOrNull()
        if (launch != null) {
            body.addView(tonalButton("Open Icon Pack Studio") {
                try {
                    startActivity(launch)
                } catch (_: Exception) {
                    Toast.makeText(this, "Could not open Icon Pack Studio", Toast.LENGTH_SHORT).show()
                }
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = Ui.dp(this@IconPackActivity, 8)
            })
        }
        card.addView(body)
        return card
    }

    private fun tonalButton(text: String, onClick: () -> Unit): MaterialButton = MaterialButton(this).apply {
        this.text = text
        textSize = 14f
        isAllCaps = false
        setTextColor(Ui.colorOnSurface(this@IconPackActivity))
        setBackgroundTintList(ColorStateList.valueOf(Ui.themeColor(this@IconPackActivity, com.google.android.material.R.attr.colorSurfaceVariant)))
        setOnClickListener { onClick() }
    }

    private fun packRow(
        name: String,
        summary: String,
        icon: Drawable?,
        selected: Boolean,
        onClick: () -> Unit,
    ): View {
        val check = MaterialCheckBox(this).apply {
            isChecked = selected
            isClickable = false
            isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        val row = Ui.row(this, name, summary, onClick = onClick, trailing = check)
        val iconView = AppCompatImageView(this).apply {
            layoutParams = LinearLayout.LayoutParams(Ui.dp(this@IconPackActivity, 42), Ui.dp(this@IconPackActivity, 42)).apply {
                marginEnd = Ui.dp(this@IconPackActivity, 12)
            }
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageDrawable(icon ?: ContextCompat.getDrawable(this@IconPackActivity, android.R.drawable.sym_def_app_icon))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        row.root.addView(iconView, 0)
        row.root.contentDescription = "$name${if (selected) ", selected" else ""}"
        return row.root
    }

    private fun noteText(text: String, top: Int): TextView = TextView(this).apply {
        this.text = text
        textSize = 13f
        setTextColor(Ui.colorOnSurfaceVariant(this@IconPackActivity))
        setLineSpacing(0f, 1.1f)
        setPadding(Ui.dp(this@IconPackActivity, 4), Ui.dp(this@IconPackActivity, top), Ui.dp(this@IconPackActivity, 4), 0)
    }

    companion object {
        private const val IPS_PACKAGE = "ginlemon.iconpackstudio"
    }
}
