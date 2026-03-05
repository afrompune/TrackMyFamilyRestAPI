package com.ak.track_my_family.test

import cats.effect.IO
import com.ak.track_my_family.*
import org.http4s.client.dsl.io.*
import org.http4s.ember.client.EmberClientBuilder
import org.http4s.circe.CirceEntityCodec.*
import io.circe.generic.auto.*
import io.circe.syntax.*
import org.http4s.Method.{GET, POST}
import org.http4s.headers.Authorization
import org.http4s.{AuthScheme, Credentials, Uri}
import scala.concurrent.duration.*

object TestClient {

  private val baseUri = Uri.unsafeFromString("http://localhost:9001")

  // Helper to create a client and run a request
  private def withClient[A](request: org.http4s.client.Client[IO] => IO[A]): IO[A] = {
    EmberClientBuilder.default[IO]
      .withTimeout(10.seconds)
      .withIdleConnectionTime(30.seconds)
      .build
      .use(request)
  }

  // Register a new user
  def registerUser(email: String, password: String, name: String): IO[Either[String, AuthResponse]] = {
    withClient { httpClient =>
      val req = POST(RegisterRequest(email, password, name).asJson, baseUri / "auth" / "register")

      httpClient.run(req).use { response =>
        if (response.status.isSuccess) {
          response.as[AuthResponse].map(Right(_))
        } else {
          // Try to decode as AuthResponse first (for structured errors), fall back to string
          response.as[AuthResponse].attempt.flatMap {
            case Right(authResponse) =>
              IO.pure(Left(s"Registration failed (${response.status}): ${authResponse.message}"))
            case Left(_) =>
              response.as[String].map(body => Left(s"Registration failed (${response.status}): $body"))
          }
        }
      }
    }
  }

  // Login
  def login(email: String, password: String): IO[Either[String, LoginResponse]] = {
    withClient { httpClient =>
      val req = POST(LoginRequest(email, password).asJson, baseUri / "auth" / "login")

      httpClient.run(req).use { response =>
        if (response.status.isSuccess) {
          response.as[LoginResponse].map(Right(_))
        } else {
          response.as[AuthResponse].attempt.flatMap {
            case Right(authResponse) =>
              IO.pure(Left(s"Login failed (${response.status}): ${authResponse.message}"))
            case Left(_) =>
              response.as[String].map(body => Left(s"Login failed (${response.status}): $body"))
          }
        }
      }
    }
  }

  // Refresh token - FIXED to handle AuthResponse errors
  def refreshToken(refreshToken: String): IO[Either[String, TokenResponse]] = {
    withClient { httpClient =>
      val req = POST(RefreshTokenRequest(refreshToken).asJson, baseUri / "auth" / "refresh")

      httpClient.run(req).use { response =>
        if (response.status.isSuccess) {
          response.as[TokenResponse].map(Right(_))
        } else {
          // Try to decode as AuthResponse first (since server returns this format for errors)
          response.as[AuthResponse].attempt.flatMap {
            case Right(authResponse) =>
              IO.pure(Left(s"Token refresh failed (${response.status}): ${authResponse.message}"))
            case Left(_) =>
              response.as[String].map(body => Left(s"Token refresh failed (${response.status}): $body"))
          }
        }
      }
    }
  }

  // Logout
  def logout(refreshToken: String): IO[Either[String, AuthResponse]] = {
    withClient { httpClient =>
      val req = POST(RefreshTokenRequest(refreshToken).asJson, baseUri / "auth" / "logout")

      httpClient.run(req).use { response =>
        if (response.status.isSuccess) {
          response.as[AuthResponse].map(Right(_))
        } else {
          response.as[AuthResponse].attempt.flatMap {
            case Right(authResponse) =>
              IO.pure(Left(s"Logout failed (${response.status}): ${authResponse.message}"))
            case Left(_) =>
              response.as[String].map(body => Left(s"Logout failed (${response.status}): $body"))
          }
        }
      }
    }
  }

  // Logout from all devices
  def logoutAll(token: String): IO[Either[String, AuthResponse]] = {
    withClient { httpClient =>
      val req = POST(baseUri / "auth" / "logout" / "all")
        .withHeaders(Authorization(Credentials.Token(AuthScheme.Bearer, token)))

      httpClient.run(req).use { response =>
        if (response.status.isSuccess) {
          response.as[AuthResponse].map(Right(_))
        } else {
          response.as[AuthResponse].attempt.flatMap {
            case Right(authResponse) =>
              IO.pure(Left(s"Logout all failed (${response.status}): ${authResponse.message}"))
            case Left(_) =>
              response.as[String].map(body => Left(s"Logout all failed (${response.status}): $body"))
          }
        }
      }
    }
  }

  // Public hello
  def publicHello(name: String): IO[Either[String, String]] = {
    withClient { httpClient =>
      val req = GET(baseUri / "hello" / name)

      httpClient.run(req).use { response =>
        if (response.status.isSuccess) {
          response.as[String].map(Right(_))
        } else {
          response.as[String].flatMap { body =>
            IO.pure(Left(s"Public hello failed (${response.status}): $body"))
          }
        }
      }
    }
  }

  // Protected hello
  def protectedHello(name: String, token: String): IO[Either[String, String]] = {
    withClient { httpClient =>
      val req = GET(baseUri / "hello" / "protected" / name)
        .withHeaders(Authorization(Credentials.Token(AuthScheme.Bearer, token)))

      httpClient.run(req).use { response =>
        if (response.status.isSuccess) {
          response.as[String].map(Right(_))
        } else {
          response.as[AuthResponse].attempt.flatMap {
            case Right(authResponse) =>
              IO.pure(Left(s"Protected hello failed (${response.status}): ${authResponse.message}"))
            case Left(_) =>
              response.as[String].map(body => Left(s"Protected hello failed (${response.status}): $body"))
          }
        }
      }
    }
  }

  // Ping
  def ping(): IO[Either[String, String]] = {
    withClient { httpClient =>
      val req = GET(baseUri / "ping")

      httpClient.run(req).use { response =>
        if (response.status.isSuccess) {
          response.as[String].map(Right(_))
        } else {
          response.as[String].flatMap { body =>
            IO.pure(Left(s"Ping failed (${response.status}): $body"))
          }
        }
      }
    }
  }

  // Add family
  def addFamily(name: String, secret: String, token: String): IO[Either[String, Status]] = {
    withClient { httpClient =>
      val req = POST(Family(name, secret).asJson, baseUri / "AddFamily")
        .withHeaders(Authorization(Credentials.Token(AuthScheme.Bearer, token)))

      httpClient.run(req).use { response =>
        if (response.status.isSuccess) {
          response.as[Status].map(Right(_))
        } else {
          response.as[AuthResponse].attempt.flatMap {
            case Right(authResponse) =>
              IO.pure(Left(s"Add family failed (${response.status}): ${authResponse.message}"))
            case Left(_) =>
              response.as[String].map(body => Left(s"Add family failed (${response.status}): $body"))
          }
        }
      }
    }
  }

  // Get profile
  def getProfile(token: String): IO[Either[String, User]] = {
    withClient { httpClient =>
      val req = GET(baseUri / "profile")
        .withHeaders(Authorization(Credentials.Token(AuthScheme.Bearer, token)))

      httpClient.run(req).use { response =>
        if (response.status.isSuccess) {
          response.as[User].map(Right(_))
        } else {
          response.as[AuthResponse].attempt.flatMap {
            case Right(authResponse) =>
              IO.pure(Left(s"Get profile failed (${response.status}): ${authResponse.message}"))
            case Left(_) =>
              response.as[String].map(body => Left(s"Get profile failed (${response.status}): $body"))
          }
        }
      }
    }
  }

  // Get me
  def getMe(token: String): IO[Either[String, User]] = {
    withClient { httpClient =>
      val req = GET(baseUri / "me")
        .withHeaders(Authorization(Credentials.Token(AuthScheme.Bearer, token)))

      httpClient.run(req).use { response =>
        if (response.status.isSuccess) {
          response.as[User].map(Right(_))
        } else {
          response.as[AuthResponse].attempt.flatMap {
            case Right(authResponse) =>
              IO.pure(Left(s"Get me failed (${response.status}): ${authResponse.message}"))
            case Left(_) =>
              response.as[String].map(body => Left(s"Get me failed (${response.status}): $body"))
          }
        }
      }
    }
  }
}