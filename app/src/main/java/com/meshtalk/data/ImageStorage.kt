package com.meshtalk.data

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

data class StoredImage(
    val path: String,
    val fileName: String,
    val mimeType: String,
    val bytes: ByteArray
)

class ImageStorage(context: Context) {
    private val appContext = context.applicationContext

    suspend fun importImage(uri: Uri): StoredImage = withContext(Dispatchers.IO) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val boundsStream = appContext.contentResolver.openInputStream(uri)
            ?: throw IllegalArgumentException("Could not open the selected image.")
        boundsStream.use {
            BitmapFactory.decodeStream(it, null, bounds)
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw IllegalArgumentException("The selected file is not a supported image.")
        }

        var sampleSize = 1
        while (maxOf(bounds.outWidth / sampleSize, bounds.outHeight / sampleSize) > MAX_IMAGE_DIMENSION) {
            sampleSize *= 2
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val bitmap = appContext.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, options)
        } ?: throw IllegalArgumentException("Could not read the selected image.")
        try {
            val bytes = compress(bitmap)
            val file = imageFile()
            file.parentFile?.mkdirs()
            FileOutputStream(file).use { it.write(bytes) }
            StoredImage(
                path = file.absolutePath,
                fileName = "photo.jpg",
                mimeType = "image/jpeg",
                bytes = bytes
            )
        } finally {
            bitmap.recycle()
        }
    }

    suspend fun saveReceived(bytes: ByteArray): String = withContext(Dispatchers.IO) {
        require(bytes.isNotEmpty() && bytes.size <= MAX_IMAGE_BYTES) { "Received image has an invalid size." }
        require(bytes.size >= 4 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte()) {
            "Received image is not a valid JPEG."
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        require(
            bounds.outWidth in 1..MAX_IMAGE_DIMENSION &&
                bounds.outHeight in 1..MAX_IMAGE_DIMENSION
        ) { "Received image dimensions are invalid." }
        val file = imageFile()
        file.parentFile?.mkdirs()
        FileOutputStream(file).use { it.write(bytes) }
        file.absolutePath
    }

    private fun compress(bitmap: android.graphics.Bitmap): ByteArray {
        var quality = 82
        while (quality >= 42) {
            val output = ByteArrayOutputStream()
            bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, quality, output)
            val bytes = output.toByteArray()
            if (bytes.size <= MAX_IMAGE_BYTES) return bytes
            quality -= 10
        }
        throw IllegalArgumentException("The image is too large to send after compression.")
    }

    private fun imageFile() =
        File(File(appContext.filesDir, "images"), "${UUID.randomUUID()}.jpg")

    companion object {
        private const val MAX_IMAGE_DIMENSION = 1280
        const val MAX_IMAGE_BYTES = 5 * 1024 * 1024
    }
}
