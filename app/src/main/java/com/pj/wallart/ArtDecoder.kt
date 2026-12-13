package com.pj.wallart

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** A decoded image ready to show: [image] sized for the screen, [backdrop] a tiny blurred copy. */
class Decoded(val image: Bitmap, val backdrop: Bitmap?, val crop: Boolean)

object ArtDecoder {

    /**
     * Decodes [file] to roughly the screen size ([screenW] x [screenH]), never the full
     * resolution of a large file, and applies the EXIF rotation of phone photos.
     *
     * [fit]: "contain" shows the whole image on a blurred backdrop; "cover" fills the
     * screen, cropping the edges; "auto" fills only when the image is within 12% of the
     * screen's shape, so a painting is never cut badly.
     */
    fun decode(file: File, screenW: Int, screenH: Int, fit: String): Decoded? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val rotation = exifRotation(file)
        val turned = rotation == 90 || rotation == 270
        val w = if (turned) bounds.outHeight else bounds.outWidth
        val h = if (turned) bounds.outWidth else bounds.outHeight

        val screenAspect = screenW.toFloat() / screenH
        val aspect = w.toFloat() / h
        val crop = when (fit) {
            "cover" -> true
            "contain" -> false
            else -> abs(aspect / screenAspect - 1f) < 0.12f
        }
        val scale = if (crop) max(screenW.toFloat() / w, screenH.toFloat() / h)
                    else min(screenW.toFloat() / w, screenH.toFloat() / h)
        val targetW = max(1, (w * scale).roundToInt())
        val targetH = max(1, (h * scale).roundToInt())

        // Biggest power-of-two reduction that still leaves at least the target size.
        var sample = 1
        while (w / (sample * 2) >= targetW && h / (sample * 2) >= targetH) sample *= 2

        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        var bmp = BitmapFactory.decodeFile(file.path, opts) ?: return null

        if (rotation != 0) {
            val m = Matrix().apply { postRotate(rotation.toFloat()) }
            bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
        }
        // Finish the reduction exactly, so no more memory is held than the screen needs.
        if (bmp.width > targetW * 1.05f) {
            bmp = Bitmap.createScaledBitmap(bmp, targetW, targetH, true)
        }

        return Decoded(bmp, if (crop) null else backdrop(bmp), crop)
    }

    /**
     * A small, heavily blurred copy of the picture, stretched (centre-cropped) to fill the whole
     * screen behind it, so the space beside the picture glows with the picture's own colours
     * instead of showing bars.
     *
     * It samples the middle 70% of the picture, not the whole thing: prints and scans often have
     * plain paper or mount margins, and blurring those gives flat grey sides. Colour is boosted a
     * little and brightness lowered a little, so the glow is vivid but the picture stays on top.
     */
    private fun backdrop(src: Bitmap): Bitmap {
        val cx = (src.width * 0.15f).roundToInt()
        val cy = (src.height * 0.15f).roundToInt()
        val inner = Bitmap.createBitmap(src, cx, cy, src.width - 2 * cx, src.height - 2 * cy)
        val w = 64
        val h = max(1, (64f * inner.height / inner.width).roundToInt()).coerceAtMost(128)
        val small = Bitmap.createScaledBitmap(inner, w, h, true)
        val px = IntArray(w * h)
        small.getPixels(px, 0, w, 0, 0, w, h)
        repeat(3) { boxBlur(px, w, h, 4) }
        for (i in px.indices) {
            val c = px[i]
            val r0 = (c shr 16) and 0xFF
            val g0 = (c shr 8) and 0xFF
            val b0 = c and 0xFF
            val grey = (r0 * 30 + g0 * 59 + b0 * 11) / 100
            // 35% more saturated, at 80% brightness.
            val r = ((grey + (r0 - grey) * 135 / 100) * 80 / 100).coerceIn(0, 255)
            val g = ((grey + (g0 - grey) * 135 / 100) * 80 / 100).coerceIn(0, 255)
            val b = ((grey + (b0 - grey) * 135 / 100) * 80 / 100).coerceIn(0, 255)
            px[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(px, 0, w, 0, 0, w, h)
        return out
    }

    /** Separable box blur with edge clamping; three passes approximate a Gaussian. */
    private fun boxBlur(px: IntArray, w: Int, h: Int, r: Int) {
        val tmp = IntArray(px.size)
        val n = 2 * r + 1
        for (y in 0 until h) for (x in 0 until w) {
            var rr = 0; var gg = 0; var bb = 0
            for (k in -r..r) {
                val c = px[y * w + (x + k).coerceIn(0, w - 1)]
                rr += (c shr 16) and 0xFF; gg += (c shr 8) and 0xFF; bb += c and 0xFF
            }
            tmp[y * w + x] = (0xFF shl 24) or ((rr / n) shl 16) or ((gg / n) shl 8) or (bb / n)
        }
        for (y in 0 until h) for (x in 0 until w) {
            var rr = 0; var gg = 0; var bb = 0
            for (k in -r..r) {
                val c = tmp[(y + k).coerceIn(0, h - 1) * w + x]
                rr += (c shr 16) and 0xFF; gg += (c shr 8) and 0xFF; bb += c and 0xFF
            }
            px[y * w + x] = (0xFF shl 24) or ((rr / n) shl 16) or ((gg / n) shl 8) or (bb / n)
        }
    }

    private fun exifRotation(file: File): Int = try {
        when (ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90
            ExifInterface.ORIENTATION_ROTATE_180 -> 180
            ExifInterface.ORIENTATION_ROTATE_270 -> 270
            else -> 0
        }
    } catch (e: Exception) {
        0
    }
}
