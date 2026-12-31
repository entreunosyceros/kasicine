package com.shieldstream.tv.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.shieldstream.tv.model.AppSkin
import com.shieldstream.tv.model.ProfileTheme
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.max
import kotlin.math.min

class ButacaThemeTest {
    @After fun resetTheme() {
        AppColors.applySkin(AppSkin.DEFAULT)
        AppColors.applyTheme(ProfileTheme.BAMBI)
    }

    @Test fun `Butaca shares Glass geometry rim and gradient policy`() {
        val glass = Skins.of(AppSkin.GLASS)
        val butaca = Skins.of(AppSkin.BUTACA)
        assertEquals(glass.floatingTopBar, butaca.floatingTopBar)
        assertEquals(glass.accentGlow, butaca.accentGlow)
        assertSame(glass.rim, butaca.rim)
        assertEquals(listOf(glass.badge, glass.keyShape, glass.image, glass.button, glass.small, glass.fieldShape,
            glass.row, glass.control, glass.panel, glass.card, glass.dialogShape, glass.sampleImage),
            listOf(butaca.badge, butaca.keyShape, butaca.image, butaca.button, butaca.small, butaca.fieldShape,
                butaca.row, butaca.control, butaca.panel, butaca.card, butaca.dialogShape, butaca.sampleImage))
    }

    @Test fun `Butaca purple is independent of profile and other skins restore profile accent`() {
        AppColors.applyTheme(ProfileTheme.OCEAN)
        AppColors.applySkin(AppSkin.GLASS)
        assertEquals(Color(ProfileTheme.OCEAN.accent), AppColors.Accent)
        AppColors.applySkin(AppSkin.BUTACA)
        assertEquals(Color(0xFF7843C7), AppColors.Accent)
        assertEquals(Color.White, AppColors.OnAccent)
        AppColors.applyTheme(ProfileTheme.GOLD)
        assertEquals(Color(0xFF7843C7), AppColors.Accent)
        assertEquals(Color(0xFF7843C7), skinPreview(AppSkin.BUTACA).accent)
        assertEquals(Color(ProfileTheme.GOLD.accent), skinPreview(AppSkin.GLASS).accent)
        for (skin in listOf(AppSkin.GLASS, AppSkin.OLED, AppSkin.BAMBI)) {
            AppColors.applySkin(skin)
            assertEquals(Color(ProfileTheme.GOLD.accent), AppColors.Accent)
            assertEquals(Color(ProfileTheme.GOLD.onAccent), AppColors.OnAccent)
            assertEquals(Color.White, AppColors.FocusOutline)
        }
    }

    @Test fun `Butaca text and focus palette have legible contrast`() {
        AppColors.applySkin(AppSkin.BUTACA)
        fun contrast(a: Color, b: Color): Float {
            val x = a.luminance()
            val y = b.luminance()
            return (max(x, y) + 0.05f) / (min(x, y) + 0.05f)
        }
        assertTrue(contrast(Color.White, AppColors.ButtonFocused) >= 4.5f)
        assertTrue(contrast(Color.White, AppColors.Surface) >= 4.5f)
        assertTrue(contrast(AppColors.SecondaryText, AppColors.Dialog) >= 4.5f)
        assertTrue(contrast(AppColors.AccentText, AppColors.Surface) >= 4.5f)
        assertTrue(contrast(AppColors.FocusOutline, AppColors.Surface) >= 3f)
    }
}
