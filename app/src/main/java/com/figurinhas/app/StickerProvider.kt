package com.figurinhas.app

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.UriMatcher
import android.content.res.AssetFileDescriptor
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileNotFoundException

class StickerProvider : ContentProvider() {
    companion object {
        const val AUTH = "com.figurinhas.app.stickers"
        val PACKS = linkedMapOf("estaticas" to "Minhas figurinhas", "animadas" to "Minhas animadas")
        fun dir(c: Context, id: String) = File(c.filesDir, "packs/$id")
        fun files(c: Context, id: String): List<File> =
            dir(c, id).listFiles { f -> f.extension == "webp" }?.sortedBy { it.name } ?: emptyList()
    }

    private val matcher = UriMatcher(UriMatcher.NO_MATCH).apply {
        addURI(AUTH, "metadata", 1)
        addURI(AUTH, "metadata/*", 2)
        addURI(AUTH, "stickers/*", 3)
        addURI(AUTH, "stickers_asset/*/*", 4)
    }

    override fun onCreate() = true

    override fun query(uri: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?): Cursor {
        val ctx = context!!
        return when (matcher.match(uri)) {
            1 -> packs(PACKS.keys.filter { files(ctx, it).size >= 3 })
            2 -> packs(listOf(uri.lastPathSegment!!).filter { it in PACKS && files(ctx, it).size >= 3 })
            3 -> stickers(uri.lastPathSegment!!)
            else -> throw IllegalArgumentException("Unknown URI: $uri")
        }
    }

    private fun packs(ids: List<String>): Cursor {
        val c = MatrixCursor(arrayOf(
            "sticker_pack_identifier", "sticker_pack_name", "sticker_pack_publisher", "sticker_pack_icon",
            "android_play_store_link", "ios_app_store_link", "sticker_pack_publisher_email",
            "sticker_pack_publisher_website", "sticker_pack_privacy_policy_website",
            "sticker_pack_license_agreement_website", "image_data_version",
            "whatsapp_will_not_cache_stickers", "animated_sticker_pack"))
        val v = context!!.getSharedPreferences("p", 0).getInt("v", 1).toString()
        for (id in ids) c.addRow(arrayOf(id, PACKS[id], "Figurinhas App", "tray.png",
            "", "", "", "", "", "", v, 0, if (id == "animadas") 1 else 0))
        return c
    }

    private fun stickers(id: String): Cursor {
        val c = MatrixCursor(arrayOf("sticker_file_name", "sticker_emoji", "sticker_accessibility_text"))
        for (f in files(context!!, id)) c.addRow(arrayOf(f.name, "😀", "Figurinha"))
        return c
    }

    override fun openAssetFile(uri: Uri, mode: String): AssetFileDescriptor? {
        if (matcher.match(uri) != 4) return null
        val seg = uri.pathSegments
        if (seg[1] !in PACKS || seg[2].contains("/")) throw FileNotFoundException()
        val f = File(dir(context!!, seg[1]), seg[2])
        if (!f.exists()) throw FileNotFoundException()
        return AssetFileDescriptor(ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY), 0, AssetFileDescriptor.UNKNOWN_LENGTH)
    }

    override fun getType(uri: Uri): String? = when (matcher.match(uri)) {
        1 -> "vnd.android.cursor.dir/vnd.$AUTH.metadata"
        2 -> "vnd.android.cursor.item/vnd.$AUTH.metadata"
        3 -> "vnd.android.cursor.dir/vnd.$AUTH.stickers"
        4 -> if (uri.lastPathSegment!!.endsWith(".png")) "image/png" else "image/webp"
        else -> null
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = throw UnsupportedOperationException()
    override fun delete(uri: Uri, s: String?, a: Array<String>?): Int = throw UnsupportedOperationException()
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<String>?): Int = throw UnsupportedOperationException()
}
