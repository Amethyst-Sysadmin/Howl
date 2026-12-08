package dev.control.watch

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.wear.compose.material3.*

/** Presentation only. Real enabled state and the client's authorization checks never change. */
internal val LocalControlAppearance = staticCompositionLocalOf { false }

@Composable internal fun quietButtonColors(available: Boolean = true,
    colors: ButtonColors = ButtonDefaults.buttonColors()): ButtonColors =
    if (LocalControlAppearance.current && available) colors.copy(
        disabledContainerColor = colors.containerColor,
        disabledContentColor = colors.contentColor,
        disabledSecondaryContentColor = colors.secondaryContentColor,
        disabledIconColor = colors.iconColor,
    ) else colors

@Composable internal fun quietIconColors(available: Boolean = true): IconButtonColors {
    val colors = IconButtonDefaults.iconButtonColors()
    return if (LocalControlAppearance.current && available) colors.copy(
        disabledContainerColor = colors.containerColor,
        disabledContentColor = colors.contentColor,
    ) else colors
}

/** A short loss of feedback changes command authorization immediately, but not every button's paint. */
internal class ConnectionAppearance(private val clock: () -> Long) {
    private var lastReply: Long? = null
    fun replied() { lastReply = clock() }
    fun reset() { lastReply = null }
    fun connected(): Boolean = lastReply?.let { clock() - it < 8_000 } == true
}
