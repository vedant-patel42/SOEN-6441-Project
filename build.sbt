name := """mawa"""
organization := "ca.concordia.soen6441"
version := "1.0-SNAPSHOT"

lazy val root = (project in file("."))
  .enablePlugins(PlayJava)
  .settings(
    scalaVersion := "2.13.14",
    libraryDependencies ++= Seq(guice,javaWs,      // JUnit 4 plus the sbt test interface that discovers and runs it.
      "com.github.sbt" % "junit-interface" % "0.13.3" % Test,

      // Mockito: required by 5.6 for any class that would otherwise call the
      // live Mastodon API. The readability classes need no mocks - they are
      // pure functions - but MastodonClient and the controller will.
      "org.mockito" % "mockito-core" % "5.11.0" % Test
    ),

    // sbt-jacoco 3.4.0 bundles a JaCoCo too old to read Java 21 class files
    // (major version 65), which makes `sbt jacoco` fail. Forcing 0.8.12 fixes
    // it. Credit: Om Patel found this on the statistical-analysis branch.
    dependencyOverrides ++= Seq(
      "org.jacoco" % "org.jacoco.core"   % "0.8.12",
      "org.jacoco" % "org.jacoco.report" % "0.8.12",
      "org.jacoco" % "org.jacoco.agent"  % "0.8.12"
    ),

    // Play generates these: the compiled templates, the router and the reverse
    // routers. They are not classes we wrote, and 5.6 scopes the 100% branch
    // coverage requirement to "the classes and methods you wrote". Without
    // these exclusions the report measures thousands of generated branches and
    // the target becomes unreachable.
    jacocoExcludes := Seq(
      "views.*",
      "router.*",
      "controllers.javascript.*",
      "controllers.ref.*",
      "controllers.Reverse*",
      "controllers.Assets*",
      "*.Routes*",
      "*.routes*",
      "Module"
    ),
    javacOptions ++= Seq("-Xlint:deprecation", "-Xlint:unchecked"),

    // The project (5.4) requires Javadoc for private members too.
    Compile / doc / javacOptions ++= Seq("-private", "-author", "-Xdoclint:none")
  )