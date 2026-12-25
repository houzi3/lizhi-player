package dev.bside.lizhi

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.graphics.Bitmap
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.core.graphics.drawable.toBitmap
import java.io.ByteArrayOutputStream
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException

/** Public media artwork only. A pipe exposes the image bytes, never a file or the APK descriptor. */
class CoverProvider : ContentProvider() {
    private val assets by lazy { requireNotNull(context).assets }
    private val covers by lazy {
        assets.list("covers").orEmpty().filter { it.endsWith(".webp") }
            .associateBy { it.removeSuffix(".webp") }
    }
    private val fallback by lazy {
        val art = requireNotNull(context?.getDrawable(R.drawable.artist_cover)).toBitmap(384, 384)
        ByteArrayOutputStream().apply { art.compress(Bitmap.CompressFormat.PNG, 100, this) }.toByteArray()
    }

    override fun onCreate() = true

    private fun album(uri: Uri): String? {
        if (uri.scheme != "content" || uri.authority != Covers.AUTHORITY) return null
        return uri.pathSegments.singleOrNull()?.takeIf(Covers::validName)
    }

    override fun getType(uri: Uri): String? = album(uri)?.let {
        if (it in covers) "image/webp" else "image/png"
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw FileNotFoundException("Read-only cover")
        val name = album(uri) ?: throw FileNotFoundException("Invalid cover")
        val file = covers[name]
        val type = if (file == null) "image/png" else "image/webp"
        return openPipeHelper(uri, type, null, Unit) { fd, _, _, _, _ ->
            try {
                FileOutputStream(fd.fileDescriptor).use { out ->
                    if (file == null) out.write(fallback)
                    else assets.open("covers/$file").use { it.copyTo(out) }
                }
            } catch (_: IOException) {
                // The client can close its end when the current track changes.
            }
        }
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?,
                       selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri = throw UnsupportedOperationException()
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException()
    override fun update(uri: Uri, values: ContentValues?, selection: String?,
                        selectionArgs: Array<out String>?): Int = throw UnsupportedOperationException()
}
