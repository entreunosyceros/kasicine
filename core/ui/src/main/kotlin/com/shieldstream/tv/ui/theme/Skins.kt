package com.shieldstream.tv.ui.theme

import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.shieldstream.tv.model.AppSkin

/**
 * Todo lo que un tema puede cambiar. Los valores por defecto son los de Bambi: para añadir un tema basta con otra
 * instancia en [Skins] que cambie lo que quiera, sin tocar las pantallas.
 */
internal data class SkinTokens(
    val canvas: Color = Color.Black,
    val accent: Color? = null,
    val accentDark: Color? = null,
    val accentText: Color? = null,
    val highlight: Color? = null,
    val focusOutline: Color = Color.White,
    val buttonBackground: Color = Color.White.copy(alpha = 0.16f),
    val buttonFocused: Color = Color.White,
    val buttonFocusedText: Color = Color.Black,
    val secondaryText: Color = Color.White,
    val background: Color = Color(0xFF0E0E10),
    val backgroundRaised: Color = Color(0xFF151622),
    /** Cuánto se tiñe con el acento del perfil la parte de arriba de las pantallas (0 = nada). */
    val accentGlow: Float = 0f,
    val surface: Color = Color(0xFF1A1C27),
    val surfaceFocused: Color = Color(0xFF2A2D3D),
    val field: Color = Color(0xFF101012),
    val inset: Color = Color(0xFF101119),
    val dialog: Color = Color(0xFF15161E),
    val key: Color = Color(0xFF1C1C1F),
    val keyOutline: Color = Color(0xFF2C2C30),
    val chipTop: Color = Color(0xFF2A2C3C),
    val chipBottom: Color = Color(0xFF17181F),
    val placeholder: Color = Color(0xFF232327),
    val skeleton: Color = Color(0xFF1C1E2A),
    val outline: Color = Color.White.copy(alpha = 0.08f),
    val rim: Brush? = null,
    val floatingTopBar: Boolean = false,
    val badge: Shape = RoundedCornerShape(4.dp),
    val keyShape: Shape = RoundedCornerShape(4.dp),
    val image: Shape = RoundedCornerShape(6.dp),
    val button: Shape = RoundedCornerShape(6.dp),
    val small: Shape = RoundedCornerShape(8.dp),
    val fieldShape: Shape = RoundedCornerShape(10.dp),
    val row: Shape = RoundedCornerShape(12.dp),
    val control: Shape = RoundedCornerShape(14.dp),
    val panel: Shape = RoundedCornerShape(16.dp),
    val card: Shape = RoundedCornerShape(18.dp),
    val dialogShape: Shape = RoundedCornerShape(20.dp),
    /** Esquinas de las carátulas en miniatura de la muestra de Ajustes. */
    val sampleImage: Shape = RoundedCornerShape(3.dp),
)

internal object Skins {
    private val bambi = SkinTokens()

    private val oled = SkinTokens(
        background = Color.Black,
        backgroundRaised = Color.Black,
        surface = Color(0xFF0C0C0C),
        surfaceFocused = Color(0xFF222222),
        field = Color.Black,
        inset = Color.Black,
        dialog = Color(0xFF0A0A0A),
        key = Color(0xFF0C0C0C),
        keyOutline = Color(0xFF2A2A2A),
        chipTop = Color(0xFF161616),
        chipBottom = Color(0xFF0A0A0A),
        placeholder = Color(0xFF161616),
        skeleton = Color(0xFF161616),
        outline = Color.White.copy(alpha = 0.16f),
    )

    private val glass = SkinTokens(
        canvas = Color(0xFF0A0A0E),
        background = Color(0xFF0A0A0E),
        backgroundRaised = Color(0xFF14141B),
        accentGlow = 0.42f,
        surface = Color(0xFF16161D),
        surfaceFocused = Color(0xFF2B2B36),
        field = Color(0xFF0E0E13),
        inset = Color(0xFF0E0E13),
        dialog = Color(0xFF16161D),
        key = Color(0xFF16161D),
        keyOutline = Color.White.copy(alpha = 0.12f),
        chipTop = Color(0xFF2A2A33),
        chipBottom = Color(0xFF16161D),
        placeholder = Color(0xFF1E1E26),
        skeleton = Color(0xFF1E1E26),
        outline = Color.White.copy(alpha = 0.13f),
        rim = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.34f), Color.White.copy(alpha = 0.08f))),
        floatingTopBar = true,
        badge = RoundedCornerShape(6.dp),
        keyShape = RoundedCornerShape(12.dp),
        image = RoundedCornerShape(14.dp),
        button = RoundedCornerShape(50),
        small = RoundedCornerShape(14.dp),
        fieldShape = RoundedCornerShape(16.dp),
        row = RoundedCornerShape(18.dp),
        control = RoundedCornerShape(22.dp),
        panel = RoundedCornerShape(24.dp),
        card = RoundedCornerShape(26.dp),
        dialogShape = RoundedCornerShape(28.dp),
        sampleImage = RoundedCornerShape(8.dp),
    )

    // Cristal es la referencia: se conservan todas sus formas, brillos, transparencias y menú flotante.
    private val butaca = glass.copy(
        canvas = Color(0xFF151021),
        background = Color(0xFF151021),
        backgroundRaised = Color(0xFF21182F),
        accent = Color(0xFF7843C7),
        accentDark = Color(0xFF4F2A85),
        accentText = Color(0xFFAE85F5),
        highlight = Color(0xFF9B6CE3),
        focusOutline = Color(0xFFAE85F5),
        buttonBackground = Color(0xFF7843C7).copy(alpha = 0.16f),
        buttonFocused = Color(0xFF7843C7),
        buttonFocusedText = Color.White,
        secondaryText = Color(0xFFE5E0F0),
        surface = Color(0xFF2B213E),
        surfaceFocused = Color(0xFF40305B),
        field = Color(0xFF191322),
        inset = Color(0xFF191322),
        dialog = Color(0xFF21182F),
        key = Color(0xFF2B213E),
        keyOutline = Color(0xFF604B80).copy(alpha = 0.55f),
        chipTop = Color(0xFF38264F),
        chipBottom = Color(0xFF2B213E),
        placeholder = Color(0xFF2B213E),
        skeleton = Color(0xFF2B213E),
        outline = Color(0xFF604B80),
    )

    fun of(skin: AppSkin): SkinTokens = when (skin) {
        AppSkin.BAMBI -> bambi
        AppSkin.OLED -> oled
        AppSkin.GLASS -> glass
        AppSkin.BUTACA -> butaca
    }
}

/** Colores mínimos de un tema para dibujar su muestra en Ajustes sin activarlo. */
class SkinPreview(val canvas: Color, val surface: Color, val outline: Color, val image: Shape, val button: Shape, val accent: Color)

fun skinPreview(skin: AppSkin): SkinPreview = Skins.of(skin).let { SkinPreview(it.canvas, it.surface, it.outline, it.sampleImage, it.button, it.accent ?: AppColors.ProfileAccent) }

/** Borde de una tarjeta: blanco con foco; sin foco, el de cristal del tema o el fino de siempre. */
fun Modifier.cardOutline(focused: Boolean, shape: Shape, focusedWidth: Dp = 2.dp): Modifier {
    val rim = AppColors.Rim
    return when {
        focused -> border(focusedWidth, AppColors.FocusOutline, shape)
        rim != null -> border(1.dp, rim, shape)
        else -> border(1.dp, AppColors.Outline, shape)
    }
}

/** Solo el borde de cristal, para piezas que en los otros temas no llevan ninguno (carátulas, botones). */
fun Modifier.glassRim(shape: Shape): Modifier = AppColors.Rim?.let { border(1.dp, it, shape) } ?: this
