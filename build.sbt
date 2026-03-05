ThisBuild / version := "0.1.0-SNAPSHOT"
ThisBuild / scalaVersion := "3.8.1"

import sbtassembly.MergeStrategy

val Http4sVersion = "0.23.27" // Check for the latest version
val catsEffectVersion = "3.4.8" // Check for a compatible cats-effect version

libraryDependencies ++= Seq(
  "org.http4s" %% "http4s-ember-server" % Http4sVersion,
  "org.http4s" %% "http4s-dsl" % Http4sVersion,
  "org.http4s" %% "http4s-ember-client" % Http4sVersion,
  "org.http4s" %% "http4s-circe" % Http4sVersion,
  "org.typelevel" %% "cats-effect" % catsEffectVersion, // http4s uses Cats Effect for effect monads
  "io.circe" %% "circe-core" % "0.14.9",
  "io.circe" %% "circe-generic" % "0.14.9", // Optional for auto-derivation of JSON codecs
  //"io.circe" %% "circe-literal" % "0.14.9", // Optional for string interpolation to JSON model
  "io.circe" %% "circe-parser" % "0.14.9",
"com.github.jwt-scala" %% "jwt-core" % "9.4.5"
)

lazy val root = (project in file("."))
  .settings(
    name := "MyFamilyTracker",
    assembly / mainClass := Some("com.ak.track_my_family.Main"), // Replace with your actual Main class
    assembly / assemblyJarName := "MyFamilyTracker-fat.jar",

    assembly / assemblyMergeStrategy := {
      case PathList("META-INF", "maven", xs@_*) => MergeStrategy.discard
      case PathList("META-INF", xs@_*) =>
        xs match {
          case "MANIFEST.MF" :: Nil => MergeStrategy.discard
          case "services" :: _ => MergeStrategy.concat
          case _ => MergeStrategy.discard
        }
      case "module-info.class" => MergeStrategy.discard
      case x =>
        val oldStrategy = (assembly / assemblyMergeStrategy).value
        oldStrategy(x)
    }
  )
