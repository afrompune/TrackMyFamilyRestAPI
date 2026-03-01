package com.ak.track_my_family

import cats.effect.*
import com.comcast.ip4s.*
import org.http4s.*
import org.http4s.dsl.Http4sDsl
import org.http4s.ember.server.EmberServerBuilder
import org.http4s.implicits.*
import org.http4s.server.Router
import io.circe.*
import io.circe.generic.semiauto.deriveDecoder
import io.circe.parser.*



case class Family(name: String, secret: String)

case class Status(status: String)

implicit val nestedDecoder: Decoder[Family] = deriveDecoder[Family]

object Main extends IOApp {
  // Define the routes for the application
  val httpRoutes: HttpRoutes[IO] = {
    // Import the DSL to use syntax like Ok(...), GET, ->, Root
    val dsl = new Http4sDsl[IO] {}
    import dsl.*

    HttpRoutes.of[IO] {
      // Handle a GET request to the /ping path
      case GET -> Root / "ping" =>
        Ok("pong")

      // Handle a GET request to the /hello/:name path, capturing a path parameter
      case GET -> Root / "hello" / name =>
        Ok(s"Hello, $name!")

      case req@POST -> Root / "AddFamily" =>
        for {
          bodyString <- req.as[String]
          _ <- IO.println(s"Raw Body: $bodyString")
          family <- IO.fromEither(decode[Family](bodyString))
          _ <- IO.println(s"Got $family")
          resp: Response[IO] <- {

            //Below 3 imports required for automatic JSON conversion from case class object to JSON
            //Global imports are causing conflicts and job to fail
            import io.circe.syntax.*
            import org.http4s.circe.CirceEntityCodec.*
            import io.circe.generic.auto.deriveEncoder
            //            Ok("""{"status" : "Success"}""".stripMargin)
            Ok(Status(s"Successfully added family: ${family.name}").asJson)
          }
        } yield (resp)
    }
  }

  // Combine routes into an HttpApp (a total function from Request to IO[Response])
  val httpApp: HttpApp[IO] = Router(
    "/" -> httpRoutes
    // You can mount other services under different base paths
    // "/api" -> anotherHttpRoutes
  ).orNotFound

  // The main run method required by IOApp
  override def run(args: List[String]): IO[ExitCode] = {
    EmberServerBuilder
      .default[IO]
      .withHost(ipv4"0.0.0.0")
      .withPort(port"9001")
      .withHttpApp(httpApp)
      .build
      .useForever // Keeps the server running indefinitely until manually stopped/canceled
      .as(ExitCode.Success)
  }

  helloClient("a", "s")

}
