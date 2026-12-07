package de.befinden.tagebuch

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import org.json.JSONObject
import java.io.DataInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.CancellationException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.function.BiConsumer

internal class LocalAi(context: Context) {
    companion object {
        const val MODEL_URL = "https://huggingface.co/litert-community/Gemma3-1B-IT"
        private const val STORAGE_RESERVE = 64L * 1024 * 1024
        private const val MAX_MODEL_SIZE = 2L * 1024 * 1024 * 1024
    }

    private val app = context.applicationContext
    private val settings = app.getSharedPreferences("litertlm", Context.MODE_PRIVATE)
    private val worker = Executors.newSingleThreadExecutor()
    private val cancellation = Executors.newSingleThreadScheduledExecutor()
    private var engine: GemmaEngine? = null
    private var active: Generation? = null
    @Volatile private var running = false
    @Volatile private var closed = false

    private fun model(slot: Int = settings.getInt("slot", 0)) = File(app.filesDir, "gemma-$slot.litertlm")

    fun ready(): Boolean = model().isFile
    fun busy(): Boolean = running

    @Synchronized fun cancel() {
        val request = active ?: return
        cancellation.execute { request.cancel() }
    }

    @Synchronized fun close() {
        if (closed) return
        closed = true
        cancel()
        worker.execute { engine?.close() }
        worker.shutdown()
        cancellation.shutdown()
    }

    private fun engineFor(file: File) =
        GemmaEngine(file, File(app.cacheDir, "litertlm/${file.name}"), preferGpu = true)

    @Synchronized
    private fun submit(done: BiConsumer<String, String>, action: (Generation) -> Pair<String, String>) {
        if (closed || running) {
            done.accept("aiError", "Es läuft bereits ein Vorgang.")
            return
        }
        val request = Generation()
        running = true
        active = request
        worker.execute {
            val result = try {
                action(request)
            } catch (_: CancellationException) {
                "aiCancelled" to "Vorgang abgebrochen."
            } catch (error: IOException) {
                "aiError" to (error.message ?: "Lokale KI konnte den Vorgang nicht abschließen.")
            } catch (_: Exception) {
                "aiError" to "LiteRT-LM konnte den Vorgang nicht abschließen. Prüfe Modell und Gerätespeicher."
            } catch (_: LinkageError) {
                "aiError" to "LiteRT-LM kann auf diesem Gerät nicht gestartet werden."
            }
            synchronized(this) {
                active = null
                running = false
            }
            if (!closed) done.accept(result.first, result.second)
        }
    }

    fun importModel(uri: Uri, done: BiConsumer<String, String>) = submit(done) { request ->
        val oldSlot = settings.getInt("slot", 0)
        val candidateSlot = 1 - oldSlot
        val candidate = model(candidateSlot)
        var verified: GemmaEngine? = null
        var committed = false
        try {
            val size = app.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)
                ?.use { if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else null }
            if (size != null && size !in 32..MAX_MODEL_SIZE) throw IOException("Ungültige Modellgröße.")
            if (candidate.parentFile!!.usableSpace < (size ?: 584417280L) + STORAGE_RESERVE) {
                throw IOException("Zu wenig freier Speicher für den Modellimport.")
            }
            File(app.cacheDir, "litertlm/${candidate.name}").deleteRecursively()
            done.accept("aiStage", "Modelldatei wird kopiert")
            val input = app.contentResolver.openInputStream(uri) ?: throw IOException("Datei nicht verfügbar.")
            DataInputStream(input.buffered()).use { source ->
                val magic = ByteArray(8).also { source.readFully(it) }
                if (!magic.contentEquals("LITERTLM".toByteArray(Charsets.US_ASCII))) {
                    throw IOException("Bitte eine Gemma-3-1B-IT-Datei im Format .litertlm auswählen.")
                }
                FileOutputStream(candidate).buffered().use { output ->
                    output.write(magic)
                    val buffer = ByteArray(1024 * 1024)
                    var copied = magic.size.toLong()
                    while (true) {
                        request.check()
                        val count = source.read(buffer)
                        if (count < 0) break
                        copied += count
                        if (copied > MAX_MODEL_SIZE) throw IOException("Modelldatei ist zu groß.")
                        output.write(buffer, 0, count)
                    }
                    if (copied < 32 || (size != null && copied != size)) {
                        throw IOException("Modelldatei ist unvollständig.")
                    }
                }
            }

            // Release the previous engine before loading another model into memory.
            engine?.close()
            engine = null
            verified = engineFor(candidate)
            verified.prepare { done.accept("aiStage", it) }
            request.check()
            if (!settings.edit().putInt("slot", candidateSlot).commit()) {
                throw IOException("Modellauswahl konnte nicht gespeichert werden.")
            }
            committed = true
            engine = verified
            model(oldSlot).delete()
            "aiReady" to "Gemma-Modell importiert und geladen."
        } finally {
            if (!committed) {
                runCatching { verified?.close() }
                candidate.delete()
            }
        }
    }

    fun generate(prompt: String, seed: Int, id: String, done: BiConsumer<String, String>) =
        submit(done) { request ->
            if (!ready()) throw IOException("Bitte zuerst ein Gemma-Modell importieren.")
            val timeout = synchronized(this) {
                request.check()
                if (closed) throw CancellationException()
                cancellation.schedule({ request.cancel() }, 180, TimeUnit.SECONDS)
            }
            try {
                val current = engine ?: engineFor(model()).also { engine = it }
                val result = current.generate(prompt, seed, request) { done.accept("aiStage", it) }
                val payload = JSONObject().put("request", id).put("text", result)
                "aiResult" to payload.toString()
            } finally {
                timeout.cancel(false)
            }
        }
}
