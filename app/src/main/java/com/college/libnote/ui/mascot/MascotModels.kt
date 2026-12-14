package com.college.libnote.ui.mascot

import androidx.annotation.DrawableRes
import com.college.libnote.R

enum class MascotEmotion(
    @DrawableRes val drawableRes: Int,
    val cols: Int,
    val rows: Int,
    val totalFrames: Int,
    val frameDurationMs: Long,
    val isLooping: Boolean,
    val defaultBubble: String?,
    val sfxName: String?
) {
    IDLE(
        drawableRes = R.drawable.mascot_idle,
        cols = 5,
        rows = 5,
        totalFrames = 25,
        frameDurationMs = 110L,
        isLooping = true,
        defaultBubble = null,
        sfxName = null
    ),
    CURIOUS(
        drawableRes = R.drawable.mascot_curious,
        cols = 5,
        rows = 5,
        totalFrames = 25,
        frameDurationMs = 85L,
        isLooping = false,
        defaultBubble = "Ого, интересно! Записала в планы",
        sfxName = "sfx_curious"
    ),
    HAPPY(
        drawableRes = R.drawable.mascot_happy,
        cols = 5,
        rows = 5,
        totalFrames = 25,
        frameDurationMs = 85L,
        isLooping = false,
        defaultBubble = "Ура, приятного чтения!",
        sfxName = "sfx_happy"
    ),
    CELEBRATE(
        drawableRes = R.drawable.mascot_celebrate,
        cols = 5,
        rows = 4,
        totalFrames = 20,
        frameDurationMs = 95L,
        isLooping = false,
        defaultBubble = "Прочитано! Время тортика!",
        sfxName = "sfx_celebrate"
    ),
    CRYING(
        drawableRes = R.drawable.mascot_cry,
        cols = 5,
        rows = 5,
        totalFrames = 25,
        frameDurationMs = 90L,
        isLooping = false,
        defaultBubble = "Жалко, что бросили...",
        sfxName = "sfx_cry"
    ),
    INVITE_BOOK(
        drawableRes = R.drawable.mascot_book,
        cols = 5,
        rows = 5,
        totalFrames = 25,
        frameDurationMs = 85L,
        isLooping = false,
        defaultBubble = "Давай почитаем описание!",
        sfxName = "sfx_book"
    ),
    FAREWELL(
        drawableRes = R.drawable.mascot_bye,
        cols = 5,
        rows = 5,
        totalFrames = 25,
        frameDurationMs = 75L,
        isLooping = false,
        defaultBubble = "Уже уходишь? До встречи...",
        sfxName = "sfx_bye"
    )
}

data class MascotUiState(
    val emotion: MascotEmotion = MascotEmotion.IDLE,
    val bubbleText: String? = null,
    val eventId: Long = 0L
)
