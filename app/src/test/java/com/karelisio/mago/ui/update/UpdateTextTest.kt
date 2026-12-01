package com.karelisio.mago.ui.update

import org.junit.Assert.assertEquals
import org.junit.Test

class UpdateTextTest {
    @Test
    fun apkSizeInFrench() {
        assertEquals("1 Ko", formatApkSize(1))
        assertEquals("850 Ko", formatApkSize(850L * 1024))
        assertEquals("12,3 Mo", formatApkSize((12.3 * 1024 * 1024).toLong()))
    }
}
