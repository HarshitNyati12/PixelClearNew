package com.pixelclear.enhancer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object PixelEnhancer {

    fun enhanceImage(
        source: Bitmap,
        scaleFactor: Int = 2,
        clarityPercent: Int = 75
    ): Bitmap {
        val safeSource = constrainInput(source, maxDimension = 1400)
        val denoised = applyEdgePreservingDenoise(safeSource)
        val upscaled = progressiveUpscale(denoised, scaleFactor)
        if (denoised !== safeSource) denoised.recycle()

        val amount = 0.4f + (clarityPercent / 100f) * 1.45f
        val sharpened = applyUnsharpMaskAndContrast(upscaled, amount)
        if (upscaled !== sharpened) upscaled.recycle()

        if (safeSource !== source) safeSource.recycle()
        return sharpened
    }

    private fun constrainInput(bitmap: Bitmap, maxDimension: Int): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        val longest = max(w, h)
        if (longest <= maxDimension) {
            return bitmap.copy(Bitmap.Config.ARGB_8888, false)
        }
        val ratio = maxDimension.toFloat() / longest
        val newW = (w * ratio).roundToInt()
        val newH = (h * ratio).roundToInt()
        return Bitmap.createScaledBitmap(bitmap, newW, newH, true)
    }

    private fun progressiveUpscale(src: Bitmap, factor: Int): Bitmap {
        val targetW = src.width * factor
        val targetH = src.height * factor

        var current = src
        while (current.width * 1.5f < targetW) {
            val stepW = (current.width * 1.5f).roundToInt()
            val stepH = (current.height * 1.5f).roundToInt()
            val next = createFilteredScaledBitmap(current, stepW, stepH)
            if (current !== src) current.recycle()
            current = next
        }

        val finalBmp = createFilteredScaledBitmap(current, targetW, targetH)
        if (current !== src) current.recycle()
        return finalBmp
    }

    private fun createFilteredScaledBitmap(src: Bitmap, dstW: Int, dstH: Int): Bitmap {
        val output = Bitmap.createBitmap(dstW, dstH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG or Paint.ANTI_ALIAS_FLAG)
        val destRect = android.graphics.Rect(0, 0, dstW, dstH)
        canvas.drawBitmap(src, null, destRect, paint)
        return output
    }

    private fun applyEdgePreservingDenoise(src: Bitmap): Bitmap {
        val w = src.width
        val h = src.height
        val pixels = IntArray(w * h)
        val out = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)

        val threshold = 28

        for (y in 0 until h) {
            val rowOffset = y * w
            for (x in 0 until w) {
                val idx = rowOffset + x
                val c = pixels[idx]
                val a = (c ushr 24) and 0xFF
                val r0 = (c ushr 16) and 0xFF
                val g0 = (c ushr 8) and 0xFF
                val b0 = c and 0xFF

                var sumR = r0 * 4
                var sumG = g0 * 4
                var sumB = b0 * 4
                var weightSum = 4

                for (dy in -1..1) {
                    val ny = y + dy
                    if (ny < 0 || ny >= h) continue
                    val nRow = ny * w
                    for (dx in -1..1) {
                        if (dx == 0 && dy == 0) continue
                        val nx = x + dx
                        if (nx < 0 || nx >= w) continue

                        val nc = pixels[nRow + nx]
                        val nr = (nc ushr 16) and 0xFF
                        val ng = (nc ushr 8) and 0xFF
                        val nb = nc and 0xFF

                        val diff = (kotlin.math.abs(nr - r0) +
                                kotlin.math.abs(ng - g0) +
                                kotlin.math.abs(nb - b0)) / 3

                        if (diff < threshold) {
                            val weight = if (dx == 0 || dy == 0) 2 else 1
                            sumR += nr * weight
                            sumG += ng * weight
                            sumB += nb * weight
                            weightSum += weight
                        }
                    }
                }

                val fr = sumR / weightSum
                val fg = sumG / weightSum
                val fb = sumB / weightSum
                out[idx] = (a shl 24) or (fr shl 16) or (fg shl 8) or fb
            }
        }

        val result = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        result.setPixels(out, 0, w, 0, 0, w, h)
        return result
    }

    private fun applyUnsharpMaskAndContrast(src: Bitmap, amount: Float): Bitmap {
        val w = src.width
        val h = src.height
        val orig = IntArray(w * h)
        val blurred = IntArray(w * h)
        val out = IntArray(w * h)

        src.getPixels(orig, 0, w, 0, 0, w, h)

        val temp = IntArray(w * h)
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                val xPrev = max(0, x - 1)
                val xNext = min(w - 1, x + 1)

                val c0 = orig[row + xPrev]
                val c1 = orig[row + x]
                val c2 = orig[row + xNext]

                val r = (((c0 ushr 16) and 0xFF) + 2 * ((c1 ushr 16) and 0xFF) + ((c2 ushr 16) and 0xFF)) ushr 2
                val g = (((c0 ushr 8) and 0xFF) + 2 * ((c1 ushr 8) and 0xFF) + ((c2 ushr 8) and 0xFF)) ushr 2
                val b = ((c0 and 0xFF) + 2 * (c1 and 0xFF) + (c2 and 0xFF)) ushr 2

                temp[row + x] = (r shl 16) or (g shl 8) or b
            }
        }

        for (y in 0 until h) {
            val yPrev = max(0, y - 1) * w
            val yCurr = y * w
            val yNext = min(h - 1, y + 1) * w
            for (x in 0 until w) {
                val c0 = temp[yPrev + x]
                val c1 = temp[yCurr + x]
                val c2 = temp[yNext + x]

                val r = (((c0 ushr 16) and 0xFF) + 2 * ((c1 ushr 16) and 0xFF) + ((c2 ushr 16) and 0xFF)) ushr 2
                val g = (((c0 ushr 8) and 0xFF) + 2 * ((c1 ushr 8) and 0xFF) + ((c2 ushr 8) and 0xFF)) ushr 2
                val b = ((c0 and 0xFF) + 2 * (c1 and 0xFF) + (c2 and 0xFF)) ushr 2

                blurred[yCurr + x] = (r shl 16) or (g shl 8) or b
            }
        }

        val contrastFactor = 1.06f
        for (i in orig.indices) {
            val c = orig[i]
            val b = blurred[i]

            val a = (c ushr 24) and 0xFF
            val rO = (c ushr 16) and 0xFF
            val gO = (c ushr 8) and 0xFF
            val bO = c and 0xFF

            val rB = (b ushr 16) and 0xFF
            val gB = (b ushr 8) and 0xFF
            val bB = b and 0xFF

            val rSharp = rO + amount * (rO - rB)
            val gSharp = gO + amount * (gO - gB)
            val bSharp = bO + amount * (bO - bB)

            val rFinal = clamp(((rSharp - 128f) * contrastFactor + 128f).roundToInt())
            val gFinal = clamp(((gSharp - 128f) * contrastFactor + 128f).roundToInt())
            val bFinal = clamp(((bSharp - 128f) * contrastFactor + 128f).roundToInt())

            out[i] = (a shl 24) or (rFinal shl 16) or (gFinal shl 8) or bFinal
        }

        val result = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        result.setPixels(out, 0, w, 0, 0, w, h)
        return result
    }

    private fun clamp(value: Int): Int = max(0, min(255, value))
}