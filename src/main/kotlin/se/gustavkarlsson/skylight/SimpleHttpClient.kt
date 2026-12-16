package se.gustavkarlsson.skylight

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import se.gustavkarlsson.skylight.logging.logDebug

object SimpleHttpClient {
    private val client = HttpClient(CIO)

    suspend fun get(url: String): String {
        logDebug { "Requesting data from $url" }
        val body = client.get(url).bodyAsText()
        logDebug { "Successfully got data from $url" }
        return body
    }

    suspend fun post(url: String, jsonBody: String, headers: Map<String, String> = emptyMap()) {
        logDebug { "Posting data to $url" }
        client.post(url) {
            contentType(ContentType.Application.Json)
            headers.forEach { (name, value) -> header(name, value) }
            setBody(jsonBody)
        }.bodyAsText()
        logDebug { "Successfully posted data to $url" }
    }
}
