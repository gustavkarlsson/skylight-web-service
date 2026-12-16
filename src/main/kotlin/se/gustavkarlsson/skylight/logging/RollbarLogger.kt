package se.gustavkarlsson.skylight.logging

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import se.gustavkarlsson.skylight.SimpleHttpClient
import kotlin.time.Duration.Companion.hours

private const val DEFAULT_ROLLBAR_API_URL = "https://api.rollbar.com/api/1/item/"
private const val MAX_FRAMES = 50

enum class Level(val value: String) {
    CRITICAL("critical"),
    ERROR("error"),
    WARNING("warning"),
    INFO("info"),
    DEBUG("debug"),
}

class RollbarNotifier(
    accessToken: String,
    private val environment: String,
    private val codeVersion: String?,
    private val platform: String,
) {
    private val apiUrl = System.getenv("ROLLBAR_API_URL") ?: DEFAULT_ROLLBAR_API_URL
    private val headers = mapOf("X-Rollbar-Access-Token" to accessToken)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun send(level: Level, message: String, stackTrace: String?, throwable: Throwable?) {
        val payload = buildPayload(level, message, stackTrace, throwable)
        scope.launch {
            try {
                SimpleHttpClient.post(apiUrl, payload, headers)
            } catch (e: Exception) {
                // Rollbar is best-effort. Never let reporting failures break the app.
                logDebug { "Failed to send Rollbar report: $e" }
            }
        }
    }

    fun startKeepalive() {
        scope.launch {
            delay(1.hours)
            send(Level.DEBUG, "Application is running...", null, null)
        }
    }

    fun close() {
        scope.cancel()
    }

    private fun buildPayload(level: Level, message: String, stackTrace: String?, throwable: Throwable?): String =
        buildJsonObject {
            put(
                "data",
                buildJsonObject {
                    put("environment", environment)
                    put("level", level.value)
                    put("platform", platform)
                    put("language", "kotlin")
                    put("framework", "ktor")
                    codeVersion?.let { put("code_version", it) }
                    put("body", buildBody(message, stackTrace, throwable))
                }
            )
        }.toString()

    private fun buildBody(message: String, stackTrace: String?, throwable: Throwable?): JsonObject {
        if (throwable != null) {
            return buildJsonObject {
                put(
                    "trace",
                    buildJsonObject {
                        put(
                            "exception",
                            buildJsonObject {
                                put("class", throwable.javaClass.name)
                                put("message", throwable.message ?: message)
                                put("description", message)
                            }
                        )
                        put("frames", buildFrames(throwable))
                    }
                )
            }
        }
        val body = if (stackTrace != null) "$message\n\n$stackTrace" else message
        return buildJsonObject {
            put(
                "message",
                buildJsonObject {
                    put("body", body)
                }
            )
        }
    }

    private fun buildFrames(throwable: Throwable): JsonArray = buildJsonArray {
        throwable.stackTrace.take(MAX_FRAMES).forEach { frame ->
            add(
                buildJsonObject {
                    put("filename", frame.fileName ?: "unknown")
                    put("lineno", frame.lineNumber)
                    put("method", frame.methodName)
                    put("class_name", frame.className)
                }
            )
        }
    }
}

class RollbarLogger(private val notifier: RollbarNotifier) : Logger {

    override fun error(message: String, stackTrace: Array<StackTraceElement>, throwable: Throwable?) {
        notifier.send(Level.ERROR, message, stackTrace.toStackTraceString(), throwable)
    }

    override fun warn(message: String, stackTrace: Array<StackTraceElement>, throwable: Throwable?) {
        notifier.send(Level.WARNING, message, stackTrace.toStackTraceString(), throwable)
    }

    override fun info(message: String, stackTrace: Array<StackTraceElement>) {}

    override fun debug(message: String, stackTrace: Array<StackTraceElement>) {}

    private fun Array<StackTraceElement>.toStackTraceString(): String {
        val throwable = Exception().also { it.stackTrace = this }
        return throwable.stackTraceToString()
    }
}
