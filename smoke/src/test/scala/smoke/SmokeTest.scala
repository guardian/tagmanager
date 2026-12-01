package smoke

import java.net.URI
import org.scalatest.funsuite.AnyFunSuite

class SmokeTest extends AnyFunSuite {
  private val goodBody = s"""{"id":${Fixture.id},"name":"${Fixture.name}"}"""

  test("require the exact numeric pillar id and name") {
    Fixture.assertPillar(200, goodBody)
    Seq(
      s"""{"id":"${Fixture.id}","name":"${Fixture.name}"}""",
      s"""{"id":${Fixture.id + 1},"name":"${Fixture.name}"}""",
      s"""{"id":${Fixture.id},"name":"different"}""",
      "{}",
      "null"
    ).foreach { body =>
      assert(
        intercept[IllegalArgumentException](Fixture.assertPillar(200, body)).getMessage
          .contains("Response mismatch")
      )
    }
    assert(
      intercept[IllegalStateException](Fixture.assertPillar(200, "not JSON")).getMessage
        .contains("not JSON")
    )
  }

  test("distinguish authentication failure from a missing record") {
    Seq(401, 403, 419).foreach { status =>
      assert(
        intercept[IllegalStateException](Fixture.assertPillar(status, "")).getMessage.startsWith("Auth:")
      )
    }
    assert(
      intercept[IllegalStateException](Fixture.assertPillar(404, "")).getMessage
        .startsWith("Response mismatch:")
    )
  }

  test("poll only while the new stack is being created") {
    assert(!Provision.stackComplete("CREATE_IN_PROGRESS"))
    assert(Provision.stackComplete("CREATE_COMPLETE"))
    Seq("CREATE_FAILED", "ROLLBACK_IN_PROGRESS", "ROLLBACK_COMPLETE", "DELETE_COMPLETE").foreach {
      status =>
        assert(
          intercept[IllegalStateException](Provision.stackComplete(status)).getMessage.contains(status)
        )
    }
  }

  test("reject a wrong emulator version or missing service before provisioning") {
    val endpoint = URI.create("http://127.0.0.1:14566")
    val health =
      """{"version":"1.5.46","services":{"cloudformation":"available","s3":"available","dynamodb":"available"}}"""
    Smoke.checkMiniStackHealth(endpoint, health)
    assert(
      intercept[IllegalArgumentException] {
        Smoke.checkMiniStackHealth(endpoint, health.replace("1.5.46", "1.5.45"))
      }.getMessage.contains("expected 1.5.46, got 1.5.45")
    )
    assert(
      intercept[IllegalArgumentException] {
        Smoke.checkMiniStackHealth(endpoint, health.replace("dynamodb", "other"))
      }.getMessage.contains("dynamodb unavailable")
    )
  }
}
