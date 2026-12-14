package `in`.balmitra.ai.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import `in`.balmitra.ai.core.LearningPolicy
import `in`.balmitra.ai.data.LocalFailure
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlin.math.max

object ImageTools {
    suspend fun read(context: Context, uri: Uri): Bitmap = withContext(Dispatchers.IO) {
        val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var count: Int
            while (input.read(buffer).also { count = it } != -1) {
                if (out.size() + count > 12 * 1024 * 1024) throw LocalFailure("image_error")
                out.write(buffer, 0, count)
            }
            out.toByteArray()
        } ?: throw LocalFailure("image_error")
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        if (
            options.outWidth < 160 ||
            options.outHeight < 160 ||
            options.outWidth.toLong() * options.outHeight > 24_000_000 ||
            options.outMimeType !in listOf("image/jpeg", "image/png", "image/webp")
        ) {
            throw LocalFailure("image_error")
        }
        var sample = 1
        while (max(options.outWidth, options.outHeight) / sample > 2048) sample *= 2
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: throw LocalFailure("image_error")
        val exif = try {
            ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        } catch (_: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }
        val matrix = Matrix().apply {
            when (exif) {
                ExifInterface.ORIENTATION_ROTATE_90 -> postRotate(90f)
                ExifInterface.ORIENTATION_ROTATE_180 -> postRotate(180f)
                ExifInterface.ORIENTATION_ROTATE_270 -> postRotate(270f)
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> postScale(-1f, 1f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> postScale(1f, -1f)
                ExifInterface.ORIENTATION_TRANSPOSE -> {
                    postRotate(90f)
                    postScale(-1f, 1f)
                }
                ExifInterface.ORIENTATION_TRANSVERSE -> {
                    postRotate(270f)
                    postScale(-1f, 1f)
                }
            }
        }
        val corrected = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (blurry(corrected)) throw LocalFailure("image_error")
        // JPEG re-encoding creates a fresh image with no EXIF or GPS metadata.
        val clean = export(corrected)
        BitmapFactory.decodeByteArray(clean, 0, clean.size) ?: throw LocalFailure("image_error")
    }

    fun export(bitmap: Bitmap): ByteArray {
        val scale = minOf(1f, 1920f / max(bitmap.width, bitmap.height))
        val sized = Bitmap.createScaledBitmap(bitmap, max(1, (bitmap.width * scale).toInt()), max(1, (bitmap.height * scale).toInt()), true)
        var quality = 85
        var bytes: ByteArray
        do {
            bytes = ByteArrayOutputStream().use { out ->
                sized.compress(Bitmap.CompressFormat.JPEG, quality, out)
                out.toByteArray()
            }
            quality -= 10
        } while (bytes.size > 2097152 && quality >= 35)
        if (bytes.size > 2097152) throw LocalFailure("image_error")
        return bytes
    }

    fun rotate(bitmap: Bitmap) = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, Matrix().apply { postRotate(90f) }, true)

    private fun blurry(bitmap: Bitmap): Boolean {
        val b = Bitmap.createScaledBitmap(bitmap, 128, 128, true)
        var sum = 0.0
        var sq = 0.0
        var n = 0
        fun gray(x: Int, y: Int): Double {
            val p = b.getPixel(x, y)
            return (((p shr 16) and 255) * .299 + ((p shr 8) and 255) * .587 + (p and 255) * .114)
        }
        for (y in 1..126) {
            for (x in 1..126) {
                val lap = 4 * gray(x, y) - gray(x - 1, y) - gray(x + 1, y) - gray(x, y - 1) - gray(x, y + 1)
                sum += lap
                sq += lap * lap
                n++
            }
        }
        return sq / n - (sum / n) * (sum / n) < 12
    }
}

object OcrTools {
    private val devanagariPattern = Regex("[\\u0900-\\u097F]")

    suspend fun recognize(bitmap: Bitmap, language: String): String = withContext(Dispatchers.Default) {
        val image = InputImage.fromBitmap(bitmap, 0)
        val latin = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val devanagari = TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
        try {
            val raw = if (language == "hi" || language == "mr") {
                val devaText = runCatching { devanagari.process(image).await().text }.getOrDefault("")
                if (devaText.isBlank()) {
                    runCatching { latin.process(image).await().text }.getOrDefault("")
                } else if (devanagariPattern.containsMatchIn(devaText)) {
                    devaText
                } else {
                    val latinText = runCatching { latin.process(image).await().text }.getOrDefault("")
                    if (latinText.length > devaText.length) latinText else devaText
                }
            } else {
                val latinText = runCatching { latin.process(image).await().text }.getOrDefault("")
                val devaText = runCatching { devanagari.process(image).await().text }.getOrDefault("")
                val devaCount = devanagariPattern.findAll(devaText).count()
                if (latinText.isBlank() || (devaCount >= 5 && devaText.length >= latinText.length * 0.6)) {
                    devaText.ifBlank { latinText }
                } else {
                    latinText
                }
            }
            LearningPolicy.cleanOcrText(raw)
        } finally {
            runCatching { latin.close() }
            runCatching { devanagari.close() }
        }
    }
}
