package com.ak.track_my_family

import cats.effect.{IO, IOApp}

object TestOld extends IOApp.Simple {

  def run: IO[Unit] = {
    helloClient("A", "B")
      .evalMap { response =>
        IO.println(s"The server said: ${response}")
      }
      .compile
      .drain // Runs the stream until it finishes
  }
}