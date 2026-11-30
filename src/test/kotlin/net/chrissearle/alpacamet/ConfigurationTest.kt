package net.chrissearle.alpacamet

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.datatest.withData
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.string.shouldContain
import net.chrissearle.alpacamet.config.InvalidConfiguration

class ConfigurationTest :
    FunSpec({
        context("startup fails with a clear message on an invalid config") {
            withData(
                nameFn = { it.first },
                "duplicate-device-number.yaml" to "duplicate deviceNumber: 0",
                "negative-device-number.yaml" to "sites[0].deviceNumber must not be negative",
                "latitude-out-of-range.yaml" to "sites[0].latitude must be within",
                "longitude-out-of-range.yaml" to "sites[0].longitude must be within",
                "blank-name.yaml" to "sites[0].name is required",
                "missing-user-agent.yaml" to "metno.userAgent is required",
                "no-sites.yaml" to "at least one Site must be configured"
            ) { (file, expected) ->
                val error =
                    shouldThrow<InvalidConfiguration> {
                        appTest("config/$file") { startApplication() }
                    }

                error.message shouldContain expected
            }
        }

        test("discovery settings are validated") {
            val error =
                shouldThrow<InvalidConfiguration> {
                    appTest(overrides = mapOf("alpaca.discovery.enabled" to "maybe")) { startApplication() }
                }

            error.message shouldContain "alpaca.discovery.enabled must be true or false"
        }

        test("every problem in the config is reported at once") {
            val error =
                shouldThrow<InvalidConfiguration> {
                    appTest("config/several-errors.yaml") { startApplication() }
                }

            error.message!!
                .lines()
                .filter {
                    it.startsWith(" - ")
                }.map { it.substringBefore(" must").substringBefore(" is ") } shouldContainExactly
                listOf(" - metno.userAgent", " - sites[0].deviceNumber", " - sites[0].latitude")
        }

        test("user config is merged over the packaged config only when ALPACA_MET_CONFIG is set") {
            withUserConfig(emptyArray(), null).toList() shouldContainExactly emptyList()
            withUserConfig(emptyArray(), "/config/mine.yaml").toList() shouldContainExactly
                listOf("-config=application.yaml", "-config=/config/mine.yaml")
            withUserConfig(arrayOf("-config=other.yaml"), "/config/mine.yaml").toList() shouldContainExactly
                listOf("-config=other.yaml")
        }
    })
