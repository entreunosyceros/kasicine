package com.shieldstream.tv.model

import org.junit.Assert.assertEquals
import org.junit.Test

class MediaCodecModeTest {
    @Test
    fun `only supported Android versions can force asynchronous queueing`() {
        assertEquals(MediaCodecMode.SYNCHRONOUS, MediaCodecMode.ASYNCHRONOUS.effectiveOn(21))
        assertEquals(MediaCodecMode.SYNCHRONOUS, MediaCodecMode.ASYNCHRONOUS.effectiveOn(22))
        assertEquals(MediaCodecMode.ASYNCHRONOUS, MediaCodecMode.ASYNCHRONOUS.effectiveOn(23))
        assertEquals(MediaCodecMode.AUTOMATIC, MediaCodecMode.AUTOMATIC.effectiveOn(35))
        assertEquals(MediaCodecMode.SYNCHRONOUS, MediaCodecMode.SYNCHRONOUS.effectiveOn(35))
    }
}
