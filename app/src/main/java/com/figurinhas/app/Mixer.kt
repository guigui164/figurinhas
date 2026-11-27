package com.figurinhas.app

import android.content.ContentValues
import android.content.Context
import android.media.*
import android.net.Uri
import android.provider.MediaStore
import java.io.IOException
import java.nio.ByteBuffer

/** Junta o vídeo escolhido com um áudio (ou usa o áudio do próprio vídeo) e salva em Movies/Figurinhas. */
object Mixer {
    private fun track(e: MediaExtractor, prefix: String): Int {
        for (i in 0 until e.trackCount)
            if (e.getTrackFormat(i).getString(MediaFormat.KEY_MIME)?.startsWith(prefix) == true) return i
        return -1
    }

    fun mix(ctx: Context, video: Uri, audio: Uri?): Uri {
        val r = MediaMetadataRetriever().apply { setDataSource(ctx, video) }
        val rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
        val durUs = (r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L) * 1000
        r.release()
        val maxUs = if (durUs in 1..30_000_000L) durUs else 30_000_000L

        val vEx = MediaExtractor().apply { setDataSource(ctx, video, null) }
        val aEx = MediaExtractor().apply { setDataSource(ctx, audio ?: video, null) }
        val vi = track(vEx, "video/"); val ai = track(aEx, "audio/")
        if (vi < 0) throw IOException("O arquivo escolhido não tem vídeo")
        if (audio != null && ai < 0) throw IOException("O arquivo de áudio é inválido")
        vEx.selectTrack(vi); if (ai >= 0) aEx.selectTrack(ai)

        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, "fig_${System.currentTimeMillis()}.mp4")
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/Figurinhas")
        }
        val uri = ctx.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("Não consegui salvar o vídeo")
        val pfd = ctx.contentResolver.openFileDescriptor(uri, "rw")!!
        var muxer: MediaMuxer? = null
        var started = false
        try {
            muxer = MediaMuxer(pfd.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer.setOrientationHint(rot)
            val vt = muxer.addTrack(vEx.getTrackFormat(vi))
            val at = if (ai >= 0) try { muxer.addTrack(aEx.getTrackFormat(ai)) } catch (e: Exception) {
                throw IOException("Formato de áudio não suportado. Use áudio AAC/M4A.")
            } else -1
            muxer.start(); started = true

            val buf = ByteBuffer.allocate(2 shl 20)
            val info = MediaCodec.BufferInfo()
            while (true) {
                val tv = if (vEx.sampleTrackIndex >= 0) vEx.sampleTime else -1L
                val ta = if (at >= 0 && aEx.sampleTrackIndex >= 0) aEx.sampleTime else -1L
                val okV = tv in 0L..maxUs; val okA = ta in 0L..maxUs
                if (!okV && !okA) break
                val useV = okV && (!okA || tv <= ta)
                val ex = if (useV) vEx else aEx
                val size = ex.readSampleData(buf, 0)
                if (size < 0) break
                info.set(0, size, ex.sampleTime, ex.sampleFlags)
                muxer.writeSampleData(if (useV) vt else at, buf, info)
                ex.advance()
            }
            return uri
        } catch (e: Exception) {
            ctx.contentResolver.delete(uri, null, null)
            throw e
        } finally {
            try { if (started) muxer?.stop() } catch (_: Exception) {}
            try { muxer?.release() } catch (_: Exception) {}
            pfd.close(); vEx.release(); aEx.release()
        }
    }
}
