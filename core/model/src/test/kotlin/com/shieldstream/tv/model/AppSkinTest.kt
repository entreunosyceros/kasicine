package com.shieldstream.tv.model

import org.junit.Assert.assertEquals
import org.junit.Test

class AppSkinTest {
    @Test fun `absence of saved choice selects Butaca`() {
        assertEquals(AppSkin.BUTACA, AppSkin.fromName(null))
    }

    @Test fun `original names and Butaca round trip without migration`() {
        assertEquals(listOf(AppSkin.BAMBI, AppSkin.OLED, AppSkin.GLASS, AppSkin.BUTACA), AppSkin.entries.toList())
        AppSkin.entries.forEach { assertEquals(it, AppSkin.fromName(it.name)) }
        assertEquals(AppSkin.BAMBI, AppSkin.fromName("unknown-existing-value"))
    }
}
