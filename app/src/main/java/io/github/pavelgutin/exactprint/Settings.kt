package io.github.pavelgutin.exactprint

import android.content.Context
import android.content.SharedPreferences
import java.net.URI
import org.json.JSONArray
import org.json.JSONObject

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

    /** What the printer last reported, so it can be offered at once the next time. */
    fun capabilities(name: String): IppCapabilities? = runCatching {
        val json = JSONObject(prefs.getString("capabilities:$name", null) ?: return null)
        val media = json.getJSONArray("media")
        IppCapabilities(
            media = List(media.length()) { media.getString(it) },
            defaultMedia = json.optString("defaultMedia").ifEmpty { null },
            margin = json.getInt("margin"),
            color = json.getBoolean("color"),
            duplex = json.getBoolean("duplex"),
            pdf = json.getBoolean("pdf"),
        )
    }.getOrNull()

    fun rememberCapabilities(name: String, value: IppCapabilities) {
        val json = JSONObject()
            .put("media", JSONArray(value.media))
            .put("defaultMedia", value.defaultMedia.orEmpty())
            .put("margin", value.margin)
            .put("color", value.color)
            .put("duplex", value.duplex)
            .put("pdf", value.pdf)
        prefs.edit().putString("capabilities:$name", json.toString()).apply()
    }

    companion object {
        const val PHOTO_SIZE = "photo_size"
    }
}
