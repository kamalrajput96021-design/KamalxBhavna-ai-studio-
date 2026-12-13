package com.example.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.util.Log
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

private const val TAG = "ImageUtils"

object ImageUtils {

    fun createCameraPhotoUri(context: Context): Uri {
        val dir = File(context.cacheDir, "camera_photos").apply { mkdirs() }
        val file = File(dir, "bhavna_cam_${System.currentTimeMillis()}.jpg")
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
    }

    suspend fun persistImageToAppStorage(context: Context, sourceUri: Uri): String? =
        withContext(Dispatchers.IO) {
            try {
                val bitmap = decodeBitmapSafelyInternal(context, sourceUri, maxDimension = 1440)
                    ?: return@withContext null
                val dir = File(context.filesDir, "chat_images").apply { mkdirs() }
                val destFile = File(dir, "img_${UUID.randomUUID()}.jpg")
                FileOutputStream(destFile).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 88, out)
                }
                bitmap.recycle()
                Uri.fromFile(destFile).toString()
            } catch (e: Exception) {
                Log.e(TAG, "Failed persisting image", e)
                null
            }
        }

    suspend fun decodeBitmapSafely(
        context: Context,
        uriString: String?,
        maxDimension: Int = 1280
    ): Bitmap? = withContext(Dispatchers.IO) {
        if (uriString.isNullOrBlank()) return@withContext null
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return@withContext null
        decodeBitmapSafelyInternal(context, uri, maxDimension)
    }

    fun deleteOwnedImage(context: Context, uriString: String?) {
        if (uriString.isNullOrBlank()) return
        try {
            val uri = Uri.parse(uriString)
            if (uri.scheme == "file") {
                val path = uri.path ?: return
                val ownedDir = File(context.filesDir, "chat_images").canonicalPath
                val target = File(path)
                if (target.canonicalPath.startsWith(ownedDir)) {
                    target.delete()
                }
            }
        } catch (_: Exception) {
        }
    }

    fun cleanupTempCameraFile(context: Context, uriString: String?) {
        if (uriString.isNullOrBlank()) return
        try {
            val uri = Uri.parse(uriString)
            val fileName = uri.lastPathSegment ?: return
            val cameraDir = File(context.cacheDir, "camera_photos")
            val candidate = File(cameraDir, fileName)
            if (candidate.exists() && candidate.canonicalPath.startsWith(cameraDir.canonicalPath)) {
                candidate.delete()
            }
        } catch (_: Exception) {
        }
    }

    private fun decodeBitmapSafelyInternal(
        context: Context,
        uri: Uri,
        maxDimension: Int
    ): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            openStream(context, uri)?.use { input ->
                BitmapFactory.decodeStream(input, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sampleSize = 1
            while ((bounds.outWidth / sampleSize) > maxDimension * 2 ||
                (bounds.outHeight / sampleSize) > maxDimension * 2
            ) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val rawBitmap = openStream(context, uri)?.use { input ->
                BitmapFactory.decodeStream(input, null, decodeOpts)
            } ?: return null

            val rotationDegrees = readExifRotation(context, uri)
            val rotated = if (rotationDegrees != 0) {
                val matrix = Matrix().apply { postRotate(rotationDegrees.toFloat()) }
                val out = Bitmap.createBitmap(
                    rawBitmap,
                    0,
                    0,
                    rawBitmap.width,
                    rawBitmap.height,
                    matrix,
                    true
                )
                if (out !== rawBitmap) rawBitmap.recycle()
                out
            } else {
                rawBitmap
            }

            val longest = max(rotated.width, rotated.height)
            if (longest <= maxDimension) {
                rotated
            } else {
                val scale = maxDimension.toFloat() / longest.toFloat()
                val targetW = (rotated.width * scale).roundToInt().coerceAtLeast(1)
                val targetH = (rotated.height * scale).roundToInt().coerceAtLeast(1)
                val scaled = Bitmap.createScaledBitmap(rotated, targetW, targetH, true)
                if (scaled !== rotated) rotated.recycle()
                scaled
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed decoding bitmap for $uri", e)
            null
        }
    }

    private fun openStream(context: Context, uri: Uri) =
        if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
            File(uri.path!!).inputStream()
        } else {
            context.contentResolver.openInputStream(uri)
        }

    private fun readExifRotation(context: Context, uri: Uri): Int {
        return try {
            openStream(context, uri)?.use { input ->
                val exif = ExifInterface(input)
                when (exif.getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270
                    else -> 0
                }
            } ?: 0
        } catch (_: Exception) {
            0
        }
    }
}
