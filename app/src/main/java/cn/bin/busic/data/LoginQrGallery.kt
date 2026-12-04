package cn.bin.busic.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore

internal fun saveLoginQrToGallery(context: Context, bitmap: Bitmap, filePrefix: String): Uri? {
    val resolver = context.contentResolver
    val nowMs = System.currentTimeMillis()
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, "${filePrefix}_$nowMs.png")
        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
        put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Busic")
        put(MediaStore.Images.Media.DATE_TAKEN, nowMs)
        put(MediaStore.Images.Media.IS_PENDING, 1)
    }
    val uri = runCatching { resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) }.getOrNull()
        ?: return null
    val published = runCatching {
        val written = resolver.openOutputStream(uri)?.use { output ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
        } == true
        written && resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null) > 0
    }.getOrDefault(false)
    if (published) return uri
    deleteSavedQrQuietly(context, uri)
    return null
}

internal fun deleteSavedQrQuietly(context: Context, uri: Uri?) {
    if (uri != null) runCatching { context.contentResolver.delete(uri, null, null) }
}
