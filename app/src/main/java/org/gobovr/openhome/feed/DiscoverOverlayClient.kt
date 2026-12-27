package org.gobovr.openhome.feed

import amirz.aidlbridge.IBridge
import amirz.aidlbridge.IBridgeCallback
import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Process
import android.os.RemoteException
import android.view.WindowManager
import com.google.android.libraries.launcherclient.ILauncherOverlay
import com.google.android.libraries.launcherclient.ILauncherOverlayCallback

/**
 * Launcher side of the feed overlay protocol.
 *
 * Binds the selected provider's overlay service, speaks the AIDL Bridge handshake when the
 * service exposes amirz.aidlbridge.IBridge (Lawnfeed, AIDL Bridge, Discover Relay, other bridges)
 * or uses the overlay binder directly (the Google app), then attaches Google's overlay window
 * through the activity window token. The provider draws its own window above the launcher; this
 * client drives it with the startScroll / onScroll / endScroll calls and receives progress back.
 *
 * Binding follows Lawnchair's LauncherClient / LauncherClientBridge (Apache-2.0). Unlike
 * Lawnchair it does not enforce a signature whitelist, because the provider is picked explicitly
 * by the user; only installed overlay services are offered in the picker.
 */
class DiscoverOverlayClient(
    private val activity: Activity,
    private val listener: Listener,
) {
    interface Listener {
        fun onPhaseChanged(phase: DiscoverPhase, detail: String)
        fun onOverlayScrollChanged(progress: Float)
    }

    private val main = Handler(Looper.getMainLooper())
    private var providerPackage: String? = null
    private var bound = false
    private var serviceConnection: ServiceConnection? = null
    private var bridgeCallback: IBridgeCallback.Stub? = null
    private var overlayCallback: ILauncherOverlayCallback.Stub? = null
    private var overlay: ILauncherOverlay? = null
    private var activityState = 0
    private var generation = 0
    private var ready = false
    private var phase = DiscoverPhase.IDLE
    private var lastProgress = 0f
    private var timeout: Runnable? = null

    /** Call when the activity starts, or when the selected provider changes while started. */
    fun onStart(provider: String?) {
        activityState = activityState or STATE_STARTED
        if (provider == null) {
            disconnectInternal()
            providerPackage = null
            updatePhase(DiscoverPhase.IDLE, "")
            return
        }
        if (provider != providerPackage || (!bound && overlay == null)) {
            disconnectInternal()
            providerPackage = provider
            connectInternal(provider)
        } else {
            sendActivityState()
        }
    }

    /** Retry after a failure without changing provider. */
    fun reconnect(provider: String) {
        disconnectInternal()
        providerPackage = provider
        activityState = activityState or STATE_STARTED
        connectInternal(provider)
    }

    fun onResume() {
        activityState = activityState or STATE_RESUMED
        sendActivityState()
    }

    fun onPause() {
        activityState = activityState and STATE_RESUMED.inv()
        sendActivityState()
    }

    /** Close the overlay and disconnect when the launcher leaves the foreground. */
    fun onStop() {
        val current = overlay
        if (current != null) {
            if (lastProgress > 0.01f) runCatching { current.closeOverlay(0) }
            runCatching { current.setActivityState(0) }
            runCatching { current.windowDetached(false) }
        }
        disconnectInternal()
        providerPackage = null
        activityState = 0
        phase = DiscoverPhase.IDLE
        ready = false
        lastProgress = 0f
    }

    fun destroy() {
        val current = overlay
        if (current != null) {
            if (lastProgress > 0.01f) runCatching { current.closeOverlay(0) }
            runCatching { current.windowDetached(false) }
        }
        disconnectInternal()
        providerPackage = null
        main.removeCallbacksAndMessages(null)
    }

    fun startScroll() {
        val current = overlay ?: return
        runCatching { current.startScroll() }
    }

    fun scrollTo(progress: Float) {
        val current = overlay ?: return
        runCatching { current.onScroll(progress.coerceIn(0f, 1f)) }
    }

    fun endScroll() {
        val current = overlay ?: return
        runCatching { current.endScroll() }
    }

    fun closeOverlay() {
        val current = overlay ?: return
        runCatching { current.closeOverlay(1) }
    }

    private fun connectInternal(provider: String) {
        generation++
        val gen = generation
        bound = false
        overlay = null
        ready = false
        lastProgress = 0f
        updatePhase(DiscoverPhase.CONNECTING, "")

        val data = Uri.parse(DiscoverProtocol.overlayDataUri(activity.packageName, Process.myUid()))
        val intent = Intent(DiscoverProtocol.OVERLAY_ACTION).setPackage(provider).setData(data)
        val flags = DiscoverProtocol.bindFlags()
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                main.post {
                    if (gen != generation) return@post
                    if (service == null) {
                        fail("The provider returned no service.")
                        return@post
                    }
                    val descriptor = runCatching { service.interfaceDescriptor }.getOrNull()
                    if (descriptor == DiscoverProtocol.BRIDGE_DESCRIPTOR) {
                        val bridge = IBridge.Stub.asInterface(service)
                        val callback = object : IBridgeCallback.Stub() {
                            override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                                main.post {
                                    if (gen == generation) handleOverlayBinder(service)
                                }
                            }

                            override fun onServiceDisconnected(name: ComponentName?) {
                                main.post {
                                    if (gen == generation) fail("The feed provider disconnected.")
                                }
                            }
                        }
                        bridgeCallback = callback
                        try {
                            bridge.bindService(callback, flags)
                        } catch (e: RemoteException) {
                            fail("Could not call the feed bridge: ${e.message ?: "remote error"}")
                        }
                    } else {
                        handleOverlayBinder(service)
                    }
                }
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                main.post {
                    if (gen == generation && overlay != null) fail("The feed provider disconnected.")
                }
            }

            override fun onNullBinding(name: ComponentName?) {
                main.post { if (gen == generation) fail("The feed provider refused the binding.") }
            }

            override fun onBindingDied(name: ComponentName?) {
                main.post { if (gen == generation) fail("The feed provider binding died.") }
            }
        }
        serviceConnection = connection
        val connected = try {
            activity.bindService(intent, connection, flags)
        } catch (e: SecurityException) {
            false
        } catch (e: Exception) {
            false
        }
        if (!connected) {
            bound = false
            fail("Could not bind to the provider service.")
            return
        }
        bound = true
        scheduleTimeout(gen)
    }

    private fun handleOverlayBinder(binder: IBinder?) {
        if (binder == null) {
            fail("The feed bridge returned no overlay.")
            return
        }
        if (!runCatching { binder.pingBinder() }.getOrDefault(false)) {
            fail("The feed overlay is not running.")
            return
        }
        val overlayInterface = ILauncherOverlay.Stub.asInterface(binder)
        val callback = object : ILauncherOverlayCallback.Stub() {
            override fun overlayScrollChanged(progress: Float) {
                main.post {
                    if (overlay !== overlayInterface) return@post
                    if (ready) {
                        lastProgress = progress.coerceIn(0f, 1f)
                        listener.onOverlayScrollChanged(lastProgress)
                    }
                }
            }

            override fun overlayStatusChanged(status: Int) {
                main.post {
                    if (overlay !== overlayInterface) return@post
                    // Bit 1 means the overlay service is attached. A status without it (for
                    // example while the feed closes) does not mean the binding is gone, so keep
                    // the connection READY and let the scroll callback show the close. Only a
                    // real service disconnect marks the provider as failed.
                    if (status and 1 != 0) {
                        cancelTimeout()
                        if (!ready) {
                            ready = true
                            updatePhase(DiscoverPhase.READY, "")
                            listener.onOverlayScrollChanged(lastProgress)
                        }
                    }
                }
            }
        }
        overlayCallback = callback
        overlay = overlayInterface
        attachWindow()
    }

    private fun attachWindow() {
        val current = overlay ?: return
        val callback = overlayCallback ?: return
        try {
            val layoutParams = WindowManager.LayoutParams().apply {
                copyFrom(activity.window.attributes)
            }
            val bundle = Bundle().apply {
                putParcelable("layout_params", layoutParams)
                putParcelable("configuration", Configuration(activity.resources.configuration))
                putInt("client_options", DiscoverProtocol.CLIENT_OPTIONS)
            }
            current.windowAttached2(bundle, callback)
            current.setActivityState(activityState)
        } catch (e: RemoteException) {
            fail("Could not attach the feed window.")
        } catch (e: RuntimeException) {
            fail("Could not attach the feed window.")
        }
    }

    private fun sendActivityState() {
        val current = overlay ?: return
        if (!ready && (activityState and STATE_STARTED) == 0) return
        runCatching { current.setActivityState(activityState) }
    }

    private fun fail(detail: String) {
        cancelTimeout()
        ready = false
        val current = overlay
        if (current != null) runCatching { current.windowDetached(false) }
        disconnectInternal()
        updatePhase(DiscoverPhase.FAILED, detail)
    }

    private fun disconnectInternal() {
        generation++
        cancelTimeout()
        overlay = null
        overlayCallback = null
        bridgeCallback = null
        ready = false
        lastProgress = 0f
        val connection = serviceConnection
        serviceConnection = null
        if (bound && connection != null) runCatching { activity.unbindService(connection) }
        bound = false
    }

    private fun scheduleTimeout(gen: Int) {
        cancelTimeout()
        val runnable = Runnable {
            if (gen == generation && !ready) {
                fail(
                    "The provider did not answer. The Google app may have refused the connection, " +
                        "or Discover Relay does not have Shizuku access.",
                )
            }
        }
        timeout = runnable
        main.postDelayed(runnable, DiscoverProtocol.CONNECT_TIMEOUT_MS)
    }

    private fun cancelTimeout() {
        timeout?.let { main.removeCallbacks(it) }
        timeout = null
    }

    private fun updatePhase(newPhase: DiscoverPhase, detail: String) {
        phase = newPhase
        listener.onPhaseChanged(newPhase, detail)
    }

    private companion object {
        const val STATE_STARTED = 1
        const val STATE_RESUMED = 2
    }
}
