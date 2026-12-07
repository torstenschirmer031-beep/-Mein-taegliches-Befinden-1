package de.befinden.tagebuch

import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.MessageCallback
import com.google.ai.edge.litertlm.SamplerConfig
import java.io.File
import java.io.IOException
import java.util.concurrent.CancellationException
import java.util.concurrent.CountDownLatch

internal class Generation {
    @Volatile private var cancelled = false
    private var conversation: Conversation? = null

    fun check() {
        if (cancelled) throw CancellationException()
    }

    @Synchronized fun cancel() {
        cancelled = true
        runCatching { conversation?.cancelProcess() }
    }

    @Synchronized fun start(active: Conversation, prompt: String, callback: MessageCallback) {
        check()
        conversation = active
        active.sendMessageAsync(prompt, callback)
    }

    @Synchronized fun detach() {
        conversation = null
    }
}

// One owner thread per engine. Only Generation.cancel crosses threads.
internal class GemmaEngine(private val model: File, private val cache: File, preferGpu: Boolean) :
    AutoCloseable {
    private var engine: Engine? = null
    private var gpu = preferGpu

    private fun load(): Engine {
        engine?.let { return it }
        val cacheDirectory = File(cache, if (gpu) "gpu" else "cpu").apply { mkdirs() }
        val candidate = Engine(
            EngineConfig(
                modelPath = model.absolutePath,
                backend = if (gpu) Backend.GPU() else Backend.CPU(),
                cacheDir = cacheDirectory.absolutePath,
            ),
        )
        try {
            candidate.initialize()
        } catch (error: Exception) {
            runCatching { candidate.close() }
            throw error
        }
        engine = candidate
        return candidate
    }

    private fun <T> withBackend(progress: (String) -> Unit, operation: (Engine) -> T): T {
        try {
            if (engine == null) progress(if (gpu) "Modell wird für GPU geladen" else "Modell wird für CPU geladen")
            return operation(load())
        } catch (error: Exception) {
            if (!gpu || error is CancellationException) throw error
            close()
            gpu = false
            progress("GPU nicht verfügbar · CPU wird geladen")
            return operation(load())
        }
    }

    fun prepare(progress: (String) -> Unit) {
        withBackend(progress) { Unit }
    }

    fun generate(prompt: String, seed: Int, request: Generation, progress: (String) -> Unit): String {
        request.check()
        return withBackend(progress) { loaded ->
            request.check()
            progress(if (gpu) "Gemma formuliert auf der GPU" else "Gemma formuliert auf der CPU")
            val config = ConversationConfig(
                samplerConfig = SamplerConfig(topK = 30, topP = 0.9, temperature = 0.55, seed = seed),
                maxOutputToken = 240,
            )
            loaded.createConversation(config).use { conversation ->
                val finished = CountDownLatch(1)
                val response = StringBuilder()
                var failure: Throwable? = null
                val callback = object : MessageCallback {
                    override fun onMessage(message: Message) {
                        response.append(message.toString())
                    }

                    override fun onDone() = finished.countDown()

                    override fun onError(throwable: Throwable) {
                        failure = throwable
                        finished.countDown()
                    }
                }
                try {
                    request.start(conversation, prompt, callback)
                    finished.await()
                    request.check()
                    failure?.let { throw IOException("LiteRT-LM konnte die Generierung nicht abschließen", it) }
                    response.toString()
                } finally {
                    request.detach()
                }
            }
        }
    }

    override fun close() {
        val active = engine
        engine = null
        active?.close()
    }
}
