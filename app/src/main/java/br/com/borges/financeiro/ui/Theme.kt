package br.com.borges.financeiro.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/** Paleta semântica (validada para contraste em claro e escuro). */
object Palette {
    val Indigo = Color(0xFF4F46E5)
    val Violet = Color(0xFF7C3AED)
    val Paid = Color(0xFF059669)
    val Pending = Color(0xFFD97706)
    val Upcoming = Color(0xFF2563EB)
    val Overdue = Color(0xFFDC2626)
    val Neutral = Color(0xFF64748B)
    val Series = listOf(
        Color(0xFF4F46E5), Color(0xFF0891B2), Color(0xFF059669), Color(0xFFD97706),
        Color(0xFFDB2777), Color(0xFF7C3AED), Color(0xFF65A30D), Color(0xFFEA580C),
    )
}

private val Light = lightColorScheme(
    primary = Palette.Indigo, onPrimary = Color.White,
    primaryContainer = Color(0xFFE0E7FF), onPrimaryContainer = Color(0xFF1E1B4B),
    secondary = Palette.Violet, tertiary = Color(0xFF0891B2),
    background = Color(0xFFF7F8FC), surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFEEF0F7), surfaceContainer = Color(0xFFF1F3F9),
    surfaceContainerHigh = Color(0xFFEBEEF6), surfaceContainerLow = Color(0xFFFAFBFE),
    outlineVariant = Color(0xFFE2E5EF),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFA5B4FC), onPrimary = Color(0xFF1E1B4B),
    primaryContainer = Color(0xFF312E81), onPrimaryContainer = Color(0xFFE0E7FF),
    secondary = Color(0xFFC4B5FD), tertiary = Color(0xFF67E8F9),
    background = Color(0xFF0B1020), surface = Color(0xFF111729),
    surfaceVariant = Color(0xFF1C2338), surfaceContainer = Color(0xFF161D31),
    surfaceContainerHigh = Color(0xFF1C2439), surfaceContainerLow = Color(0xFF121829),
    outlineVariant = Color(0xFF283048),
)

@Composable
fun FinanceiroTheme(mode: String = "system", content: @Composable () -> Unit) {
    val dark = when (mode) { "dark" -> true; "light" -> false; else -> isSystemInDarkTheme() }
    val ctx = LocalContext.current
    val scheme = when {
        mode == "dynamic" && Build.VERSION.SDK_INT >= 31 ->
            if (isSystemInDarkTheme()) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> Dark
        else -> Light
    }
    MaterialTheme(
        colorScheme = scheme,
        shapes = Shapes(
            small = RoundedCornerShape(10.dp), medium = RoundedCornerShape(16.dp), large = RoundedCornerShape(22.dp),
        ),
        content = content,
    )
}

fun parseColor(hex: String?, fallback: Color = Palette.Indigo): Color = runCatching {
    val h = hex!!.trim().removePrefix("#")
    val full = if (h.length == 3) h.map { "$it$it" }.joinToString("") else h
    Color(("FF" + full.take(6)).toLong(16))
}.getOrDefault(fallback)
