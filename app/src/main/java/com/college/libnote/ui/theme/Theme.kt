package com.college.libnote.ui.theme

import android.app.Activity
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.view.WindowCompat
import kotlin.math.hypot

private class CircularRevealShape(
    private val center: Offset?,
    private val progress: Float
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline {
        val origin = center ?: Offset(size.width * 0.9f, size.height * 0.06f)
        val maxRadius = hypot(size.width.toDouble(), size.height.toDouble()).toFloat() * 1.15f
        val radius = maxRadius * progress.coerceIn(0f, 1f)
        val path = Path().apply {
            addOval(Rect(center = origin, radius = radius))
        }
        return Outline.Generic(path)
    }
}

@Composable
fun LibnoteTheme(
    darkTheme: Boolean = false,
    waveOrigin: Offset? = null,
    waveTrigger: Int = 0,
    content: @Composable () -> Unit
) {
    var baseDarkTheme by remember { mutableStateOf(darkTheme) }
    val waveProgress = remember { Animatable(0f) }
    var isAnimating by remember { mutableStateOf(false) }

    LaunchedEffect(darkTheme, waveTrigger) {
        if (darkTheme != baseDarkTheme) {
            isAnimating = true
            waveProgress.snapTo(0f)
            waveProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 1200, easing = FastOutSlowInEasing)
            )
            baseDarkTheme = darkTheme
            isAnimating = false
        }
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !darkTheme
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // 1. Нижний слой: текущая (старая) тема — остаётся неизменной перед волной
        MaterialTheme(
            colorScheme = if (baseDarkTheme) darkColorScheme() else lightColorScheme(),
            typography = Typography,
            content = content
        )

        // 2. Верхний слой: новая тема — проявляется строго внутри круга после прохождения волны
        if (isAnimating) {
            val progress = waveProgress.value
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircularRevealShape(center = waveOrigin, progress = progress))
            ) {
                MaterialTheme(
                    colorScheme = if (darkTheme) darkColorScheme() else lightColorScheme(),
                    typography = Typography,
                    content = content
                )
            }

            // Мягкая световая кромка на самой границе волны
            Canvas(modifier = Modifier.fillMaxSize()) {
                val origin = waveOrigin ?: Offset(size.width * 0.9f, size.height * 0.06f)
                val maxRadius = hypot(size.width.toDouble(), size.height.toDouble()).toFloat() * 1.15f
                val currentRadius = (maxRadius * progress).coerceAtLeast(1f)
                val fadeOut = (1f - progress).coerceIn(0f, 1f)
                val edgeGlow = if (darkTheme) Color(0xFF7C9EFF) else Color(0xFFFFB74D)

                drawCircle(
                    brush = Brush.radialGradient(
                        0.85f to Color.Transparent,
                        0.96f to edgeGlow.copy(alpha = 0.35f * fadeOut),
                        1.0f to Color.Transparent,
                        center = origin,
                        radius = currentRadius
                    ),
                    radius = currentRadius,
                    center = origin
                )
            }
        }
    }
}
