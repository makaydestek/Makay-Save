package com.makay.save.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Android TV / D-pad modu (Leanback veya kullanıcı tercihi). */
val LocalIsTvMode = compositionLocalOf { false }

/** Cihazın Leanback (TV) olup olmadığını cihaz özelliklerinden okur. */
object TvSystem {
    @Volatile
    var isTv: Boolean = false

    fun detect(context: android.content.Context): Boolean {
        val pm = context.applicationContext.packageManager
        return pm.hasSystemFeature("android.software.leanback") ||
            pm.hasSystemFeature("android.hardware.type.television")
    }
}

/** TV modunda ilk odak alacak FocusRequester. */
@Composable
fun rememberTvFocusRequester(): FocusRequester = remember { FocusRequester() }

/** TV modunda D-pad odak çerçevesi (dolgu + kenarlık). */
fun Modifier.tvFocusFrame(corner: Dp = 12.dp, accent: Color = Color(0xFF3F8CFF)): Modifier = composed {
    if (!LocalIsTvMode.current) return@composed this
    var isFocused by remember { androidx.compose.runtime.mutableStateOf(false) }
    this
        .onFocusChanged { isFocused = it.isFocused }
        .border(
            width = if (isFocused) 3.dp else 1.dp,
            color = if (isFocused) accent else Color.Transparent,
            shape = RoundedCornerShape(corner)
        )
}

/** TV modunda bir öğeye ilk odağı atar. */
fun Modifier.tvInitialFocus(requester: FocusRequester): Modifier = composed {
    if (LocalIsTvMode.current) this.focusRequester(requester) else this
}

/** TV modunda D-pad ile gezinilebilir kart (odaklanınca mavi çerçeve). */
@Composable
fun TvFocusableCard(
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(16.dp)
    androidx.compose.material3.Surface(
        onClick = onClick,
        interactionSource = interaction,
        shape = shape,
        color = if (focused) Color(0xFF1E3A8A) else androidx.compose.material3.MaterialTheme.colorScheme.surface,
        modifier = modifier
            .clip(shape)
            .then(if (focused) Modifier.border(2.dp, Color(0xFF3F8CFF), shape) else Modifier)
    ) {
        content()
    }
}
