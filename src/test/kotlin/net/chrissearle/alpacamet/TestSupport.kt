package net.chrissearle.alpacamet

import io.ktor.client.HttpClient
import io.ktor.client.request.forms.FormDataContent
import io.ktor.client.request.get
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.Parameters
import io.ktor.server.config.ApplicationConfig
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

const val SITES_CONFIG = "config/sites.yaml"

/** Runs the real application with a config from test resources, driven over HTTP only. */
fun appTest(
    configResource: String = SITES_CONFIG,
    block: suspend ApplicationTestBuilder.() -> Unit
) = testApplication {
    environment { config = ApplicationConfig(configResource) }
    application { module() }
    block()
}

suspend fun HttpResponse.json(): JsonObject = Json.parseToJsonElement(bodyAsText()).jsonObject

suspend fun HttpClient.alpacaGet(
    path: String,
    vararg query: Pair<String, Any>
): HttpResponse =
    get(
        path +
            query.joinToString(prefix = if (query.isEmpty()) "" else "?", separator = "&") {
                "${it.first}=${it.second}"
            }
    )

suspend fun HttpClient.alpacaPut(
    path: String,
    vararg form: Pair<String, Any>
): HttpResponse =
    put(path) {
        setBody(FormDataContent(Parameters.build { form.forEach { (name, value) -> append(name, value.toString()) } }))
    }
