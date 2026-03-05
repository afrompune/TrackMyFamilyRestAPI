package com.ak.track_my_family

import cats.effect.*
import cats.data.{Kleisli, OptionT}
import cats.implicits.*
import com.comcast.ip4s.*
import org.http4s.*
import org.http4s.dsl.Http4sDsl
import org.http4s.ember.server.EmberServerBuilder
import org.http4s.implicits.*
import org.http4s.server.Router
import org.http4s.server.middleware.CORS
import org.http4s.headers.`WWW-Authenticate`
import io.circe.*
import io.circe.generic.semiauto.{deriveDecoder, deriveEncoder}
import io.circe.parser.*
import io.circe.syntax.*
import org.http4s.circe.CirceEntityCodec.*
import org.http4s.server.AuthMiddleware
import org.typelevel.ci.CIString
import pdi.jwt.{Jwt, JwtAlgorithm, JwtClaim}
import scala.concurrent.duration.*

import java.time.Instant

// Authentication related case classes
case class User(id: String, email: String, passwordHash: String, familyId: Option[String])
case class LoginRequest(email: String, password: String)
case class LoginResponse(token: String, refreshToken: String, userId: String)
case class RegisterRequest(email: String, password: String, name: String)
case class AuthResponse(message: String, userId: Option[String] = None)
case class TokenResponse(accessToken: String, refreshToken: String)
case class RefreshTokenRequest(refreshToken: String)

// Existing case classes
case class Family(name: String, secret: String)
case class Status(status: String)

// Decoders and Encoders
implicit val userDecoder: Decoder[User] = deriveDecoder[User]
implicit val userEncoder: Encoder[User] = deriveEncoder[User]
implicit val loginRequestDecoder: Decoder[LoginRequest] = deriveDecoder[LoginRequest]
implicit val loginResponseEncoder: Encoder[LoginResponse] = deriveEncoder[LoginResponse]
implicit val registerRequestDecoder: Decoder[RegisterRequest] = deriveDecoder[RegisterRequest]
implicit val authResponseEncoder: Encoder[AuthResponse] = deriveEncoder[AuthResponse]
implicit val tokenResponseEncoder: Encoder[TokenResponse] = deriveEncoder[TokenResponse]
implicit val refreshTokenRequestDecoder: Decoder[RefreshTokenRequest] = deriveDecoder[RefreshTokenRequest]
implicit val familyDecoder: Decoder[Family] = deriveDecoder[Family]
implicit val statusEncoder: Encoder[Status] = deriveEncoder[Status]

object AuthService {
  // In production, these should be in environment variables or config file
  private val secretKey = "your-secret-key-here-change-in-production"
  private val jwtAlgorithm = JwtAlgorithm.HS256
  private val tokenExpiration: Long = 3600 // 1 hour in seconds
  private val refreshTokenExpiration: Long = 2592000 // 30 days in seconds

  // Simple in-memory user store (replace with database in production)
  private var users: Map[String, User] = Map.empty
  private var refreshTokens: Map[String, String] = Map.empty // refreshToken -> userId
  private var userRefreshTokens: Map[String, List[String]] = Map.empty // userId -> list of refresh tokens

  def generateToken(userId: String, expirationSeconds: Long = tokenExpiration): String = {
    val now = Instant.now.getEpochSecond
    val claim = JwtClaim(
      expiration = Some(now + expirationSeconds),
      issuedAt = Some(now),
      subject = Some(userId)
    )
    Jwt.encode(claim, secretKey, jwtAlgorithm)
  }

  def generateRefreshToken(userId: String): String = {
    val refreshToken = generateToken(userId, refreshTokenExpiration)
    refreshTokens = refreshTokens + (refreshToken -> userId)

    // Track refresh tokens per user
    val userTokens = userRefreshTokens.getOrElse(userId, List.empty)
    userRefreshTokens = userRefreshTokens + (userId -> (refreshToken :: userTokens))

    refreshToken
  }

  def validateToken(token: String): Option[String] = {
    Jwt.decode(token, secretKey, Seq(jwtAlgorithm)).toOption
      .flatMap(claim => claim.subject)
  }

  def validateRefreshToken(refreshToken: String): Option[String] = {
    refreshTokens.get(refreshToken)
      .flatMap { userId =>
        Jwt.decode(refreshToken, secretKey, Seq(jwtAlgorithm)).toOption
          .flatMap(claim => claim.subject)
          .filter(_ == userId)
      }
  }

  def registerUser(email: String, password: String, name: String): Option[User] = {
    if (users.values.exists(_.email.equalsIgnoreCase(email))) None
    else {
      // In production, use proper password hashing (e.g., bcrypt)
      val userId = java.util.UUID.randomUUID().toString
      val user = User(userId, email, password, None)
      users = users + (userId -> user)
      Some(user)
    }
  }

  def authenticateUser(email: String, password: String): Option[User] = {
    users.values.find(u => u.email.equalsIgnoreCase(email) && u.passwordHash == password)
  }

  def invalidateRefreshToken(refreshToken: String): Unit = {
    refreshTokens.get(refreshToken).foreach { userId =>
      refreshTokens = refreshTokens - refreshToken

      // Remove from user's token list
      userRefreshTokens.get(userId).foreach { tokens =>
        userRefreshTokens = userRefreshTokens + (userId -> tokens.filter(_ != refreshToken))
      }
    }
  }

  def invalidateAllUserTokens(userId: String): Unit = {
    userRefreshTokens.getOrElse(userId, List.empty).foreach { token =>
      refreshTokens = refreshTokens - token
    }
    userRefreshTokens = userRefreshTokens - userId
  }

  def getUser(id: String): Option[User] = users.get(id)
}

object Main extends IOApp {
  val dsl = new Http4sDsl[IO] {}
  import dsl.*

  // Authentication middleware - FIXED: use map(_.head) instead of flatMap(_.headOption)
  val authUser: Kleisli[IO, Request[IO], Either[String, User]] = Kleisli { request =>
    val authHeader = request.headers.get(CIString("Authorization")).map(_.head)

    authHeader match {
      case Some(header) if header.value.startsWith("Bearer ") =>
        val token = header.value.substring(7)
        AuthService.validateToken(token) match {
          case Some(userId) =>
            AuthService.getUser(userId) match {
              case Some(user) => IO.pure(Right(user))
              case None => IO.pure(Left("User not found"))
            }
          case None => IO.pure(Left("Invalid or expired token"))
        }
      case Some(_) => IO.pure(Left("Invalid Authorization header format. Use: Bearer <token>"))
      case None => IO.pure(Left("Missing Authorization header"))
    }
  }

  // Define onFailure handler
  val onFailure: AuthedRoutes[String, IO] = Kleisli { req =>
    OptionT.liftF(Forbidden(req.context))
  }

  val authMiddleware: AuthMiddleware[IO, User] = AuthMiddleware(authUser, onFailure)

  // Define the routes for the application
  val httpRoutes: HttpRoutes[IO] = {
    // Public routes (no authentication required)
    val publicRoutes = HttpRoutes.of[IO] {
      case GET -> Root / "ping" =>
        Ok("pong")

      case GET -> Root / "hello" / name =>
        Ok(s"Hello, $name! (Public endpoint - no auth required)")

      case req @ POST -> Root / "auth" / "register" =>
        for {
          registerReq <- req.as[RegisterRequest]
          _ <- IO.println(s"Registration attempt: ${registerReq.email}")
          result <- AuthService.registerUser(registerReq.email, registerReq.password, registerReq.name) match {
            case Some(user) =>
              Ok(AuthResponse(s"User registered successfully", Some(user.id)).asJson)
            case None =>
              BadRequest(AuthResponse("Email already exists or invalid data").asJson)
          }
        } yield result

      case req @ POST -> Root / "auth" / "login" =>
        for {
          loginReq <- req.as[LoginRequest]
          result <- AuthService.authenticateUser(loginReq.email, loginReq.password) match {
            case Some(user) =>
              val token = AuthService.generateToken(user.id)
              val refreshToken = AuthService.generateRefreshToken(user.id)
              Ok(LoginResponse(token, refreshToken, user.id).asJson)
            case None =>
              Unauthorized(
                `WWW-Authenticate`(Challenge("Bearer", "track-my-family", Map.empty)),
                AuthResponse("Invalid credentials").asJson
              )
          }
        } yield result

      case req @ POST -> Root / "auth" / "refresh" =>
        for {
          refreshReq <- req.as[RefreshTokenRequest]
          result <- AuthService.validateRefreshToken(refreshReq.refreshToken) match {
            case Some(userId) =>
              AuthService.getUser(userId) match {
                case Some(user) =>
                  val newToken = AuthService.generateToken(user.id)
                  val newRefreshToken = AuthService.generateRefreshToken(user.id)
                  AuthService.invalidateRefreshToken(refreshReq.refreshToken)
                  Ok(TokenResponse(newToken, newRefreshToken).asJson)
                case None =>
                  Unauthorized(
                    `WWW-Authenticate`(Challenge("Bearer", "track-my-family", Map.empty)),
                    AuthResponse("User not found").asJson
                  )
              }
            case None =>
              Unauthorized(
                `WWW-Authenticate`(Challenge("Bearer", "track-my-family", Map.empty)),
                AuthResponse("Invalid refresh token").asJson
              )
          }
        } yield result

      case req @ POST -> Root / "auth" / "logout" =>
        for {
          refreshReq <- req.as[RefreshTokenRequest]
          _ = AuthService.invalidateRefreshToken(refreshReq.refreshToken)
          resp <- Ok(AuthResponse("Logged out successfully").asJson)
        } yield resp
    }

    // Protected routes (require authentication)
    val protectedRoutes = AuthedRoutes.of[User, IO] {
      // GET /hello/protected/:name - with authenticated user
      case GET -> Root / "hello" / "protected" / name as user =>
        Ok(s"Hello, $name! Your user ID is ${user.id} and email is ${user.email}")

      // POST /AddFamily - with authenticated user
      // POST /AddFamily - with authenticated user
      case req @ POST -> Root / "AddFamily" as user =>
        // Bring the implicit EntityDecoder into scope
        implicit val stringDecoder: EntityDecoder[IO, String] = EntityDecoder.text[IO]

        for {
          // Access the original request body through req.req
          bodyString <- req.req.as[String]
          _ <- IO.println(s"Raw Body from user ${user.id}: $bodyString")
          family <- IO.fromEither(decode[Family](bodyString))
          _ <- IO.println(s"Got $family from user ${user.id}")
          resp <- Ok(Status(s"Successfully added family: ${family.name}").asJson)
        } yield resp

      // GET /profile - get authenticated user profile
      case GET -> Root / "profile" as user =>
        Ok(user.asJson)

      // POST /auth/logout/all - logout from all devices (protected)
      case POST -> Root / "auth" / "logout" / "all" as user =>
        IO {
          AuthService.invalidateAllUserTokens(user.id)
        } *> Ok(AuthResponse("Logged out from all devices successfully").asJson)

      // GET /me - alias for profile
      case GET -> Root / "me" as user =>
        Ok(user.asJson)
    }

    val authenticatedRoutes = authMiddleware(protectedRoutes)
    publicRoutes <+> authenticatedRoutes
  }

  // CORS configuration
  val corsHttpRoutes: HttpRoutes[IO] = CORS.policy
    .withAllowOriginAll
    .withAllowMethodsAll
    .withAllowCredentials(true)
    .apply(httpRoutes)

  // Combine routes into an HttpApp with CORS enabled
  val httpApp: HttpApp[IO] = Router(
    "/" -> corsHttpRoutes
  ).orNotFound

  // The main run method required by IOApp
  override def run(args: List[String]): IO[ExitCode] = {
    val initialize = IO {
      AuthService.registerUser("test@example.com", "password123", "Test User")
      println("=" * 60)
      println("🚀 TRACK MY FAMILY SERVER STARTING")
      println("=" * 60)
      println("Server running at http://localhost:9001")
      println("\nTest user credentials:")
      println("  Email: test@example.com")
      println("  Password: password123")
      println("\nAvailable endpoints:")
      println("  Public:")
      println("    GET  /ping")
      println("    GET  /hello/:name")
      println("    POST /auth/register")
      println("    POST /auth/login")
      println("    POST /auth/refresh")
      println("    POST /auth/logout")
      println("  Protected (require Bearer token):")
      println("    GET  /hello/protected/:name")
      println("    POST /AddFamily")
      println("    GET  /profile")
      println("    GET  /me")
      println("    POST /auth/logout/all")
      println("=" * 60)
    }

    initialize *>
      EmberServerBuilder
        .default[IO]
        .withHost(ipv4"0.0.0.0")
        .withPort(port"9001")
        .withHttpApp(httpApp)
        .build
        .useForever
        .as(ExitCode.Success)
  }
}
