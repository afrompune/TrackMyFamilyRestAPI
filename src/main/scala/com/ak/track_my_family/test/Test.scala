package com.ak.track_my_family.test

import cats.effect.{IO, IOApp}
import com.ak.track_my_family.*

object Test extends IOApp.Simple {

  def run: IO[Unit] = {
    for {
      _ <- IO.println("=" * 60)
      _ <- IO.println("🚀 TESTING TRACK MY FAMILY API")
      _ <- IO.println("=" * 60)

      // Test 1: Ping
      _ <- testPing()

      // Test 2: Public hello
      _ <- testPublicHello()

      // Test 3: Register
      _ <- testRegistration()

      // Test 4: Login
      loginResult <- testLogin()

      // Continue only if login succeeded
      _ <- loginResult match {
        case Right(loginResponse) =>
          for {
            _ <- testGetProfile(loginResponse.token)
            _ <- testGetMe(loginResponse.token)
            _ <- testProtectedHello(loginResponse.token)
            _ <- testAddFamily(loginResponse.token)

            // Test refresh token
            refreshResult <- testRefreshToken(loginResponse.refreshToken)
            _ <- refreshResult match {
              case Right(newTokens) =>
                testProtectedHello(newTokens.accessToken)
              case Left(error) =>
                IO.println(s"❌ Refresh token test failed: $error")
            }

            // Test logout all
            _ <- testLogoutAll(loginResponse.token)

            // Test invalid token
            _ <- testInvalidToken(loginResponse.token)

            // Test second user
            _ <- testRegistration2()
            loginResult2 <- testLogin2()
            _ <- loginResult2 match {
              case Right(loginResponse2) =>
                testLogout(loginResponse2.refreshToken)
              case Left(error) =>
                IO.println(s"❌ Second user login failed: $error")
            }
          } yield ()

        case Left(error) =>
          IO.println(s"❌ Login test failed: $error")
      }

      _ <- IO.println("=" * 60)
      _ <- IO.println("🏁 TESTS COMPLETED")
      _ <- IO.println("=" * 60)
    } yield ()
  }

  def testPing(): IO[Unit] = {
    for {
      _ <- IO.println("\n📡 Testing Ping Endpoint...")
      result <- TestClient.ping()
      _ <- result match {
        case Right(response) => IO.println(s"✅ Ping response: $response")
        case Left(error) => IO.println(s"❌ Ping failed: $error")
      }
    } yield ()
  }

  def testPublicHello(): IO[Unit] = {
    for {
      _ <- IO.println("\n👋 Testing Public Hello Endpoint...")
      result <- TestClient.publicHello("World")
      _ <- result match {
        case Right(response) => IO.println(s"✅ Public hello response: $response")
        case Left(error) => IO.println(s"❌ Public hello failed: $error")
      }
    } yield ()
  }

  def testRegistration(): IO[Unit] = {
    for {
      _ <- IO.println("\n📝 Testing User Registration...")
      result <- TestClient.registerUser("test1@example.com", "password123", "Test User")
      _ <- result match {
        case Right(response) => IO.println(s"✅ Registration successful: $response")
        case Left(error) => IO.println(s"❌ Registration failed: $error")
      }
    } yield ()
  }

  def testLogin(): IO[Either[String, LoginResponse]] = {
    for {
      _ <- IO.println("\n🔑 Testing User Login...")
      result <- TestClient.login("test@example.com", "password123")
      _ <- result match {
        case Right(response) =>
          IO.println(s"✅ Login successful!") >>
            IO.println(s"   Access Token: ${response.token.take(20)}...") >>
            IO.println(s"   Refresh Token: ${response.refreshToken.take(20)}...") >>
            IO.println(s"   User ID: ${response.userId}")
        case Left(error) =>
          IO.println(s"❌ Login failed: $error")
      }
    } yield result
  }

  def testGetProfile(token: String): IO[Unit] = {
    for {
      _ <- IO.println("\n👤 Testing Get Profile...")
      result <- TestClient.getProfile(token)
      _ <- result match {
        case Right(response) =>
          IO.println(s"✅ Profile retrieved:") >>
            IO.println(s"   User ID: ${response.id}") >>
            IO.println(s"   Email: ${response.email}")
        case Left(error) =>
          IO.println(s"❌ Get profile failed: $error")
      }
    } yield ()
  }

  def testGetMe(token: String): IO[Unit] = {
    for {
      _ <- IO.println("\n👤 Testing Get Me endpoint...")
      result <- TestClient.getMe(token)
      _ <- result match {
        case Right(response) =>
          IO.println(s"✅ Me endpoint response:") >>
            IO.println(s"   User ID: ${response.id}") >>
            IO.println(s"   Email: ${response.email}")
        case Left(error) =>
          IO.println(s"❌ Get me failed: $error")
      }
    } yield ()
  }

  def testProtectedHello(token: String): IO[Unit] = {
    for {
      _ <- IO.println("\n🔒 Testing Protected Hello Endpoint...")
      result <- TestClient.protectedHello("John", token)
      _ <- result match {
        case Right(response) => IO.println(s"✅ Protected hello response: $response")
        case Left(error) => IO.println(s"❌ Protected hello failed: $error")
      }
    } yield ()
  }

  def testAddFamily(token: String): IO[Unit] = {
    for {
      _ <- IO.println("\n👪 Testing Add Family Endpoint...")
      result <- TestClient.addFamily("Smith Family", "secret123", token)
      _ <- result match {
        case Right(response) => IO.println(s"✅ Add family response: $response")
        case Left(error) => IO.println(s"❌ Add family failed: $error")
      }
    } yield ()
  }

  def testRefreshToken(refreshToken: String): IO[Either[String, TokenResponse]] = {
    for {
      _ <- IO.println("\n🔄 Testing Token Refresh...")
      result <- TestClient.refreshToken(refreshToken)
      _ <- result match {
        case Right(response) =>
          IO.println(s"✅ Token refresh successful!") >>
            IO.println(s"   New Access Token: ${response.accessToken.take(20)}...") >>
            IO.println(s"   New Refresh Token: ${response.refreshToken.take(20)}...")
        case Left(error) =>
          IO.println(s"❌ Token refresh failed: $error")
      }
    } yield result
  }

  def testLogoutAll(token: String): IO[Unit] = {
    for {
      _ <- IO.println("\n🚪 Testing Logout From All Devices...")
      result <- TestClient.logoutAll(token)
      _ <- result match {
        case Right(response) => IO.println(s"✅ Logout all response: $response")
        case Left(error) => IO.println(s"❌ Logout all failed: $error")
      }
    } yield ()
  }

  def testInvalidToken(token: String): IO[Unit] = {
    for {
      _ <- IO.println("\n❌ Testing Invalid Token (should fail)...")
      result <- TestClient.protectedHello("John", token)
      _ <- result match {
        case Right(_) => IO.println("❌ Test failed - Should have gotten error but got success")
        case Left(error) => IO.println(s"✅ Correctly got error: $error")
      }
    } yield ()
  }

  def testRegistration2(): IO[Unit] = {
    for {
      _ <- IO.println("\n📝 Testing Second User Registration...")
      result <- TestClient.registerUser("jane@example.com", "password456", "Jane Doe")
      _ <- result match {
        case Right(response) => IO.println(s"✅ Registration successful: $response")
        case Left(error) => IO.println(s"❌ Registration failed: $error")
      }
    } yield ()
  }

  def testLogin2(): IO[Either[String, LoginResponse]] = {
    for {
      _ <- IO.println("\n🔑 Testing Second User Login...")
      result <- TestClient.login("jane@example.com", "password456")
      _ <- result match {
        case Right(response) =>
          IO.println(s"✅ Login successful for Jane!")
        case Left(error) =>
          IO.println(s"❌ Second user login failed: $error")
      }
    } yield result
  }

  def testLogout(refreshToken: String): IO[Unit] = {
    for {
      _ <- IO.println("\n🚪 Testing Simple Logout...")
      result <- TestClient.logout(refreshToken)
      _ <- result match {
        case Right(response) =>
          IO.println(s"✅ Logout response: $response")
        case Left(error) =>
          IO.println(s"❌ Logout failed: $error")
      }
      // Try to use the refresh token again (should fail)
      _ <- IO.println("\n🔄 Trying to use logged out refresh token (should fail)...")
      refreshResult <- TestClient.refreshToken(refreshToken)
      _ <- refreshResult match {
        case Right(_) =>
          IO.println("❌ Test failed - Should have gotten error but got success")
        case Left(error) =>
          IO.println(s"✅ Correctly got error: $error")
      }
    } yield ()
  }
}
