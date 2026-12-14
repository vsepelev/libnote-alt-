package com.college.libnote.ui.theme

import android.app.Activity
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

private val DeepVoidDarkScheme = darkColorScheme(
    background = Color(0xFF06080F),
    surface = Color(0xFF090C15),
    surfaceVariant = Color(0xFF121726),
    surfaceContainer = Color(0xFF0E1320),
    surfaceContainerLow = Color(0xFF0A0E18),
    surfaceContainerHigh = Color(0xFF161D2F),
    primary = Color(0xFF7CA8FF),
    secondary = Color(0xFFB39DDB),
    tertiary = Color(0xFF4DD0E1),
    onBackground = Color(0xFFECEFF6),
    onSurface = Color(0xFFECEFF6)
)

private data class WaveDistortionParams(
    val lobesA: Int,
    val lobesB: Int,
    val ampA: Float,
    val ampB: Float,
    val phaseOffset: Float,
    val spinDir: Float,
    val primaryColor: Color,
    val secondaryColor: Color,
    val accentColor: Color
)

private data class FlowStreamWave(
    val startNormX: Float,
    val startNormY: Float,
    val flowAngleRad: Float,
    val lengthDp: Float,
    val halfThicknessDp: Float,
    val waveAmplitudeDp: Float,
    val waveFrequency: Float,
    val secondHarmonicAmp: Float,
    val phaseOffset: Float,
    val phaseSpeed: Float,
    val extraDelay: Float,
    val lifeDurationScale: Float,
    val primaryColor: Color,
    val secondaryColor: Color
)

private fun smoothStep(edge0: Float, edge1: Float, x: Float): Float {
    val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

private fun getStarPalette(darkTheme: Boolean): List<Color> {
    return if (darkTheme) {
        listOf(
            Color(0xFF2979FF),
            Color(0xFFAA00FF),
            Color(0xFF00E5FF),
            Color(0xFFFF1744),
            Color(0xFF651FFF)
        )
    } else {
        listOf(
            Color(0xFF2962FF),
            Color(0xFF7C4DFF),
            Color(0xFF00B8D4),
            Color(0xFFEC407A),
            Color(0xFF3D5AFE)
        )
    }
}

private fun generateStarPaletteWaveParams(darkTheme: Boolean): WaveDistortionParams {
    val starColors = getStarPalette(darkTheme).shuffled()
    return WaveDistortionParams(
        lobesA = Random.nextInt(4, 8),
        lobesB = Random.nextInt(7, 13),
        ampA = 0.045f + Random.nextFloat() * 0.035f,
        ampB = 0.020f + Random.nextFloat() * 0.020f,
        phaseOffset = Random.nextFloat() * 2f * PI.toFloat(),
        spinDir = if (Random.nextBoolean()) 1f else -1f,
        primaryColor = starColors[0],
        secondaryColor = starColors[1],
        accentColor = starColors[2]
    )
}

private fun generateFlowStreamWaves(darkTheme: Boolean): List<FlowStreamWave> {
    val palette = getStarPalette(darkTheme)
    return List(12) { idx ->
        val angle = (idx * (2f * PI.toFloat() / 12f)) + Random.nextFloat() * 0.45f
        val dist = 0.14f + Random.nextFloat() * 0.36f
        val nx = (0.5f + cos(angle) * dist).coerceIn(0.08f, 0.92f)
        val ny = (0.5f + sin(angle) * dist).coerceIn(0.08f, 0.92f)

        val tangentAngle = angle + (PI.toFloat() * 0.5f) * (if (idx % 2 == 0) 1f else -1f) +
                (Random.nextFloat() - 0.5f) * 0.65f

        val c1 = palette[idx % palette.size]
        val c2 = palette[(idx + 2) % palette.size]

        FlowStreamWave(
            startNormX = nx,
            startNormY = ny,
            flowAngleRad = tangentAngle,
            lengthDp = 54f + Random.nextFloat() * 62f,
            halfThicknessDp = 8.5f + Random.nextFloat() * 6.5f,
            waveAmplitudeDp = 4.5f + Random.nextFloat() * 7.5f,
            waveFrequency = 1.1f + Random.nextFloat() * 1.4f,
            secondHarmonicAmp = 0.22f + Random.nextFloat() * 0.30f,
            phaseOffset = Random.nextFloat() * 2f * PI.toFloat(),
            phaseSpeed = (if (idx % 2 == 0) 1f else -1f) * (3.8f + Random.nextFloat() * 2.2f),
            extraDelay = Random.nextFloat() * 0.16f,
            lifeDurationScale = 0.74f + Random.nextFloat() * 0.24f,
            primaryColor = c1,
            secondaryColor = c2
        )
    }
}

private fun evalInwardWaveRadius(
    baseRadius: Float,
    theta: Float,
    params: WaveDistortionParams,
    progress: Float
): Float {
    if (baseRadius <= 0.5f) return 0f
    val damping = (1f - smoothStep(0.45f, 1.0f, progress))
    val phase = params.phaseOffset + progress * 2.2f * params.spinDir
    val waveMod = sin(params.lobesA * theta + phase) * params.ampA * damping +
            cos(params.lobesB * theta - phase * 1.3f) * params.ampB * damping
    return (baseRadius * (1f + waveMod)).coerceAtLeast(0f)
}

private fun buildInwardWaveContour(
    center: Offset,
    baseRadius: Float,
    params: WaveDistortionParams,
    progress: Float,
    segments: Int = 96
): Path {
    val path = Path()
    val step = (2f * PI.toFloat()) / segments
    for (i in 0..segments) {
        val theta = i * step
        val r = evalInwardWaveRadius(baseRadius, theta, params, progress)
        val x = center.x + cos(theta) * r
        val y = center.y + sin(theta) * r
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    return path
}

private fun buildVolumetricOvalPath(
    center: Offset,
    lengthPx: Float,
    amplitudePx: Float,
    halfThicknessPx: Float,
    stream: FlowStreamWave,
    progress: Float,
    segments: Int = 40
): Path {
    val path = Path()
    val dirX = cos(stream.flowAngleRad)
    val dirY = sin(stream.flowAngleRad)
    val perpX = -dirY
    val perpY = dirX
    val dynamicPhase = stream.phaseOffset + progress * stream.phaseSpeed

    for (i in 0..segments) {
        val t = i.toFloat() / segments.toFloat()
        val along = (t - 0.5f) * lengthPx
        val sinEnv = sin(t * PI.toFloat()).coerceIn(0f, 1f)
        val ovalProfile = sinEnv.pow(0.68f)
        val centerWave = amplitudePx * sinEnv * (
                sin(t * stream.waveFrequency * 2f * PI.toFloat() + dynamicPhase) +
                        stream.secondHarmonicAmp * cos(t * stream.waveFrequency * 3.1f * PI.toFloat() - dynamicPhase * 1.15f)
                )
        val offset = centerWave + halfThicknessPx * ovalProfile

        val x = center.x + dirX * along + perpX * offset
        val y = center.y + dirY * along + perpY * offset
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }

    for (i in segments downTo 0) {
        val t = i.toFloat() / segments.toFloat()
        val along = (t - 0.5f) * lengthPx
        val sinEnv = sin(t * PI.toFloat()).coerceIn(0f, 1f)
        val ovalProfile = sinEnv.pow(0.68f)
        val centerWave = amplitudePx * sinEnv * (
                sin(t * stream.waveFrequency * 2f * PI.toFloat() + dynamicPhase) +
                        stream.secondHarmonicAmp * cos(t * stream.waveFrequency * 3.1f * PI.toFloat() - dynamicPhase * 1.15f)
                )
        val offset = centerWave - halfThicknessPx * ovalProfile

        val x = center.x + dirX * along + perpX * offset
        val y = center.y + dirY * along + perpY * offset
        path.lineTo(x, y)
    }

    path.close()
    return path
}

private fun buildOvalHighlightPath(
    center: Offset,
    lengthPx: Float,
    amplitudePx: Float,
    halfThicknessPx: Float,
    stream: FlowStreamWave,
    progress: Float,
    segments: Int = 28
): Path {
    val path = Path()
    val dirX = cos(stream.flowAngleRad)
    val dirY = sin(stream.flowAngleRad)
    val perpX = -dirY
    val perpY = dirX
    val dynamicPhase = stream.phaseOffset + progress * stream.phaseSpeed

    for (i in 0..segments) {
        val t = 0.15f + (i.toFloat() / segments.toFloat()) * 0.70f
        val along = (t - 0.5f) * lengthPx
        val sinEnv = sin(t * PI.toFloat()).coerceIn(0f, 1f)
        val ovalProfile = sinEnv.pow(0.68f)
        val centerWave = amplitudePx * sinEnv * (
                sin(t * stream.waveFrequency * 2f * PI.toFloat() + dynamicPhase) +
                        stream.secondHarmonicAmp * cos(t * stream.waveFrequency * 3.1f * PI.toFloat() - dynamicPhase * 1.15f)
                )
        val offset = centerWave + halfThicknessPx * 0.52f * ovalProfile

        val x = center.x + dirX * along + perpX * offset
        val y = center.y + dirY * along + perpY * offset
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    return path
}

private class InwardWaveRevealShape(
    private val progress: Float,
    private val params: WaveDistortionParams
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline {
        val center = Offset(size.width * 0.5f, size.height * 0.5f)
        val maxRadius = hypot(size.width * 0.5, size.height * 0.5).toFloat() * 1.12f
        val currentRadius = maxRadius * (1f - progress.coerceIn(0f, 1f))
        val path = Path().apply {
            fillType = PathFillType.EvenOdd
            addRect(Rect(0f, 0f, size.width, size.height))
            if (currentRadius > 1f) {
                addPath(buildInwardWaveContour(center, currentRadius, params, progress))
            }
        }
        return Outline.Generic(path)
    }
}
private class PassedZoneFlowStreamsShape(
    private val streams: List<FlowStreamWave>,
    private val progress: Float
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline {
        val center = Offset(size.width * 0.5f, size.height * 0.5f)
        val maxWaveR = hypot(size.width * 0.5, size.height * 0.5).toFloat() * 1.12f
        val currentWaveR = maxWaveR * (1f - progress.coerceIn(0f, 1f))
        val travelDist = with(density) { 32.dp.toPx() }
        val path = Path()
        streams.forEach { stream ->
            val startPos = Offset(size.width * stream.startNormX, size.height * stream.startNormY)
            val distFromCenter = hypot(startPos.x - center.x, startPos.y - center.y)
            val passTrigger = (1f - (distFromCenter / maxWaveR)).coerceIn(0f, 0.78f) + stream.extraDelay
            val window = ((1f - passTrigger) * stream.lifeDurationScale).coerceAtLeast(0.18f)
            val localLife = ((progress - passTrigger) / window).coerceIn(0f, 1f)
            if (localLife in 0.02f..0.98f && distFromCenter > currentWaveR) {
                val rIn = smoothStep(0.0f, 0.22f, localLife)
                val rOut = 1f - smoothStep(0.42f, 1.0f, localLife)
                val lifeScale = rIn * rOut
                val glideT = 1f - (1f - localLife).pow(1.6f)
                val pos = Offset(
                    startPos.x + cos(stream.flowAngleRad) * travelDist * glideT,
                    startPos.y + sin(stream.flowAngleRad) * travelDist * glideT
                )
                val lenPx = with(density) { stream.lengthDp.dp.toPx() } * (0.45f + 0.65f * glideT)
                val ampPx = with(density) { stream.waveAmplitudeDp.dp.toPx() } * (0.6f + 0.4f * lifeScale)
                val halfThick = with(density) { stream.halfThicknessDp.dp.toPx() } * (0.4f + 0.6f * lifeScale)
                if (lenPx > 8f && halfThick > 1.5f) {
                    path.addPath(buildVolumetricOvalPath(pos, lenPx, ampPx, halfThick, stream, progress))
                }
            }
        }
        return Outline.Generic(path)
    }
}
@Composable
fun LibnoteTheme(
    darkTheme: Boolean = false,
    @Suppress("UNUSED_PARAMETER") waveOrigin: Offset? = null,
    @Suppress("UNUSED_PARAMETER") waveTrigger: Int = 0,
    onAnimationFinished: () -> Unit = {},
    content: @Composable () -> Unit
) {
    var baseDarkTheme by remember { mutableStateOf(darkTheme) }
    val waveProgress = remember { Animatable(0f) }
    var isAnimating by remember { mutableStateOf(false) }
    var waveParams by remember { mutableStateOf(generateStarPaletteWaveParams(darkTheme)) }
    var flowStreams by remember { mutableStateOf(generateFlowStreamWaves(darkTheme)) }
    val smoothEasing = remember { CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f) }
    LaunchedEffect(darkTheme) {
        if (darkTheme != baseDarkTheme && !isAnimating) {
            waveParams = generateStarPaletteWaveParams(darkTheme)
            flowStreams = generateFlowStreamWaves(darkTheme)
            isAnimating = true
            try {
                waveProgress.snapTo(0f)
                waveProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 2350, easing = smoothEasing)
                )
            } finally {
                baseDarkTheme = darkTheme
                isAnimating = false
                onAnimationFinished()
            }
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
        val progress = waveProgress.value
// 1. Нижний слой: старая тема в центре до прихода волны
        MaterialTheme(
            colorScheme = if (baseDarkTheme) DeepVoidDarkScheme else lightColorScheme(),
            typography = Typography,
            content = content
        )
// 2. Верхний слой: новая тема накатывает со всех сторон к центру попиксельно
        if (isAnimating) {
            val distortionIn = smoothStep(0.0f, 0.28f, progress)
            val distortionOut = 1f - smoothStep(0.58f, 1.0f, progress)
            val distortionPulse = (distortionIn * distortionOut).coerceIn(0f, 1f)
            val subtleScale = 1f + distortionPulse * 0.015f
            val subtleBlur = (distortionPulse * 2.8f).dp
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(InwardWaveRevealShape(progress = progress, params = waveParams))
                    .graphicsLayer {
                        scaleX = subtleScale
                        scaleY = subtleScale
                    }
                    .then(if (subtleBlur > 0.15.dp) Modifier.blur(subtleBlur) else Modifier)
            ) {
                MaterialTheme(
                    colorScheme = if (darkTheme) DeepVoidDarkScheme else lightColorScheme(),
                    typography = Typography,
                    content = content
                )
            }
// 2.1. Объёмное оптическое преломление интерфейса внутри продолговатых овалов
            val streamDistortionFade = 1f - smoothStep(0.65f, 1.0f, progress)
            if (streamDistortionFade > 0.02f) {
                val streamBlur = (4.2f * streamDistortionFade).dp
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(PassedZoneFlowStreamsShape(streams = flowStreams, progress = progress))
                        .graphicsLayer {
                            scaleX = 1f + 0.042f * streamDistortionFade
                            scaleY = scaleX
                        }
                        .then(if (streamBlur > 0.15.dp) Modifier.blur(streamBlur) else Modifier)
                ) {
                    MaterialTheme(
                        colorScheme = if (darkTheme) DeepVoidDarkScheme else lightColorScheme(),
                        typography = Typography,
                        content = content
                    )
                }
            }
// 3. Световой фронт главной волны + объёмные продолговатые овалы течения
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                if (w <= 20f || h <= 20f || !w.isFinite() || !h.isFinite()) return@Canvas
                val center = Offset(w * 0.5f, h * 0.5f)
                val maxRadius = hypot(w * 0.5, h * 0.5).toFloat() * 1.12f
                val currentRadius = (maxRadius * (1f - progress)).coerceAtLeast(1f)
                val blend = if (darkTheme) BlendMode.Screen else BlendMode.SrcOver
                val globalFadeOut = 1f - smoothStep(0.68f, 1.0f, progress)
                val travelDist = 34.dp.toPx()
// А. Объёмные продолговатые волнистые овалы течения
                flowStreams.forEach { stream ->
                    val startPos = Offset(w * stream.startNormX, h * stream.startNormY)
                    val distFromCenter = hypot(startPos.x - center.x, startPos.y - center.y)
                    val passTrigger = (1f - (distFromCenter / maxRadius)).coerceIn(0f, 0.78f) + stream.extraDelay
                    val window = ((1f - passTrigger) * stream.lifeDurationScale).coerceAtLeast(0.18f)
                    val localLife = ((progress - passTrigger) / window).coerceIn(0f, 1f)
                    if (localLife in 0.01f..0.99f && distFromCenter > currentRadius) {
                        val rIn = smoothStep(0.0f, 0.22f, localLife)
                        val rOut = (1f - smoothStep(0.32f, 1.0f, localLife)).pow(1.45f)
                        val streamAlpha = (rIn * rOut * globalFadeOut).coerceIn(0f, 1f)
                        if (streamAlpha > 0.004f) {
                            val glideT = 1f - (1f - localLife).pow(1.7f)
                            val pos = Offset(
                                startPos.x + cos(stream.flowAngleRad) * travelDist * glideT,
                                startPos.y + sin(stream.flowAngleRad) * travelDist * glideT
                            )
                            val lenPx = (stream.lengthDp.dp.toPx() * (0.45f + 0.65f * glideT)).coerceAtLeast(10f)
                            val ampPx = stream.waveAmplitudeDp.dp.toPx() * (0.65f + 0.35f * rOut)
                            val halfThick = (stream.halfThicknessDp.dp.toPx() * (0.45f + 0.55f * rOut)).coerceAtLeast(2f)
                            val widthFade = 0.30f + 0.70f * rOut
                            val shimmerMix = (sin(localLife * 2.5f * PI.toFloat() + stream.phaseOffset) + 1f) * 0.5f
                            val cMain = if (shimmerMix > 0.5f) stream.primaryColor else stream.secondaryColor
                            val cSub = if (shimmerMix > 0.5f) stream.secondaryColor else stream.primaryColor
                            val ovalPath = buildVolumetricOvalPath(pos, lenPx, ampPx, halfThick, stream, progress)
// 1. Внутренняя объёмная градиентная заливка продолговатого овала
                            val glowRadius = (lenPx * 0.62f).coerceAtLeast(12f)
                            drawPath(
                                path = ovalPath,
                                brush = Brush.radialGradient(
                                    0.0f to cMain.copy(alpha = 0.36f * streamAlpha),
                                    0.65f to cSub.copy(alpha = 0.22f * streamAlpha),
                                    1.0f to Color.Transparent,
                                    center = pos,
                                    radius = glowRadius
                                ),
                                blendMode = blend
                            )
// 2. Внешний мягкий ореол по контуру овала
                            drawPath(
                                path = ovalPath,
                                color = cSub.copy(alpha = 0.28f * streamAlpha),
                                style = Stroke(
                                    width = (7.dp.toPx() * widthFade).coerceAtLeast(0.6f),
                                    join = StrokeJoin.Round
                                ),
                                blendMode = blend
                            )
// 3. Чёткая световая оболочка объёмного овала
                            drawPath(
                                path = ovalPath,
                                color = cMain.copy(alpha = 0.62f * streamAlpha),
                                style = Stroke(
                                    width = (1.8.dp.toPx() * widthFade).coerceAtLeast(0.4f),
                                    join = StrokeJoin.Round
                                ),
                                blendMode = blend
                            )
// 4. Внутренний стеклянный блик вдоль верхней дуги овала
                            val highlightPath = buildOvalHighlightPath(pos, lenPx, ampPx, halfThick, stream, progress)
                            drawPath(
                                path = highlightPath,
                                color = Color.White.copy(alpha = 0.50f * streamAlpha),
                                style = Stroke(
                                    width = (1.3.dp.toPx() * widthFade).coerceAtLeast(0.35f),
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round
                                )
                            )
                        }
                    }
                }
// Б. Мягкий радиальный перелив вдоль главного сжимающегося кольца
                val mainIn = smoothStep(0.0f, 0.18f, progress)
                val mainOut = (1f - smoothStep(0.55f, 0.96f, progress)).pow(1.35f)
                val mainEnvelope = (mainIn * mainOut).coerceIn(0f, 1f)
                if (mainEnvelope > 0.004f) {
                    val glowOuterR = (currentRadius + 55.dp.toPx()).coerceAtLeast(12f)
                    val innerStop = ((currentRadius - 35.dp.toPx()) / glowOuterR).coerceIn(0f, 0.85f)
                    val midStop = (currentRadius / glowOuterR).coerceIn(innerStop + 0.02f, 0.96f)
                    drawCircle(
                        brush = Brush.radialGradient(
                            0.0f to Color.Transparent,
                            innerStop to Color.Transparent,
                            midStop to waveParams.primaryColor.copy(alpha = 0.40f * mainEnvelope),
                            ((midStop + 1f) * 0.5f) to waveParams.secondaryColor.copy(alpha = 0.26f * mainEnvelope),
                            1.0f to Color.Transparent,
                            center = center,
                            radius = glowOuterR
                        ),
                        radius = glowOuterR,
                        center = center,
                        blendMode = blend
                    )
// В. Контур главной сходящейся волны
                    if (currentRadius > 4f) {
                        val mainWidthFade = 0.30f + 0.70f * mainOut
                        val contourPath = buildInwardWaveContour(center, currentRadius, waveParams, progress)
                        drawPath(
                            path = contourPath,
                            color = waveParams.secondaryColor.copy(alpha = 0.36f * mainEnvelope),
                            style = Stroke(width = (16.dp.toPx() * mainWidthFade).coerceAtLeast(1f), join = StrokeJoin.Round),
                            blendMode = blend
                        )
                        drawPath(
                            path = contourPath,
                            color = waveParams.primaryColor.copy(alpha = 0.68f * mainEnvelope),
                            style = Stroke(width = (5.dp.toPx() * mainWidthFade).coerceAtLeast(0.8f), join = StrokeJoin.Round),
                            blendMode = blend
                        )
                        drawPath(
                            path = contourPath,
                            color = Color.White.copy(alpha = 0.60f * mainEnvelope),
                            style = Stroke(width = (1.5.dp.toPx() * mainWidthFade).coerceAtLeast(0.4f), join = StrokeJoin.Round)
                        )
                    }
                }
            }
        }
    }
}
