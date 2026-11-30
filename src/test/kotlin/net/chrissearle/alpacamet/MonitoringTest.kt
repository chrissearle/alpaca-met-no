package net.chrissearle.alpacamet

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.server.config.MapApplicationConfig
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication

private fun appTest(block: suspend ApplicationTestBuilder.() -> Unit) =
    testApplication {
        environment { config = MapApplicationConfig() }
        application { module() }
        block()
    }

class MonitoringTest :
    FunSpec({
        test("version reports development when no image tag is on the classpath") {
            appTest {
                val response = client.get("/version")

                response.status shouldBe HttpStatusCode.OK
                response.bodyAsText() shouldBe "development"
            }
        }

        test("liveness is OK while the process is up") {
            appTest {
                client.get("/health/live").status shouldBe HttpStatusCode.OK
            }
        }

        test("readiness is OK") {
            appTest {
                client.get("/health/ready").status shouldBe HttpStatusCode.OK
            }
        }
    })
