package com.skyagent

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/**
 * The reference's toggle, not Material's: a 62 x 36 pill whose track goes solid ink when it is
 * on and ink at 22% when it is off, with a 26dp bone knob that slides 300ms on the out easing.
 * Drawn in a left-to-right island so the knob's travel is the same number in both directions.
 */
@Composable
fun SkyToggle(checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val travel = 62f - 26f - 5f - 5f
    val knob by animateDpAsState(
        targetValue = if (checked) travel.dp else 0.dp,
        animationSpec = tween(300, easing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)),
        label = "knob",
    )
    val track = if (checked) Color(Theme.INK) else Color(Theme.INK).copy(alpha = 0.22f)
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Layout(
            content = {
                Box(
                    Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(Color(Theme.BONE))
                )
            },
            modifier = modifier
                .size(width = 62.dp, height = 36.dp)
                .clip(RoundedCornerShape(36.dp))
                .background(track)
                .clickable { onChange(!checked) },
        ) { measurables, constraints ->
            val placeable = measurables.first().measure(constraints.copy(minWidth = 0, minHeight = 0))
            layout(62.dp.roundToPx(), 36.dp.roundToPx()) {
                placeable.place(5.dp.roundToPx() + knob.roundToPx(), 5.dp.roundToPx())
            }
        }
    }
}
