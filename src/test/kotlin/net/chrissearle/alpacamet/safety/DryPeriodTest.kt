package net.chrissearle.alpacamet.safety

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import net.chrissearle.alpacamet.CABIN
import net.chrissearle.alpacamet.HOME
import net.chrissearle.alpacamet.appTest
import net.chrissearle.alpacamet.isSafe

// Fixture timeline: rain-in-window.json has 1.2 mm/h in the 14:10-14:15 step; rain-beyond-window.json has
// 0.8 mm/h at 14:30. Home: 30 min window, threshold 0, Dry Period 15 min. Cabin: 45 min, 0.5 mm/h, 5 min.
class DryPeriodTest :
    FunSpec({
        test("after rain leaves the window the Site stays Unsafe for the whole Dry Period, then becomes Safe") {
            appTest {
                at("14:12")
                pollAll(metNo.fixture("rain-in-window.json")) // rain seen at 14:12

                at("14:16")
                pollAll() // the 14:10 step has ended: the window is dry
                client.isSafe(HOME) shouldBe false

                at("14:26")
                pollAll()
                client.isSafe(HOME) shouldBe false

                at("14:27") // 14:12 + 15 minutes
                client.isSafe(HOME) shouldBe true
            }
        }

        test("the Verdict reason says the Site is waiting out the Dry Period, and until when") {
            appTest {
                at("14:12")
                pollAll(metNo.fixture("rain-in-window.json"))
                at("14:16")
                pollAll()

                val verdict = verdict(0).shouldBeInstanceOf<Verdict.Unsafe>()
                verdict.cause shouldBe UnsafeCause.DryPeriod
                verdict.reason shouldContain "2026-11-30T14:27:00Z"
            }
        }

        test("rain reappearing during the Dry Period restarts it") {
            appTest {
                at("14:12")
                pollAll(metNo.fixture("rain-in-window.json")) // seen at 14:12
                at("14:20")
                pollAll(metNo.fixture("rain-beyond-window.json")) // 14:30 rain is now in the window: seen at 14:20
                at("14:21")
                pollAll(metNo.fixture("dry.json"))

                at("14:28")
                pollAll()
                client.isSafe(HOME) shouldBe false // 14:12 + 15 has passed, 14:20 + 15 has not

                at("14:35")
                pollAll()
                client.isSafe(HOME) shouldBe true
            }
        }

        test("an IsSafe query that sees rain counts as an observation") {
            appTest {
                at("14:12")
                pollAll(metNo.fixture("rain-in-window.json"))
                at("14:14")
                client.isSafe(HOME) shouldBe false // rain still in the window: seen at 14:14

                at("14:16")
                pollAll()
                at("14:28")
                pollAll()
                client.isSafe(HOME) shouldBe false // 14:14 + 15 = 14:29

                at("14:29")
                client.isSafe(HOME) shouldBe true
            }
        }

        test("a Site can override the Dry Period") {
            appTest {
                at("14:12")
                pollAll(metNo.fixture("rain-in-window.json"))
                at("14:16")
                pollAll()

                at("14:17")
                client.isSafe(CABIN) shouldBe true // 14:12 + 5
                client.isSafe(HOME) shouldBe false // 14:12 + 15
            }
        }

        test("a freshly started server with a dry window is Safe straight away") {
            appTest {
                pollAll(metNo.fixture("dry.json"))
                client.isSafe(HOME) shouldBe true
            }
        }

        test("Fail Closed takes priority over the Dry Period") {
            appTest {
                at("14:12")
                pollAll(metNo.fixture("rain-in-window.json"))
                at("14:16")
                pollAll(metNo.fixture("radar-unavailable.json"))

                verdict(0).shouldBeInstanceOf<Verdict.Unsafe>().cause shouldBe UnsafeCause.RadarCoverage
            }
        }
    })
