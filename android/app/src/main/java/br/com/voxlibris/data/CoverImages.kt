package br.com.voxlibris.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream

/** Local and online covers share the same decoded-size and stored-size bounds. */
object CoverImages {
    fun fromBytes(bytes: ByteArray): ByteArray {
        require(bytes.size <= 2_000_000)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        return encode(bounds) { options -> BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) }
    }

    fun encode(bounds: BitmapFactory.Options, decode: (BitmapFactory.Options) -> Bitmap?): ByteArray {
        require(bounds.outWidth > 0 && bounds.outHeight > 0)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight).toLong() > 640L * sample) sample *= 2
        val bitmap = decode(BitmapFactory.Options().apply { inSampleSize = sample }) ?: error("Invalid image")
        return try {
            ByteArrayOutputStream().use { output ->
                check(bitmap.compress(Bitmap.CompressFormat.JPEG, 80, output))
                output.toByteArray().also { require(it.size <= 300_000) }
            }
        } finally { bitmap.recycle() }
    }
}
