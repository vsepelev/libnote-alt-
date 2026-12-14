package com.college.libnote.ui.mascot

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@Composable
fun MascotOverlay(
    state: MascotUiState,
    visible: Boolean,
    showBubbles: Boolean,
    enableSfx: Boolean,
    onOneShotFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (!visible) return

    val context = LocalContext.current
    val latestOnFinished by rememberUpdatedState(onOneShotFinished)
    val latestEnableSfx by rememberUpdatedState(enableSfx)

    val soundPlayer = remember(context) { MascotSoundPlayer(context.applicationContext) }
    DisposableEffect(soundPlayer) {
        onDispose { soundPlayer.release() }
    }

    var activeSheet by remember { mutableStateOf<ImageBitmap?>(null) }
    var activeEmotion by remember { mutableStateOf(state.emotion) }
    var currentFrame by remember { mutableIntStateOf(0) }

    LaunchedEffect(state.emotion, state.eventId) {
        val targetEmotion = state.emotion
        val loaded = MascotSpriteCache.loadSheet(context, targetEmotion)
        if (loaded != null) {
            activeSheet = loaded
            activeEmotion = targetEmotion
            currentFrame = 0
        }

        if (latestEnableSfx && targetEmotion != MascotEmotion.IDLE) {
            soundPlayer.play(targetEmotion)
        }

        if (targetEmotion.isLooping) {
            while (isActive) {
                delay(targetEmotion.frameDurationMs)
                currentFrame = (currentFrame + 1) % targetEmotion.totalFrames
            }
        } else {
            for (frame in 0 until targetEmotion.totalFrames) {
                currentFrame = frame
                delay(targetEmotion.frameDurationMs)
            }
            if (targetEmotion != MascotEmotion.FAREWELL) {
                latestOnFinished()
            }
        }
    }

    // Без .clickable и .pointerInput — все нажатия проходят насквозь к экрану под маскотом
    Column(
        modifier = modifier
            .padding(end = 6.dp, bottom = 6.dp),
        horizontalAlignment = Alignment.End
    ) {
        AnimatedVisibility(
            visible = showBubbles && !state.bubbleText.isNullOrBlank(),
            enter = fadeIn() + scaleIn(initialScale = 0.85f),
            exit = fadeOut() + scaleOut(targetScale = 0.85f)
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
                tonalElevation = 4.dp,
                shadowElevation = 4.dp,
                shape = RoundedCornerShape(
                    topStart = 14.dp,
                    topEnd = 14.dp,
                    bottomStart = 14.dp,
                    bottomEnd = 4.dp
                ),
                modifier = Modifier
                    .widthIn(max = 185.dp)
                    .padding(bottom = 4.dp, end = 6.dp)
            ) {
                Text(
                    text = state.bubbleText.orEmpty(),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }

        val sheet = activeSheet
        if (sheet != null) {
            Canvas(modifier = Modifier.size(112.dp)) {
                val cols = activeEmotion.cols
                val rows = activeEmotion.rows
                val safeFrame = currentFrame.coerceIn(0, activeEmotion.totalFrames - 1)
                val col = safeFrame % cols
                val row = safeFrame / cols

                val cellW = sheet.width / cols
                val cellH = sheet.height / rows

                val aspect = cellW.toFloat() / cellH.toFloat()
                val dstW: Int
                val dstH: Int
                if (aspect >= 1f) {
                    dstW = size.width.toInt()
                    dstH = (size.width / aspect).toInt()
                } else {
                    dstH = size.height.toInt()
                    dstW = (size.height * aspect).toInt()
                }
                val offsetX = (size.width.toInt() - dstW) / 2
                val offsetY = size.height.toInt() - dstH

                drawImage(
                    image = sheet,
                    srcOffset = IntOffset(col * cellW, row * cellH),
                    srcSize = IntSize(cellW, cellH),
                    dstOffset = IntOffset(offsetX, offsetY),
                    dstSize = IntSize(dstW, dstH),
                    filterQuality = FilterQuality.Medium
                )
            }
        }
    }
}
