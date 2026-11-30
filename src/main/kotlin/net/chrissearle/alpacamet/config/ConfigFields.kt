package net.chrissearle.alpacamet.config

import arrow.core.Either
import arrow.core.flatMap
import arrow.core.left
import arrow.core.right
import io.ktor.server.config.ApplicationConfig

// Typed, labelled reads of single config values. Each returns the value or a message naming the exact setting.

internal fun ApplicationConfig.hasPath(path: String) = toMap().containsKey(path)

internal fun ApplicationConfig.stringOrNull(path: String) =
    propertyOrNull(path)?.getString()?.takeIf {
        it.isNotBlank()
    }

internal fun ApplicationConfig.requiredString(
    path: String,
    label: String
): Either<String, String> = stringOrNull(path)?.right() ?: "${fullName(label, path)} is required".left()

internal fun ApplicationConfig.requiredInt(
    path: String,
    label: String
): Either<String, Int> =
    requiredString(path, label).flatMap {
        it.toIntOrNull()?.right()
            ?: "${fullName(label, path)} must be a whole number".left()
    }

internal fun ApplicationConfig.requiredDouble(
    path: String,
    label: String
): Either<String, Double> =
    requiredString(path, label).flatMap {
        it.toDoubleOrNull()?.right()
            ?: "${fullName(label, path)} must be a number".left()
    }

internal fun ApplicationConfig.optionalInt(
    path: String,
    label: String,
    default: Int
): Either<String, Int> =
    stringOrNull(path)?.let { it.toIntOrNull()?.right() ?: "${fullName(label, path)} must be a whole number".left() }
        ?: default.right()

internal fun ApplicationConfig.optionalDouble(
    path: String,
    label: String,
    default: Double
): Either<String, Double> =
    stringOrNull(path)?.let { it.toDoubleOrNull()?.right() ?: "${fullName(label, path)} must be a number".left() }
        ?: default.right()

internal fun Either<String, Int>.positive(name: String): Either<String, Int> =
    flatMap { if (it > 0) it.right() else "$name must be greater than zero".left() }

internal fun Either<String, Double>.within(
    range: ClosedFloatingPointRange<Double>,
    name: String
): Either<String, Double> = flatMap { if (it in range) it.right() else "$name must be within $range".left() }

internal fun fullName(
    label: String,
    path: String
) = if (path.startsWith(label)) path else "$label.${path.substringAfterLast('.')}"

internal fun ApplicationConfig.optionalBoolean(
    path: String,
    label: String,
    default: Boolean
): Either<String, Boolean> =
    stringOrNull(path)?.let {
        it.lowercase().toBooleanStrictOrNull()?.right() ?: "${fullName(label, path)} must be true or false".left()
    } ?: default.right()
