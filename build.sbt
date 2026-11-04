name := """mawa"""
organization := "ca.concordia.soen6441"
version := "1.0-SNAPSHOT"

lazy val root = (project in file("."))
  .enablePlugins(PlayJava)
  .settings(
    scalaVersion := "2.13.14",
    libraryDependencies ++= Seq(guice),
    javacOptions ++= Seq("-Xlint:deprecation", "-Xlint:unchecked"),

    // The assignment (5.4) requires Javadoc for private members too.
    Compile / doc / javacOptions ++= Seq("-private", "-author", "-Xdoclint:none")
  )