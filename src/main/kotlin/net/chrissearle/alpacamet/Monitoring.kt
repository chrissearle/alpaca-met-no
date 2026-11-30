package net.chrissearle.alpacamet

import arrow.core.raise.either
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.plugins.callid.CallId
import io.ktor.server.plugins.callid.callIdMdc
import io.ktor.server.plugins.calllogging.CallLogging
import io.ktor.server.request.path
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import net.chrissearle.alpacamet.api.BuildInfo
import net.chrissearle.alpacamet.api.respondPlainText
import org.slf4j.event.Level
import java.util.UUID

private const val HEALTH_PATH = "/health"

fun Application.configureMonitoring(isReady: () -> Boolean) {
    install(CallLogging) {
        level = Level.INFO
        filter { call -> !call.request.path().startsWith(HEALTH_PATH) }
        callIdMdc("call-id")
        disableDefaultColors()
    }
    install(CallId) {
        header(HttpHeaders.XRequestId)
        generate { UUID.randomUUID().toString() }
        verify { callId: String -> callId.isNotEmpty() }
    }

    routing {
        get("/version") {
            either { BuildInfo.imageTag() }.respondPlainText()
        }

        // Liveness: the process is up and serving HTTP.
        get("$HEALTH_PATH/live") {
            call.respondText("OK")
        }

        // Readiness: config is loaded and every Site has had a poll attempt - whatever its result.
        // It must never depend on met.no being reachable: an outage should report Unsafe, not drop the pod.
        get("$HEALTH_PATH/ready") {
            if (isReady()) {
                call.respondText("OK")
            } else {
                call.respondText(
                    "Waiting for the first Nowcast poll of every Site",
                    status = HttpStatusCode.ServiceUnavailable
                )
            }
        }
    }
}
