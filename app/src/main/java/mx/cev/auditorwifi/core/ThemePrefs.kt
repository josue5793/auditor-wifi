package mx.cev.auditorwifi.core

import android.content.Context
import androidx.compose.ui.graphics.Color

data class AppThemeOption(
    val id: String,
    val name: String,
    val background: Color,
    val surface: Color,
    val accent: Color,
    val onBackground: Color,
    val dark: Boolean,
)

object AppThemes {
    val options = listOf(
        AppThemeOption("azul", "Azul noche", Color(0xFF0B1220), Color(0xFF16213A), Color(0xFF38BDF8), Color(0xFFF8FAFC), true),
        AppThemeOption("verde", "Verde técnico", Color(0xFF071A12), Color(0xFF123524), Color(0xFF22C55E), Color(0xFFF0FDF4), true),
        AppThemeOption("morado", "Morado", Color(0xFF170B2E), Color(0xFF2A1850), Color(0xFFA78BFA), Color(0xFFFAF5FF), true),
        AppThemeOption("rojo", "Rojo alerta", Color(0xFF1F0A0A), Color(0xFF3B1515), Color(0xFFF87171), Color(0xFFFFF7F7), true),
        AppThemeOption("naranja", "Naranja", Color(0xFF1D1206), Color(0xFF3A2410), Color(0xFFFB923C), Color(0xFFFFF7ED), true),
        AppThemeOption("claro", "Claro", Color(0xFFF1F5F9), Color(0xFFFFFFFF), Color(0xFF0284C7), Color(0xFF0F172A), false),
        AppThemeOption("negro", "Negro total", Color(0xFF000000), Color(0xFF171717), Color(0xFFFACC15), Color(0xFFFFFFFF), true),
    )

    fun byId(id: String): AppThemeOption = options.firstOrNull { it.id == id } ?: options.first()
}

class ThemePrefs(context: Context) {
    private val prefs = context.getSharedPreferences("appearance", Context.MODE_PRIVATE)

    var themeId: String
        get() = prefs.getString("theme_id", "azul") ?: "azul"
        set(value) = prefs.edit().putString("theme_id", value).apply()
}
