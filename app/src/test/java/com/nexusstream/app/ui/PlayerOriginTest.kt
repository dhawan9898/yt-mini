package com.nexusstream.app.ui

import androidx.compose.ui.geometry.Rect
import com.nexusstream.app.ui.components.PlayerOrigin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlayerOriginTest {
    @Test fun takenOnceWhileFresh() {
        val rect = Rect(0f, 300f, 1080f, 908f)
        PlayerOrigin.set(rect)
        assertEquals(rect, PlayerOrigin.take())
        assertNull(PlayerOrigin.take())
    }

    @Test fun staleOrEmptyIsIgnored() {
        PlayerOrigin.set(Rect(0f, 0f, 100f, 50f))
        assertNull(PlayerOrigin.take(now = System.currentTimeMillis() + 5_000L))
        PlayerOrigin.set(Rect.Zero)
        assertNull(PlayerOrigin.take())
    }
}
