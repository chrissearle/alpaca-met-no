package net.chrissearle.alpacamet

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode

class MonitoringTest :
    FunSpec({
        test("version reports development when no build info is on the classpath") {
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

        test("readiness waits for every Site's first poll attempt") {
            appTest {
                client.get("/health/ready").status shouldBe HttpStatusCode.ServiceUnavailable

                pollAll()

                client.get("/health/ready").status shouldBe HttpStatusCode.OK
            }
        }

        test("readiness does not depend on met.no being up") {
            appTest {
                pollAll(metNo.status(HttpStatusCode.InternalServerError))

                client.get("/health/ready").status shouldBe HttpStatusCode.OK
            }
        }
    })
