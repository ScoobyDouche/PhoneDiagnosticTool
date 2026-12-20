package com.phonediagnostic.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File

/**
 * The shop's logo for certificates. The picked image is scaled down and kept
 * as a PNG in the app's private storage, so the original photo is never
 * referenced again (and no storage permission is needed: the system photo
 * picker hands over a one-time read).
 */
object ShopBranding {
    private const val FILE_NAME = "shop_logo.png"
    private const val MAX_EDGE = 512

    private fun file(context: Context) = File(context.applicationContext.filesDir, FILE_NAME)

    fun hasLogo(context: Context) = file(context).exists()

    fun logo(context: Context): Bitmap? =
        runCatching { BitmapFactory.decodeFile(file(context).absolutePath) }.getOrNull()

    /** Returns false when [bytes] is not an image Android can decode. */
    fun setLogo(context: Context, bytes: ByteArray): Boolean {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return false
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= MAX_EDGE || bounds.outHeight / (sample * 2) >= MAX_EDGE) sample *= 2
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return false
        val scale = minOf(1f, MAX_EDGE.toFloat() / maxOf(decoded.width, decoded.height))
        val scaled = if (scale < 1f) {
            Bitmap.createScaledBitmap(decoded, (decoded.width * scale).toInt(), (decoded.height * scale).toInt(), true)
        } else decoded
        return runCatching {
            file(context).outputStream().use { scaled.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }.isSuccess
    }

    fun clearLogo(context: Context) {
        runCatching { file(context).delete() }
    }
}
