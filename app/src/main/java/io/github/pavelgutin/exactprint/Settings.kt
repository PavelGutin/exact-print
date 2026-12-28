package io.github.pavelgutin.exactprint

import android.content.Context
import android.content.SharedPreferences
import java.net.URI

class Settings(context: Context) {
    val prefs: SharedPreferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** The last chosen size; null means fit to page. */
    var photoSize: PhotoSize?
        get() = PhotoSize.decode(prefs.getString(PHOTO_SIZE, null))
        set(value) = prefs.edit().putString(PHOTO_SIZE, value?.encode() ?: PhotoSize.FIT).apply()

    fun printerUri(name: String): URI? =
        prefs.getString("printer:$name", null)?.let { runCatching { URI(it) }.getOrNull() }

    fun rememberPrinter(name: String, uri: URI) =
        prefs.edit().putString("printer:$name", uri.toString()).apply()

    companion object {
        const val PHOTO_SIZE = "photo_size"
    }
}
