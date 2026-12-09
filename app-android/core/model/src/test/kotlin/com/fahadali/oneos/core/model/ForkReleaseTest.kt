package com.fahadali.oneos.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ForkReleaseTest {
    private val tags = listOf("v0.5.64-tab-s8.1", "v0.5.64-tab-s8.2", "v0.5.65-tab-s8.10", "v0.4.42", "tab-s8.99", "v0.5.64-tab-s8.x")

    @Test
    fun picksTheHighestNumber() {
        val r = ForkRelease.newest(tags)!!
        assertEquals(10, r.number)
        assertEquals("0.5.65-tab-s8.10", r.versionName)
        assertEquals("https://github.com/d00msday64/OneOS/releases/tag/v0.5.65-tab-s8.10", r.url)
    }

    @Test
    fun offersOnlyNewerReleasesToReleaseBuilds() {
        assertEquals(10, ForkRelease.offer(tags, 2)!!.number)
        assertNull(ForkRelease.offer(tags, 10))
        assertNull(ForkRelease.offer(tags, 11))
        assertNull(ForkRelease.offer(tags, 0)) // a test build does not check
        assertNull(ForkRelease.offer(listOf("v0.4.42", "upstream"), 2))
    }
}
