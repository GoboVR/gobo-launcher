package org.gobovr.openhome

import org.gobovr.openhome.core.DefaultDockPicker
import org.gobovr.openhome.core.DockCandidate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DefaultDockPickerTest {
    private val samsung = listOf(
        DockCandidate("settings", "com.android.settings", "Settings"),
        DockCandidate("camera", "com.sec.android.app.camera", "Camera"),
        DockCandidate("browser", "com.sec.android.app.sbrowser", "Samsung Internet"),
        DockCandidate("messages", "com.samsung.android.messaging", "Messages"),
        DockCandidate("phone", "com.samsung.android.dialer", "Phone"),
        DockCandidate("notes", "com.samsung.android.app.notes", "Samsung Notes"),
    )

    @Test
    fun picksPhoneMessagesBrowserCameraInThatOrder() {
        assertEquals(listOf("phone", "messages", "browser", "camera"), DefaultDockPicker.pick(samsung))
    }

    @Test
    fun respectsCapacity() {
        assertEquals(listOf("phone", "messages"), DefaultDockPicker.pick(samsung, 2))
        assertTrue(DefaultDockPicker.pick(samsung, 0).isEmpty())
    }

    @Test
    fun fallsBackToUsefulToolsThenOtherApps() {
        val candidates = listOf(
            DockCandidate("zeta", "com.example.zeta", "Zeta"),
            DockCandidate("calc", "com.example.calc", "Calculator"),
            DockCandidate("settings", "com.example.settings", "Settings"),
            DockCandidate("alpha", "com.example.alpha", "Alpha"),
        )
        assertEquals(listOf("settings", "calc", "zeta", "alpha"), DefaultDockPicker.pick(candidates, 4))
    }

    @Test
    fun handlesNoCandidatesAndFewCandidates() {
        assertTrue(DefaultDockPicker.pick(emptyList()).isEmpty())
        val one = listOf(DockCandidate("only", "com.example.only", "Only"))
        assertEquals(listOf("only"), DefaultDockPicker.pick(one, 4))
    }
}
