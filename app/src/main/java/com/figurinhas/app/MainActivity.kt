package com.figurinhas.app

import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts

class MainActivity : ComponentActivity() {
    private lateinit var status: TextView
    private lateinit var counts: TextView
    private var pendingVideo: Uri? = null

    private val pickImage = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let {
            work("Criando figurinha…") {
                val sq = StickerMaker.square(StickerMaker.loadImage(this, it), false)
                StickerMaker.save(this, "estaticas", StickerMaker.staticWebp(sq), sq)
                "Figurinha criada! ✅"
            }
        }
    }
    private val pickVideoSticker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let {
            work("Gerando figurinha animada… (pode levar 1 minuto)") {
                val fr = StickerMaker.frames(this, it)
                if (fr.isEmpty()) error("Não consegui ler o vídeo")
                val data = StickerMaker.animatedWebp(fr)
                StickerMaker.save(this, "animadas", data, fr[0])
                "Figurinha animada criada! ✅ (${data.size / 1024} KB)"
            }
        }
    }
    private val pickMixVideo = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let {
            pendingVideo = it
            AlertDialog.Builder(this).setTitle("Qual áudio usar?")
                .setPositiveButton("Áudio do próprio vídeo") { _, _ -> mix(null) }
                .setNegativeButton("Escolher outro áudio") { _, _ -> pickAudio.launch("audio/*") }
                .show()
        }
    }
    private val pickAudio = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let { mix(it) }
    }
    private val waResult = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == RESULT_CANCELED)
            r.data?.getStringExtra("validation_error")?.let { status.text = "WhatsApp recusou o pacote: $it" }
    }

    private fun mix(audio: Uri?) {
        val v = pendingVideo ?: return
        work("Criando vídeo com áudio…") {
            val out = Mixer.mix(this, v, audio)
            runOnUiThread { share(out) }
            "Vídeo salvo em Movies/Figurinhas ✅"
        }
    }

    private fun share(uri: Uri) {
        val i = Intent(Intent.ACTION_SEND).apply {
            type = "video/mp4"; putExtra(Intent.EXTRA_STREAM, uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try { startActivity(Intent(i).setPackage("com.whatsapp")) }
        catch (e: Exception) { startActivity(Intent.createChooser(i, "Compartilhar vídeo")) }
    }

    private fun work(msg: String, block: () -> String) {
        status.text = msg
        Thread {
            val r = try { block() } catch (e: Throwable) { "Erro: ${e.message}" }
            runOnUiThread { status.text = r; refresh() }
        }.start()
    }

    private fun refresh() {
        counts.text = StickerProvider.PACKS.entries.joinToString("\n") { (id, name) ->
            "$name: ${StickerProvider.files(this, id).size}/30 (mínimo 3 para enviar)"
        }
    }

    private fun addToWhatsApp(id: String, name: String) {
        val n = StickerProvider.files(this, id).size
        if (n < 3) { status.text = "Faça pelo menos 3 figurinhas neste pacote (tem $n)."; return }
        val i = Intent().apply {
            action = "com.whatsapp.intent.action.ENABLE_STICKER_PACK"
            putExtra("sticker_pack_id", id)
            putExtra("sticker_pack_authority", StickerProvider.AUTH)
            putExtra("sticker_pack_name", name)
        }
        try { waResult.launch(i) } catch (e: ActivityNotFoundException) {
            status.text = "WhatsApp não encontrado (ou versão antiga)."
        }
    }

    private fun btn(t: String, f: () -> Unit) = Button(this).apply { text = t; setOnClickListener { f() } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 64, 48, 48) }
        root.addView(TextView(this).apply { text = "Figurinhas"; textSize = 28f })
        root.addView(btn("🖼️  Imagem → figurinha") { pickImage.launch("image/*") })
        root.addView(btn("🎞️  Vídeo → figurinha animada") { pickVideoSticker.launch("video/*") })
        root.addView(btn("🔊  Vídeo + áudio → vídeo com som") { pickMixVideo.launch("video/*") })
        counts = TextView(this).apply { setPadding(0, 32, 0, 16) }
        root.addView(counts)
        for ((id, name) in StickerProvider.PACKS) {
            root.addView(btn("Adicionar \"$name\" ao WhatsApp") { addToWhatsApp(id, name) })
            root.addView(btn("Apagar \"$name\"") {
                StickerProvider.dir(this, id).deleteRecursively(); refresh(); status.text = "Pacote apagado."
            })
        }
        status = TextView(this).apply { setPadding(0, 32, 0, 0); text = "Escolha uma opção acima." }
        root.addView(status)
        setContentView(ScrollView(this).apply { addView(root) })
        refresh()
    }
}
