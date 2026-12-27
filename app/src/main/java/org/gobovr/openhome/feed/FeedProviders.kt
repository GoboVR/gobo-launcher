package org.gobovr.openhome.feed

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Process

data class BuiltInProvider(val packageName: String, val label: String)

data class FeedProviderChoice(
    val packageName: String?,
    val label: String,
    val installed: Boolean,
    val builtIn: Boolean,
)

/** Fixed entries shown in the Feed provider picker, in this order. */
val BUILT_IN_PROVIDERS: List<BuiltInProvider> = listOf(
    BuiltInProvider(DiscoverProtocol.GOOGLE_APP_PACKAGE, "Google app"),
    BuiltInProvider(DiscoverProtocol.LAWNFEED_PACKAGE, "Lawnfeed 4"),
    BuiltInProvider(DiscoverProtocol.AIDL_BRIDGE_PACKAGE, "AIDL Bridge"),
    BuiltInProvider(DiscoverProtocol.DISCOVER_RELAY_PACKAGE, "Discover Relay"),
)

private val BUILT_IN_PACKAGES: Set<String> = BUILT_IN_PROVIDERS.map { it.packageName }.toSet()

/**
 * Builds the picker list: None first, then the four named providers (with installed state), then
 * any other installed bridges found at runtime, sorted by label. Nothing is selected automatically.
 */
fun buildProviderChoices(
    installedBuiltIns: Set<String>,
    runtimeBridges: List<Pair<String, String>>,
    launcherPackage: String,
): List<FeedProviderChoice> {
    val choices = ArrayList<FeedProviderChoice>()
    choices += FeedProviderChoice(null, "None (not selected)", installed = true, builtIn = false)
    for (provider in BUILT_IN_PROVIDERS) {
        choices += FeedProviderChoice(
            packageName = provider.packageName,
            label = provider.label,
            installed = provider.packageName in installedBuiltIns,
            builtIn = true,
        )
    }
    val seen = BUILT_IN_PACKAGES.toMutableSet().apply { add(launcherPackage) }
    runtimeBridges
        .map { (pkg, label) -> pkg to label.trim().ifBlank { pkg.trim() } }
        .filter { it.first.isNotBlank() }
        .sortedWith(compareBy({ it.second.lowercase() }, { it.first }))
        .forEach { (pkg, label) ->
            if (seen.add(pkg)) {
                choices += FeedProviderChoice(
                    packageName = pkg,
                    label = label,
                    installed = true,
                    builtIn = false,
                )
            }
        }
    return choices
}

fun overlayDataUri(launcherPackage: String, uid: Int): String =
    DiscoverProtocol.overlayDataUri(launcherPackage, uid)

/** Android-side discovery of feed providers that answer the overlay service action. */
object FeedProviders {
    fun isInstalled(context: Context, packageName: String): Boolean {
        if (packageName.isBlank()) return false
        val uri = Uri.parse(DiscoverProtocol.overlayDataUri(context.packageName, Process.myUid()))
        val intent = Intent(DiscoverProtocol.OVERLAY_ACTION).setPackage(packageName).setData(uri)
        return runCatching {
            context.packageManager.queryIntentServices(intent, 0).isNotEmpty()
        }.getOrDefault(false)
    }

    fun labelFor(context: Context, packageName: String): String {
        BUILT_IN_PROVIDERS.firstOrNull { it.packageName == packageName }?.let { return it.label }
        val appInfo = runCatching { context.packageManager.getApplicationInfo(packageName, 0) }.getOrNull()
        val label = appInfo?.let {
            runCatching { context.packageManager.getApplicationLabel(it).toString() }.getOrNull()
        }
        return label?.takeIf { it.isNotBlank() } ?: packageName
    }

    fun choices(context: Context): List<FeedProviderChoice> {
        val installedBuiltIns = BUILT_IN_PROVIDERS
            .filter { isInstalled(context, it.packageName) }
            .map { it.packageName }
            .toSet()

        val runtime = ArrayList<Pair<String, String>>()
        val intent = Intent(DiscoverProtocol.OVERLAY_ACTION)
            .setData(Uri.parse("app://${context.packageName}"))
        val resolved = runCatching {
            context.packageManager.queryIntentServices(intent, PackageManager.GET_META_DATA)
        }.getOrDefault(emptyList())
        for (info in resolved) {
            val appInfo = info.serviceInfo?.applicationInfo ?: continue
            val pkg = appInfo.packageName
            val label = runCatching { appInfo.loadLabel(context.packageManager).toString() }
                .getOrNull()
                .orEmpty()
            runtime += pkg to label.ifBlank { pkg }
        }
        return buildProviderChoices(installedBuiltIns, runtime, context.packageName)
    }
}
