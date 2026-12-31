package com.shieldstream.tv.model

/** Tema visual de toda la app (colores de fondo, esquinas y bordes). Butaca tiene acento propio; los demás conservan el del perfil. */
enum class AppSkin {
    /** El de siempre. */
    BAMBI,

    /** Negro puro y paneles grises neutros, para teles OLED. */
    OLED,

    /** Tarjetas con borde de cristal, botones de píldora, esquinas más redondas y menú flotante. */
    GLASS,

    /** Geometría de Cristal con una paleta morada propia de KasiCine. */
    BUTACA,
    ;

    companion object {
        val DEFAULT = BUTACA

        fun fromName(name: String?): AppSkin = if (name == null) DEFAULT else entries.firstOrNull { it.name == name } ?: BAMBI
    }
}
