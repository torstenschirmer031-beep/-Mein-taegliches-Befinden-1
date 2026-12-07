package de.befinden.tagebuch

import com.google.gson.GsonBuilder
import com.google.gson.reflect.TypeToken
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.system.measureTimeMillis

private data class TestRequest(
    val id: Int,
    val limit: Int,
    val prior: String,
    val prompt: String,
    val retryPrompt: String,
)

fun main(args: Array<String>) {
    require(args.size == 3) { "GEMMA_MODEL muss auf eine lokale Gemma-.litertlm-Datei zeigen." }
    val model = File(args[2])
    require(model.isFile) { "Modelldatei fehlt." }
    val gson = GsonBuilder().setPrettyPrinting().create()
    val requests: List<TestRequest> = File(args[0]).reader().use {
        gson.fromJson(it, object : TypeToken<List<TestRequest>>() {}.type)
    }
    val responseFile = File(args[1])
    val responses = mutableListOf<Map<String, Any?>>()
    val timer = Executors.newSingleThreadScheduledExecutor()
    try {
        GemmaEngine(model, File(responseFile.parentFile, "cache"), preferGpu = false).use { engine ->
            for (test in requests) {
                val attempts = mutableListOf<String>()
                var output = ""
                var error: String? = null
                val elapsed = measureTimeMillis {
                    val request = Generation()
                    val timeout = timer.schedule({ request.cancel() }, 180, TimeUnit.SECONDS)
                    try {
                        output = engine.generate(test.prompt, test.id, request) {}
                        attempts.add(output)
                        val normalized = output.trim().replace(Regex("\\s+"), " ")
                        if (normalized.isEmpty() || normalized.length > test.limit ||
                            normalized.last() !in ".!?" || normalized == test.prior ||
                            !Regex("(?i)\\b(ich|mir|mich|mein\\w*)\\b").containsMatchIn(normalized)
                        ) {
                            output = engine.generate(test.retryPrompt, test.id + 100, request) {}
                            attempts.add(output)
                        }
                    } catch (failure: Exception) {
                        error = failure.message ?: failure.javaClass.simpleName
                    } finally {
                        timeout.cancel(false)
                    }
                }
                responses.add(mapOf("id" to test.id, "output" to output, "attempts" to attempts,
                    "elapsedMs" to elapsed, "error" to error))
                responseFile.writeText(gson.toJson(responses))
                println("Fall ${test.id}/${requests.size}: ${elapsed} ms")
            }
        }
    } finally {
        timer.shutdownNow()
    }
}
