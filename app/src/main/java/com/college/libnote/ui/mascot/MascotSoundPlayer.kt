package com.college.libnote.ui.mascot

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool

class MascotSoundPlayer(context: Context) {
    private val soundPool: SoundPool = SoundPool.Builder()
        .setMaxStreams(2)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        .build()

    private val loadedIds = mutableMapOf<String, Int>()
    private val readyIds = mutableSetOf<Int>()

    init {
        soundPool.setOnLoadCompleteListener { _, sampleId, status ->
            if (status == 0) readyIds.add(sampleId)
        }
        loadAvailableSounds(context)
    }

    @SuppressLint("DiscouragedApi")
    private fun loadAvailableSounds(context: Context) {
        MascotEmotion.entries.mapNotNull { it.sfxName }.distinct().forEach { name ->
            val resId = context.resources.getIdentifier(name, "raw", context.packageName)
            if (resId != 0) {
                loadedIds[name] = soundPool.load(context, resId, 1)
            }
        }
    }

    fun play(emotion: MascotEmotion) {
        val name = emotion.sfxName ?: return
        val soundId = loadedIds[name] ?: return
        if (soundId in readyIds) {
            soundPool.play(soundId, 0.7f, 0.7f, 1, 0, 1f)
        }
    }

    fun release() {
        soundPool.release()
    }
}
