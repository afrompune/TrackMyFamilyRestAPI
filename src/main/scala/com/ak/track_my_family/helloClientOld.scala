package com.ak.track_my_family

import cats.effect.IO
import org.http4s.implicits.*
import org.http4s.client.dsl.io.*
import org.http4s.ember.client.EmberClientBuilder
import org.http4s.circe.CirceEntityCodec.*
import io.circe.generic.auto.*
import io.circe.syntax.*
import fs2.Stream
import org.http4s.Method.POST

// Decode the Hello response
def helloClient(name: String, secret: String): Stream[IO, Status] = {
  val req = POST(Family(name, secret).asJson, uri"http://localhost:9001/AddFamily")

  // EmberClientBuilder doesn't require an explicit ExecutionContext (global)
  // because it uses the one provided by IO's runtime
  Stream.resource(EmberClientBuilder.default[IO].build).flatMap { httpClient => {
    Stream.eval(httpClient.expect[Status](req))
  }
  }
}

