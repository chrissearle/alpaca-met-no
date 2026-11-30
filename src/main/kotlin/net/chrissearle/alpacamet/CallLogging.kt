package net.chrissearle.alpacamet

import io.github.oshai.kotlinlogging.KLogger
import net.chrissearle.alpacamet.api.ApiError

fun KLogger.logApiError(error: ApiError) {
    warn { "API Error: $error" }
}
