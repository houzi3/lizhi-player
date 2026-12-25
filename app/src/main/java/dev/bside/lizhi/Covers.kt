package dev.bside.lizhi

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache

object Covers {
    internal const val AUTHORITY = "dev.bside.lizhi.covers"
    internal fun validName(name: String) = name.isNotBlank() && name.length <= 128 &&
        name != "." && name != ".." && name.none { it == '/' || it == '\\' || it.isISOControl() }

    fun uri(album: String): Uri = Uri.Builder().scheme("content").authority(AUTHORITY)
        .appendPath(album.takeIf(::validName) ?: "default").build()

    private val images = LruCache<String, Bitmap>(9)
    fun cached(album: String): Bitmap? = images.get(album)

    fun load(context: Context, album: String): Bitmap? {
        if (!validName(album)) return null
        cached(album)?.let { return it }
        return try {
            context.assets.open("covers/$album.webp").use { BitmapFactory.decodeStream(it) }
                ?.also { images.put(album, it) }
        } catch (_: java.io.IOException) {
            null
        }
    }
}
