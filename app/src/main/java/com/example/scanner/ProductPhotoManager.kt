package com.example.scanner

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.math.max
import kotlin.math.roundToInt

data class SavedProductPhoto(
    val localPath: String,
    val signature: String,
    val ocrText: String = ""
)

object ProductPhotoManager {
    private const val PHOTOS_DIR = "product_photos"
    private const val MAX_DIM_PX = 800

    fun getPhotosDirectory(context: Context): File {
        val dir = File(context.filesDir, PHOTOS_DIR)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    suspend fun saveFromTempFile(context: Context, tempFile: File): SavedProductPhoto? =
        withContext(Dispatchers.IO) {
            runCatching {
                val bitmap = decodeOrientedBitmapFromFile(tempFile) ?: return@withContext null
                val result = persistBitmapAndSignature(context, bitmap)
                bitmap.recycle()
                runCatching { tempFile.delete() }
                result
            }.getOrNull()
        }

    suspend fun saveFromUri(context: Context, uri: Uri): SavedProductPhoto? =
        withContext(Dispatchers.IO) {
            runCatching {
                val temp = File(context.cacheDir, "pick_${UUID.randomUUID()}.jpg")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(temp).use { output -> input.copyTo(output) }
                } ?: return@withContext null
                val bitmap = decodeOrientedBitmapFromFile(temp) ?: return@withContext null
                val result = persistBitmapAndSignature(context, bitmap)
                bitmap.recycle()
                runCatching { temp.delete() }
                result
            }.getOrNull()
        }

    suspend fun computeSignatureFromFile(filePath: String): String =
        withContext(Dispatchers.IO) {
            if (filePath.isBlank()) return@withContext ""
            val file = File(filePath)
            if (!file.exists()) return@withContext ""
            runCatching {
                val bmp = decodeOrientedBitmapFromFile(file) ?: return@withContext ""
                val sig = computeSignatureFromBitmap(bmp)
                bmp.recycle()
                sig
            }.getOrDefault("")
        }

    suspend fun resolveSignatureForProduct(
        photoSignature: String,
        photoLocalPath: String,
        photoUrl: String
    ): String {
        if (photoSignature.isNotBlank()) return photoSignature
        val fromLocal = computeSignatureFromFile(photoLocalPath)
        if (fromLocal.isNotBlank()) return fromLocal
        if (photoUrl.isBlank()) return ""
        return withContext(Dispatchers.IO) {
            runCatching {
                val url = java.net.URL(photoUrl)
                val conn = (url.openConnection() as java.net.HttpURLConnection).apply {
                    connectTimeout = 5000
                    readTimeout = 5000
                }
                val bytes = conn.inputStream.use { it.readBytes() }
                conn.disconnect()
                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@withContext ""
                val sig = computeSignatureFromBitmap(bmp)
                bmp.recycle()
                sig
            }.getOrDefault("")
        }
    }

    fun computeSignatureFromBitmap(bitmap: Bitmap): String {
        val scaled = Bitmap.createScaledBitmap(bitmap, 128, 128, true)
        val pixels = IntArray(128 * 128)
        scaled.getPixels(pixels, 0, 128, 0, 0, 128, 128)
        if (scaled != bitmap) scaled.recycle()
        return ProductPhotoMatcher.computeSignature(PixelGrid(128, 128, pixels))
    }

    suspend fun extractOptionalOcrText(filePath: String): String {
        val file = File(filePath)
        if (!file.exists()) return ""
        return runCatching {
            val bitmap = withContext(Dispatchers.IO) { decodeOrientedBitmapFromFile(file) } ?: return ""
            val text = suspendCancellableCoroutine { cont ->
                val client = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                val image = InputImage.fromBitmap(bitmap, 0)
                client.process(image)
                    .addOnSuccessListener { visionText ->
                        runCatching { client.close() }
                        if (cont.isActive) cont.resume(visionText.text.orEmpty())
                    }
                    .addOnFailureListener {
                        runCatching { client.close() }
                        if (cont.isActive) cont.resume("")
                    }
            }
            bitmap.recycle()
            text
        }.getOrDefault("")
    }

    private fun persistBitmapAndSignature(context: Context, bitmap: Bitmap): SavedProductPhoto {
        val outFile = File(getPhotosDirectory(context), "prod_${UUID.randomUUID()}.jpg")
        FileOutputStream(outFile).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 84, fos)
        }
        val sig = computeSignatureFromBitmap(bitmap)
        return SavedProductPhoto(
            localPath = outFile.absolutePath,
            signature = sig
        )
    }

    private fun decodeOrientedBitmapFromFile(file: File): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, boundsOpts)
        if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) return null

        val maxSide = max(boundsOpts.outWidth, boundsOpts.outHeight)
        var sampleSize = 1
        while (maxSide / sampleSize > MAX_DIM_PX * 2) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decoded = BitmapFactory.decodeFile(file.absolutePath, decodeOpts) ?: return null

        val rotationDegrees = runCatching {
            val exif = ExifInterface(file.absolutePath)
            when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        }.getOrDefault(0f)

        val oriented = if (rotationDegrees != 0f) {
            val matrix = Matrix().apply { postRotate(rotationDegrees) }
            Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true).also {
                if (it != decoded) decoded.recycle()
            }
        } else {
            decoded
        }

        val maxOriented = max(oriented.width, oriented.height)
        return if (maxOriented > MAX_DIM_PX) {
            val scale = MAX_DIM_PX.toFloat() / maxOriented.toFloat()
            val targetW = max(1, (oriented.width * scale).roundToInt())
            val targetH = max(1, (oriented.height * scale).roundToInt())
            Bitmap.createScaledBitmap(oriented, targetW, targetH, true).also {
                if (it != oriented) oriented.recycle()
            }
        } else {
            oriented
        }
    }
}
