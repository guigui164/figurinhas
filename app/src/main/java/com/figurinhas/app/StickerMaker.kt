package com.figurinhas.app

import android.content.Context
import android.graphics.*
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException

object StickerMaker {
    const val SIZE = 512
    private const val FPS = 12

    @Suppress("DEPRECATION")
    private val webp = if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP

    fun square(src: Bitmap, fill: Boolean): Bitmap {
        val out = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val a = SIZE / src.width.toFloat(); val b = SIZE / src.height.toFloat()
        val s = if (fill) maxOf(a, b) else minOf(a, b)
        val w = src.width * s; val h = src.height * s
        Canvas(out).drawBitmap(src, null,
            RectF((SIZE - w) / 2, (SIZE - h) / 2, (SIZE + w) / 2, (SIZE + h) / 2), Paint(Paint.FILTER_BITMAP_FLAG))
        return out
    }

    fun loadImage(ctx: Context, uri: Uri): Bitmap {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, o) }
        var sample = 1
        while (minOf(o.outWidth, o.outHeight) / (sample * 2) >= SIZE) sample *= 2
        val bmp = ctx.contentResolver.openInputStream(uri)!!.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: throw IOException("Não consegui abrir a imagem")
        val deg = try {
            ctx.contentResolver.openInputStream(uri)!!.use {
                when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) {
                    6 -> 90f; 3 -> 180f; 8 -> 270f; else -> 0f
                }
            }
        } catch (e: Exception) { 0f }
        if (deg == 0f) return bmp
        return Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(deg) }, true)
    }

    fun staticWebp(bmp: Bitmap): ByteArray {
        var q = 90
        while (true) {
            val b = ByteArrayOutputStream(); bmp.compress(webp, q, b)
            if (b.size() <= 100_000) return b.toByteArray()
            if (q <= 20) throw IOException("Imagem ficou grande demais para figurinha")
            q -= 10
        }
    }

    /** Extrai até 6 s de frames (12 fps), já recortados em 512x512. */
    fun frames(ctx: Context, uri: Uri): List<Bitmap> {
        val r = MediaMetadataRetriever()
        r.setDataSource(ctx, uri)
        val durMs = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        val n = (minOf(durMs, 6000L) * FPS / 1000).toInt().coerceAtLeast(2)
        val list = ArrayList<Bitmap>()
        for (i in 0 until n) {
            r.getFrameAtTime(i * 1_000_000L / FPS, MediaMetadataRetriever.OPTION_CLOSEST)?.let {
                list += square(it, true); it.recycle()
            }
        }
        r.release()
        return list
    }

    /** Tenta combinações de fps/qualidade até caber em 500 KB. */
    fun animatedWebp(frames: List<Bitmap>): ByteArray {
        val attempts = listOf(1 to 60, 1 to 45, 2 to 60, 2 to 45, 2 to 30, 3 to 40, 3 to 25, 4 to 25)
        var list = frames
        repeat(3) {
            for ((step, q) in attempts) {
                val sel = list.filterIndexed { i, _ -> i % step == 0 }
                if (sel.size < 2) continue
                val data = mux(sel, 1000 * step / FPS, q)
                if (data.size <= 500_000) return data
            }
            list = list.take(list.size / 2)
        }
        throw IOException("Não consegui reduzir abaixo de 500 KB. Tente um vídeo mais curto ou simples.")
    }

    private fun mux(frames: List<Bitmap>, durMs: Int, q: Int): ByteArray {
        val body = ByteArrayOutputStream()
        body.write(chunk("VP8X", byteArrayOf(0x12, 0, 0, 0) + le24(SIZE - 1) + le24(SIZE - 1)))
        body.write(chunk("ANIM", ByteArray(4) + le16(0)))
        for (f in frames) {
            val bos = ByteArrayOutputStream(); f.compress(webp, q, bos)
            val payload = frameChunks(bos.toByteArray())
            body.write(chunk("ANMF", le24(0) + le24(0) + le24(SIZE - 1) + le24(SIZE - 1) + le24(durMs) + byteArrayOf(0) + payload))
        }
        val out = ByteArrayOutputStream()
        out.write("RIFF".toByteArray()); out.write(le32(4 + body.size())); out.write("WEBP".toByteArray())
        out.write(body.toByteArray())
        return out.toByteArray()
    }

    private fun frameChunks(w: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        var pos = 12
        while (pos + 8 <= w.size) {
            val id = String(w, pos, 4, Charsets.ISO_8859_1)
            val len = (w[pos + 4].toInt() and 255) or ((w[pos + 5].toInt() and 255) shl 8) or
                ((w[pos + 6].toInt() and 255) shl 16) or ((w[pos + 7].toInt() and 255) shl 24)
            val total = 8 + len + (len and 1)
            val end = minOf(pos + total, w.size)
            if (id != "VP8X") out.write(w, pos, end - pos)
            pos += total
        }
        return out.toByteArray()
    }

    private fun chunk(id: String, d: ByteArray): ByteArray =
        id.toByteArray() + le32(d.size) + d + (if (d.size % 2 == 1) byteArrayOf(0) else ByteArray(0))

    private fun le16(v: Int) = byteArrayOf(v.toByte(), (v shr 8).toByte())
    private fun le24(v: Int) = byteArrayOf(v.toByte(), (v shr 8).toByte(), (v shr 16).toByte())
    private fun le32(v: Int) = byteArrayOf(v.toByte(), (v shr 8).toByte(), (v shr 16).toByte(), (v shr 24).toByte())

    fun save(ctx: Context, packId: String, data: ByteArray, thumb: Bitmap) {
        val dir = StickerProvider.dir(ctx, packId); dir.mkdirs()
        if (StickerProvider.files(ctx, packId).size >= 30) throw IOException("O pacote já tem 30 figurinhas (máximo do WhatsApp)")
        File(dir, "s${System.currentTimeMillis()}.webp").writeBytes(data)
        val tray = File(dir, "tray.png")
        if (!tray.exists()) tray.outputStream().use { Bitmap.createScaledBitmap(thumb, 96, 96, true).compress(Bitmap.CompressFormat.PNG, 100, it) }
        val p = ctx.getSharedPreferences("p", 0)
        p.edit().putInt("v", p.getInt("v", 1) + 1).apply()
    }
}
