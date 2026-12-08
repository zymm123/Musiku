package com.musikku

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.runtime.Composable

@Composable
fun <T> Crossfade(
    targetState: T,
    animationSpec: FiniteAnimationSpec<Float>,
    label: String,
    content: @Composable (T) -> Unit
) {
    Crossfade(
        targetState = targetState,
        animationSpec = animationSpec,
        label = label,
        content = content
    )
}
