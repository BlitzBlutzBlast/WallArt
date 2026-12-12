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

    /** A 48-px-wide, blurred, darkened copy, stretched behind images that don't fill the screen. */
    private fun backdrop(src: Bitmap): Bitmap {
        val w = 48
        val h = max(1, (48f * src.height / src.width).roundToInt()).coerceAtMost(96)
        val small = Bitmap.createScaledBitmap(src, w, h, true)
        val px = IntArray(w * h)
        small.getPixels(px, 0, w, 0, 0, w, h)
        repeat(3) { boxBlur(px, w, h, 3) }
        for (i in px.indices) {
            val c = px[i]
            var r = (c shr 16) and 0xFF
            var g = (c shr 8) and 0xFF
            var b = c and 0xFF
            val grey = (r * 30 + g * 59 + b * 11) / 100
            // 40% towards grey, then down to 38% brightness: present but quiet.
            r = ((r * 6 + grey * 4) / 10 * 38) / 100
            g = ((g * 6 + grey * 4) / 10 * 38) / 100
            b = ((b * 6 + grey * 4) / 10 * 38) / 100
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
