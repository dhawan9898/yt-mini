package com.nexusstream.app.media

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryAccessTest {
    private val own = "com.nexusstream.app"

    private fun mayBrowse(packageName: String, trusted: Boolean = false) =
        AutoLibrary.mayBrowse(packageName, trusted, own)

    @Test
    fun theCarTheSystemAndThisAppMayListTheLibrary() {
        assertTrue(mayBrowse(own))
        assertTrue(mayBrowse("com.google.android.projection.gearhead"))
        assertTrue(mayBrowse("com.android.systemui"))
        assertTrue("whatever Android trusts", mayBrowse("com.example.car", trusted = true))
    }

    @Test
    fun anotherInstalledAppMayNot() {
        assertFalse(mayBrowse("com.example.snoop"))
    }
}
