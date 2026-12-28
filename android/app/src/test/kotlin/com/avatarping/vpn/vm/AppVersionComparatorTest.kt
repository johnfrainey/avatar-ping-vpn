package com.avatarping.vpn.vm

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppVersionComparatorTest {
    @Test
    fun comparesVersionSegmentsNumerically() {
        assertTrue(AppVersionComparator.isNewer("1.0.10", "1.0.9"))
        assertTrue(AppVersionComparator.isNewer("1.1.0", "1.0.99"))
        assertFalse(AppVersionComparator.isNewer("1.0.9", "1.0.10"))
    }

    @Test
    fun treatsEquivalentAndInvalidVersionsAsNotNewer() {
        assertFalse(AppVersionComparator.isNewer("v1.2.0", "1.2.0"))
        assertTrue(AppVersionComparator.isNewer("v1.2.1", "1.2.0"))
        assertFalse(AppVersionComparator.isNewer("release", "1.2.0"))
    }
}
