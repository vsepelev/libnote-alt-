package com.college.libnote.ui.mascot

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

private data class DigitalStreamParticle(
    val startNormX: Float,
    val startNormY: Float,
    val curveOffset: Float,
    val speedFactor: Float,
    val sizeDp: Float,
    val depth: Float,
    val color: Color
)

private data class ConstellationStar(
    val normX: Float,
    val normY: Float,
    val sizeDp: Float,
    val phaseDelay: Float,
    val spinSpeed: Float,
    val isEightPoint: Boolean,
    val color: Color
)

private data class DigitalSceneBundle(
    val particles: List<DigitalStreamParticle>,
    val stars: List<ConstellationStar>
)

private fun generateEnhancedDigitalScene(darkTheme: Boolean): DigitalSceneBundle {
    val palette = if (darkTheme) {
        listOf(
            Color(0xFF4285F4),
            Color(0xFF9B72CB),
            Color(0xFF24C1E0),
            Color(0xFFD96570),
            Color(0xFF80DEEA),
            Color(0xFFFFFFFF)
        )
    } else {
        listOf(
            Color(0xFF2962FF),
            Color(0xFF7C4DFF),
            Color(0xFF00B8D4),
            Color(0xFFFF6D00),
            Color(0xFFEC407A),
            Color(0xFF3D5AFE)
        )
    }

    val particles = List(85) { idx ->
        val side = idx % 4
        val (nx, ny) = when (side) {
            0 -> Pair(Random.nextFloat(), Random.nextFloat() * 0.24f)
            1 -> Pair(Random.nextFloat(), 0.76f + Random.nextFloat() * 0.24f)
            2 -> Pair(Random.nextFloat() * 0.24f, Random.nextFloat())
            else -> Pair(0.76f + Random.nextFloat() * 0.24f, Random.nextFloat())
        }
        val depth = Random.nextFloat()
        DigitalStreamParticle(
            startNormX = nx,
            startNormY = ny,
            curveOffset = (Random.nextFloat() - 0.5f) * 0.52f,
            speedFactor = 0.80f + Random.nextFloat() * 0.38f,
            sizeDp = 1.6f + depth * 3.6f,
            depth = depth,
            color = palette.random()
        )
    }

    val stars = List(14) { idx ->
        val angle = (idx * (2f * PI.toFloat() / 14f)) + Random.nextFloat() * 0.35f
        val dist = 0.16f + Random.nextFloat() * 0.32f
        ConstellationStar(
            normX = (0.5f + cos(angle) * dist).coerceIn(0.08f, 0.92f),
            normY = (0.5f + sin(angle) * dist).coerceIn(0.08f, 0.92f),
            sizeDp = 8f + Random.nextFloat() * 16f,
            phaseDelay = Random.nextFloat() * 0.28f,
            spinSpeed = (Random.nextFloat() - 0.5f) * 90f,
            isEightPoint = idx % 3 == 0,
            color = palette.random()
        )
    }

    return DigitalSceneBundle(particles, stars)
}

private fun DrawScope.drawStarSpark(
    center: Offset,
    outerRadius: Float,
    rotationDeg: Float,
    alpha: Float,
    color: Color,
    isEightPoint: Boolean,
    blendMode: BlendMode,
    strokeWidthPx: Float = 1.5f
) {
    if (alpha <= 0.005f || outerRadius < 2f) return
    val innerR = outerRadius * 0.38f
    val glowR = (outerRadius * 2.6f).coerceAtLeast(8f)

    drawCircle(
        brush = Brush.radialGradient(
            0.0f to color.copy(alpha = 0.55f * alpha),
            0.55f to color.copy(alpha = 0.20f * alpha),
            1.0f to Color.Transparent,
            center = center,
            radius = glowR
        ),
        radius = glowR,
        center = center,
        blendMode = blendMode
    )

    rotate(degrees = rotationDeg, pivot = center) {
        val mainStar = Path().apply {
            moveTo(center.x, center.y - outerRadius)
            quadraticTo(center.x, center.y, center.x + outerRadius, center.y)
            quadraticTo(center.x, center.y, center.x, center.y + outerRadius)
            quadraticTo(center.x, center.y, center.x - outerRadius, center.y)
            quadraticTo(center.x, center.y, center.x, center.y - outerRadius)
            close()
        }
        drawPath(mainStar, color = color.copy(alpha = 0.45f * alpha), blendMode = blendMode)
        drawPath(
            mainStar,
            color = Color.White.copy(alpha = 0.92f * alpha),
            style = Stroke(width = strokeWidthPx, cap = StrokeCap.Round)
        )

        if (isEightPoint) {
            rotate(degrees = 45f, pivot = center) {
                val diagR = outerRadius * 0.65f
                val diagStar = Path().apply {
                    moveTo(center.x, center.y - diagR)
                    quadraticTo(center.x, center.y, center.x + diagR, center.y)
                    quadraticTo(center.x, center.y, center.x, center.y + diagR)
                    quadraticTo(center.x, center.y, center.x - diagR, center.y)
                    quadraticTo(center.x, center.y, center.x, center.y - diagR)
                    close()
                }
                drawPath(diagStar, color = color.copy(alpha = 0.35f * alpha), blendMode = blendMode)
                drawPath(
                    diagStar,
                    color = Color.White.copy(alpha = 0.75f * alpha),
                    style = Stroke(width = strokeWidthPx * 0.75f, cap = StrokeCap.Round)
                )
            }
        }

        val innerStar = Path().apply {
            moveTo(center.x, center.y - innerR)
            quadraticTo(center.x, center.y, center.x + innerR, center.y)
            quadraticTo(center.x, center.y, center.x, center.y + innerR)
            quadraticTo(center.x, center.y, center.x - innerR, center.y)
            quadraticTo(center.x, center.y, center.x, center.y - innerR)
            close()
        }
        drawPath(
            innerStar,
            color = color.copy(alpha = 0.80f * alpha),
            style = Stroke(width = strokeWidthPx * 0.7f, cap = StrokeCap.Round)
        )
    }

    val flareLen = outerRadius * 1.45f
    drawLine(
        color = Color.White.copy(alpha = 0.45f * alpha),
        start = Offset(center.x - flareLen, center.y),
        end = Offset(center.x + flareLen, center.y),
        strokeWidth = 1f,
        cap = StrokeCap.Round
    )
    drawLine(
        color = Color.White.copy(alpha = 0.45f * alpha),
        start = Offset(center.x, center.y - flareLen),
        end = Offset(center.x, center.y + flareLen),
        strokeWidth = 1f,
        cap = StrokeCap.Round
    )
}

@Composable
fun FarewellBackdropEffect(
    darkTheme: Boolean,
    modifier: Modifier = Modifier
) {
    val progressAnim = remember { Animatable(0f) }
    val sceneBundle = remember(darkTheme) { generateEnhancedDigitalScene(darkTheme) }
    val smoothEasing = remember { CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f) }

    LaunchedEffect(Unit) {
        progressAnim.snapTo(0f)
        progressAnim.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 2200, easing = smoothEasing)
        )
    }

    val p = progressAnim.value
    val backdropAlpha = (p / 0.25f).coerceIn(0f, 0.88f)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background.copy(alpha = backdropAlpha))
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            if (w <= 20f || h <= 20f || !w.isFinite() || !h.isFinite()) return@Canvas
            val center = Offset(w * 0.5f, h * 0.5f)
            val diagonal = hypot(w.toDouble(), h.toDouble()).toFloat().coerceAtLeast(20f)
            val blend = if (darkTheme) BlendMode.Screen else BlendMode.SrcOver
            val accentBlue = if (darkTheme) Color(0xFF4285F4) else Color(0xFF2962FF)
            val accentViolet = if (darkTheme) Color(0xFF9B72CB) else Color(0xFF7C4DFF)
            val accentCyan = if (darkTheme) Color(0xFF24C1E0) else Color(0xFF00B8D4)
            val accentCoral = if (darkTheme) Color(0xFFD96570) else Color(0xFFEC407A)
            val gridColor = if (darkTheme) Color(0xFF8AB4F8) else Color(0xFF5F6368)

            // 1. Цифровая сетка с двойной волной сканирования узлов
            val gridAlpha = sin((p / 0.72f).coerceIn(0f, 1f) * PI.toFloat()) * 0.16f
            if (gridAlpha > 0.002f) {
                val step = 34.dp.toPx().coerceAtLeast(24f)
                val cols = (w / step).toInt()
                val rows = (h / step).toInt()
                val scanR1 = diagonal * 0.68f * ((p / 0.72f).coerceIn(0f, 1f))
                val scanR2 = diagonal * 0.68f * (((p - 0.14f) / 0.72f).coerceIn(0f, 1f))
                for (c in 1..cols) {
                    drawLine(gridColor.copy(alpha = gridAlpha), Offset(c * step, 0f), Offset(c * step, h), 1f)
                }
                for (r in 1..rows) {
                    drawLine(gridColor.copy(alpha = gridAlpha), Offset(0f, r * step), Offset(w, r * step), 1f)
                }
                for (c in 1..cols) {
                    for (r in 1..rows) {
                        val pt = Offset(c * step, r * step)
                        val dist = hypot(pt.x - center.x, pt.y - center.y)
                        val hit1 = (1f - (abs(dist - scanR1) / (step * 2.4f))).coerceIn(0f, 1f)
                        val hit2 = (1f - (abs(dist - scanR2) / (step * 2.4f))).coerceIn(0f, 1f)
                        val totalHit = maxOf(hit1, hit2 * 0.8f)
                        if (totalHit > 0.05f) {
                            drawCircle(
                                color = accentCyan.copy(alpha = gridAlpha * 4.2f * totalHit),
                                radius = 1.8f + 2.6f * totalHit,
                                center = pt,
                                blendMode = blend
                            )
                        }
                    }
                }
            }
// 2. Потоки 85 частиц со световыми шлейфами
            val gatherT = ((p - 0.02f) / 0.50f).coerceIn(0f, 1f)
            val particleEnv = sin(gatherT * PI.toFloat()).coerceIn(0f, 1f)
            if (particleEnv > 0.005f) {
                sceneBundle.particles.forEach { pt ->
                    val localT = (gatherT * pt.speedFactor).coerceIn(0f, 1f)
                    val eased = localT * localT * (3f - 2f * localT)
                    val tailT = (localT - 0.14f).coerceAtLeast(0f)
                    val tailEased = tailT * tailT * (3f - 2f * tailT)
                    val sx = w * pt.startNormX
                    val sy = h * pt.startNormY
                    fun evalPos(tVal: Float): Offset {
                        val perpX = -(center.y - sy) * pt.curveOffset * (1f - tVal)
                        val perpY = (center.x - sx) * pt.curveOffset * (1f - tVal)
                        return Offset(
                            sx + (center.x - sx) * tVal + perpX,
                            sy + (center.y - sy) * tVal + perpY
                        )
                    }
                    val headPos = evalPos(eased)
                    val tailPos = evalPos(tailEased)
                    val r = (pt.sizeDp.dp.toPx() * (1f - 0.35f * eased)).coerceAtLeast(1.5f)
                    val alpha = particleEnv * (0.35f + pt.depth * 0.65f)
                    drawLine(
                        color = pt.color.copy(alpha = alpha * 0.60f),
                        start = tailPos,
                        end = headPos,
                        strokeWidth = r * 1.35f,
                        cap = StrokeCap.Round,
                        blendMode = blend
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            listOf(pt.color.copy(alpha = alpha * 0.9f), Color.Transparent),
                            center = headPos,
                            radius = r * 3.5f
                        ),
                        radius = r * 3.5f,
                        center = headPos,
                        blendMode = blend
                    )
                    drawCircle(Color.White.copy(alpha = alpha * 0.95f), radius = r * 0.7f, center = headPos)
                }
            }
// 3. Созвездие из 14 звёзд
            val starFieldT = ((p - 0.15f) / 0.72f).coerceIn(0f, 1f)
            if (starFieldT > 0.005f) {
                val activeStarCenters = mutableListOf<Pair<Offset, Float>>()
                sceneBundle.stars.forEach { star ->
                    val localLife = ((starFieldT - star.phaseDelay) / (1f - star.phaseDelay)).coerceIn(0f, 1f)
                    val starAlpha = sin(localLife * PI.toFloat()).coerceIn(0f, 1f)
                    if (starAlpha > 0.01f) {
                        val basePos = Offset(w * star.normX, h * star.normY)
                        val pushOut = 1f + localLife * 0.08f
                        val pos = Offset(
                            center.x + (basePos.x - center.x) * pushOut,
                            center.y + (basePos.y - center.y) * pushOut
                        )
                        val radiusPx = (star.sizeDp.dp.toPx() * (0.45f + 0.65f * starAlpha)).coerceAtLeast(4f)
                        activeStarCenters.add(Pair(pos, starAlpha))
                        drawStarSpark(
                            center = pos,
                            outerRadius = radiusPx,
                            rotationDeg = localLife * star.spinSpeed,
                            alpha = starAlpha * 0.90f,
                            color = star.color,
                            isEightPoint = star.isEightPoint,
                            blendMode = blend,
                            strokeWidthPx = 1.3.dp.toPx()
                        )
                    }
                }
                activeStarCenters.forEach { (starPos, sAlpha) ->
                    drawLine(
                        color = accentCyan.copy(alpha = 0.16f * sAlpha),
                        start = center,
                        end = starPos,
                        strokeWidth = 1.dp.toPx(),
                        blendMode = blend
                    )
                }
            }
// 4. Главная 8-лучевая ИИ-звезда и 3 орбитальных кольца
            val emblemT = ((p - 0.24f) / 0.56f).coerceIn(0f, 1f)
            val emblemAlpha = sin(emblemT * PI.toFloat()).coerceIn(0f, 1f)
            if (emblemAlpha > 0.005f) {
                val scale = 0.35f + 0.85f * sin(emblemT * PI.toFloat() * 0.65f)
                val outerR = (56.dp.toPx() * scale).coerceAtLeast(12f)
                val glowR = (outerR * 3.5f).coerceAtLeast(24f)
                drawCircle(
                    brush = Brush.radialGradient(
                        0.0f to accentBlue.copy(alpha = 0.55f * emblemAlpha),
                        0.42f to accentViolet.copy(alpha = 0.32f * emblemAlpha),
                        0.74f to accentCoral.copy(alpha = 0.16f * emblemAlpha),
                        1.0f to Color.Transparent,
                        center = center,
                        radius = glowR
                    ),
                    radius = glowR,
                    center = center,
                    blendMode = blend
                )
                val orbitR1 = outerR * 1.32f
                val orbitR2 = outerR * 1.64f
                val orbitR3 = outerR * 1.96f
                rotate(degrees = emblemT * 155f, pivot = center) {
                    drawArc(
                        color = accentCyan.copy(alpha = 0.70f * emblemAlpha),
                        startAngle = 0f,
                        sweepAngle = 115f,
                        useCenter = false,
                        topLeft = Offset(center.x - orbitR1, center.y - orbitR1),
                        size = Size(orbitR1 * 2f, orbitR1 * 2f),
                        style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round)
                    )
                    drawArc(
                        color = accentViolet.copy(alpha = 0.70f * emblemAlpha),
                        startAngle = 180f,
                        sweepAngle = 115f,
                        useCenter = false,
                        topLeft = Offset(center.x - orbitR1, center.y - orbitR1),
                        size = Size(orbitR1 * 2f, orbitR1 * 2f),
                        style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
                rotate(degrees = -emblemT * 110f, pivot = center) {
                    drawArc(
                        color = accentBlue.copy(alpha = 0.52f * emblemAlpha),
                        startAngle = 40f,
                        sweepAngle = 85f,
                        useCenter = false,
                        topLeft = Offset(center.x - orbitR2, center.y - orbitR2),
                        size = Size(orbitR2 * 2f, orbitR2 * 2f),
                        style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round)
                    )
                    drawArc(
                        color = accentCoral.copy(alpha = 0.52f * emblemAlpha),
                        startAngle = 220f,
                        sweepAngle = 85f,
                        useCenter = false,
                        topLeft = Offset(center.x - orbitR2, center.y - orbitR2),
                        size = Size(orbitR2 * 2f, orbitR2 * 2f),
                        style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
                rotate(degrees = emblemT * 75f, pivot = center) {
                    drawArc(
                        color = Color.White.copy(alpha = 0.35f * emblemAlpha),
                        startAngle = 90f,
                        sweepAngle = 60f,
                        useCenter = false,
                        topLeft = Offset(center.x - orbitR3, center.y - orbitR3),
                        size = Size(orbitR3 * 2f, orbitR3 * 2f),
                        style = Stroke(width = 1.dp.toPx(), cap = StrokeCap.Round)
                    )
                    drawArc(
                        color = Color.White.copy(alpha = 0.35f * emblemAlpha),
                        startAngle = 270f,
                        sweepAngle = 60f,
                        useCenter = false,
                        topLeft = Offset(center.x - orbitR3, center.y - orbitR3),
                        size = Size(orbitR3 * 2f, orbitR3 * 2f),
                        style = Stroke(width = 1.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
                drawStarSpark(
                    center = center,
                    outerRadius = outerR,
                    rotationDeg = (1f - emblemT) * -36f,
                    alpha = emblemAlpha,
                    color = accentCyan,
                    isEightPoint = true,
                    blendMode = blend,
                    strokeWidthPx = 2.2.dp.toPx()
                )
            }
// 5. Двойная хроматическая ударная волна раскрытия
            val waveT = ((p - 0.35f) / 0.65f).coerceIn(0f, 1f)
            if (waveT > 0.001f) {
                val waveR = (diagonal * 0.85f * waveT).coerceAtLeast(20f)
                val fade = (1f - waveT).pow(1.25f).coerceIn(0f, 1f)
                drawCircle(
                    brush = Brush.radialGradient(
                        0.0f to Color.Transparent,
                        0.40f to accentViolet.copy(alpha = 0.18f * fade),
                        0.66f to accentBlue.copy(alpha = 0.38f * fade),
                        0.82f to accentCyan.copy(alpha = 0.30f * fade),
                        0.93f to accentCoral.copy(alpha = 0.18f * fade),
                        1.0f to Color.Transparent,
                        center = center,
                        radius = waveR
                    ),
                    radius = waveR,
                    center = center,
                    blendMode = blend
                )
            }
        }
    }
}