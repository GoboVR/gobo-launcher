package org.gobovr.openhome.feed

import android.os.Build
import android.content.Context

/** Constants and pure helpers for the Launcher3 / AIDL Bridge overlay protocol. */
object DiscoverProtocol {
    const val OVERLAY_ACTION = "com.android.launcher3.WINDOW_OVERLAY"
    const val GOOGLE_APP_PACKAGE = "com.google.android.googlequicksearchbox"
    const val LAWNFEED_PACKAGE = "app.lawnchair.lawnfeed"
    const val AIDL_BRIDGE_PACKAGE = "amirz.aidlbridge"
    const val DISCOVER_RELAY_PACKAGE = "dev.discoverrelay"
    const val DISCOVER_RELAY_URL = "https://github.com/nazmasterx/discover-relay-shizuku"

    /** Overlay API version requested from the Google app / bridge. */
    const val OVERLAY_VERSION = "7"
    /** Client API version, as used by Lawnchair's LauncherClient. */
    const val CLIENT_VERSION = "9"

    /** Feed enabled bit (1) plus Lawnchair's client options bits 2, 4 and 8. */
    const val CLIENT_OPTIONS = 0xF

    const val BRIDGE_DESCRIPTOR = "amirz.aidlbridge.IBridge"
    const val OVERLAY_DESCRIPTOR = "com.google.android.libraries.launcherclient.ILauncherOverlay"
    const val OVERLAY_CALLBACK_DESCRIPTOR = "com.google.android.libraries.launcherclient.ILauncherOverlayCallback"

    const val CONNECT_TIMEOUT_MS = 10_000L

    /** Authority data URI a launcher uses when binding an overlay service. */
    fun overlayDataUri(launcherPackage: String, uid: Int): String =
        "app://$launcherPackage:$uid?v=$OVERLAY_VERSION&cv=$CLIENT_VERSION"

    /**
     * Binding flags for the provider. On Android 14+ BIND_ALLOW_ACTIVITY_STARTS lets the bound
     * feed service open a tapped card's link.
     */
    fun bindFlags(sdkInt: Int = Build.VERSION.SDK_INT): Int {
        var flags = Context.BIND_AUTO_CREATE or Context.BIND_IMPORTANT
        if (sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            flags = flags or Context.BIND_ALLOW_ACTIVITY_STARTS
        }
        return flags
    }
}
