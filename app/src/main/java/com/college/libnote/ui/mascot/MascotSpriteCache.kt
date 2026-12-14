package com.college.libnote.ui.mascot

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min

object MascotSpriteCache {
    private val cache = LruCache<Int, ImageBitmap>(3)

    suspend fun loadSheet(context: Context, emotion: MascotEmotion): ImageBitmap? {
        cache.get(emotion.drawableRes)?.let { return it }

        return withContext(Dispatchers.Default) {
            cache.get(emotion.drawableRes)?.let { return@withContext it }

            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeResource(context.resources, emotion.drawableRes, boundsOpts)
            if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) return@withContext null

            var sampleSize = 1
            while (boundsOpts.outWidth / sampleSize > 1400) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inMutable = true
                inScaled = false
            }

            val bitmap = BitmapFactory.decodeResource(context.resources, emotion.drawableRes, decodeOpts)
                ?: return@withContext null

            stripOuterWhiteBackgroundIfNeeded(bitmap, emotion.cols, emotion.rows)

            val imageBitmap = bitmap.asImageBitmap()
            cache.put(emotion.drawableRes, imageBitmap)
            imageBitmap
        }
    }

    private fun stripOuterWhiteBackgroundIfNeeded(bitmap: Bitmap, cols: Int, rows: Int) {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)

        // Если фон уже прозрачный (как в подготовленных .webp), пропускаем обработку мгновенно
        if (Color.alpha(pixels[0]) < 20) return

        val visited = BooleanArray(w * h)
        val queue = IntArray(w * h)

        fun isBgWhite(px: Int): Boolean {
            val a = (px ushr 24) and 0xFF
            if (a < 20) return true
            val r = (px ushr 16) and 0xFF
            val g = (px ushr 8) and 0xFF
            val b = px and 0xFF
            val mx = max(r, max(g, b))
            val mn = min(r, min(g, b))
            return r >= 230 && g >= 230 && b >= 230 && (mx - mn) <= 24
        }

        val cellW = w / cols
        val cellH = h / rows

        for (row in 0 until rows) {
            val y0 = row * cellH
            val y1 = if (row == rows - 1) h else (row + 1) * cellH
            for (col in 0 until cols) {
                val x0 = col * cellW
                val x1 = if (col == cols - 1) w else (col + 1) * cellW

                var head = 0
                var tail = 0

                fun enqueueIfBg(x: Int, y: Int) {
                    val idx = y * w + x
                    if (!visited[idx] && isBgWhite(pixels[idx])) {
                        visited[idx] = true
                        queue[tail++] = idx
                    }
                }

                for (x in x0 until x1) {
                    enqueueIfBg(x, y0)
                    enqueueIfBg(x, y1 - 1)
                }
                for (y in y0 until y1) {
                    enqueueIfBg(x0, y)
                    enqueueIfBg(x1 - 1, y)
                }

                while (head < tail) {
                    val idx = queue[head++]
                    pixels[idx] = 0x00000000
                    val x = idx % w
                    val y = idx / w

                    if (x > x0) enqueueIfBg(x - 1, y)
                    if (x + 1 < x1) enqueueIfBg(x + 1, y)
                    if (y > y0) enqueueIfBg(x, y - 1)
                    if (y + 1 < y1) enqueueIfBg(x, y + 1)
                }
            }
        }

        bitmap.setPixels(pixels, 0, w, 0, 0, w, h)
    }
}
