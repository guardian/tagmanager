package smoke

import com.fasterxml.jackson.databind.ObjectMapper
import com.gu.pandomainauth.model.{AuthenticatedUser, User}
import com.gu.pandomainauth.service.{CookieUtils, KeyPair}
import com.gu.pandomainauth.service.CryptoConf.SigningAndVerification

import java.security.KeyPairGenerator
import java.time.Instant
import java.util.Base64

private[smoke] object Fixture {
  val json = new ObjectMapper()
  val id = 7654321L
  val name = "Packaged smoke pillar"
  val route = s"/api/pillar/$id"
  val table = "tag-manager-pillars-DEV"
  private val email = "tag-manager-smoke@guardian.co.uk"
  private val cookieName = "tag-manager-smoke"

  final class Auth {
    private val generator = KeyPairGenerator.getInstance("RSA")
    generator.initialize(2048)
    private val keys = generator.generateKeyPair()
    private def base64(bytes: Array[Byte]): String =
      Base64.getEncoder.encodeToString(bytes)

    val settings: String =
      s"""cookieName=$cookieName
         |clientId=smoke
         |clientSecret=unused
         |discoveryDocumentUrl=http://127.0.0.1:1/unused
         |publicKey=${base64(keys.getPublic.getEncoded)}
         |privateKey=${base64(keys.getPrivate.getEncoded)}
         |""".stripMargin

    def cookie: String = {
      val user = AuthenticatedUser(
        User("Smoke", "Fixture", email, None),
        authenticatingSystem = "release-smoke",
        // Do not claim cached Tag Manager validation: exercise editorial permissions.
        authenticatedIn = Set("release-smoke"),
        expires = Instant.now().plusSeconds(600),
        multiFactor = true
      )
      val signing = SigningAndVerification(
        KeyPair(keys.getPublic, keys.getPrivate),
        Seq.empty
      )
      s"$cookieName=${CookieUtils.generateCookieData(user, signing)}"
    }
  }

  val permissions: String =
    s"""[{"permission":{"name":"tag_manager_access","app":"tag-manager"},
       |"overrides":[{"userId":"$email","active":true}]}]""".stripMargin

  def assertPillar(status: Int, body: String): Unit = status match {
    case 401 | 403 | 419 =>
      throw new IllegalStateException(
        s"Auth: synthetic PanDomain request rejected (HTTP $status)"
      )
    case 200 =>
      val pillar =
        try json.readTree(body)
        catch {
          case _: com.fasterxml.jackson.core.JsonProcessingException =>
            throw new IllegalStateException(
              "Response mismatch: pillar response was not JSON"
            )
        }
      require(
        pillar != null && pillar.path("id").isIntegralNumber && pillar
          .path("id")
          .canConvertToLong &&
          pillar.path("id").longValue() == id && pillar
            .path("name")
            .asText() == name,
        s"Response mismatch: expected pillar $id named '$name'"
      )
    case other =>
      throw new IllegalStateException(
        s"Response mismatch: expected pillar $id, got HTTP $other"
      )
  }
}
