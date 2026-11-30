package net.chrissearle.alpacamet.safety

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.ktor.http.HttpStatusCode
import net.chrissearle.alpacamet.FIXTURE_NOW
import net.chrissearle.alpacamet.appTest
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class PollScheduleTest :
    FunSpec({
        test("the next poll follows met.no's Expires header") {
            appTest {
                pollSite(metNo.fixture("dry.json", expires = FIXTURE_NOW.plusSeconds(180))) shouldBe 3.minutes
            }
        }

        test("the interval stays between 1 and 5 minutes") {
            appTest {
                pollSite(metNo.fixture("dry.json", expires = FIXTURE_NOW.minusSeconds(60))) shouldBe 1.minutes
                pollSite(metNo.fixture("dry.json", expires = FIXTURE_NOW.plusSeconds(3600))) shouldBe 5.minutes
                pollSite(metNo.fixture("dry.json")) shouldBe 5.minutes
            }
        }

        test("failures back off from 30 seconds, doubling up to 5 minutes") {
            appTest {
                val delays = (1..6).map { pollSite(metNo.status(HttpStatusCode.BadGateway)) }

                delays shouldContainExactly
                    listOf(30.seconds, 60.seconds, 120.seconds, 240.seconds, 5.minutes, 5.minutes)
            }
        }
    })
