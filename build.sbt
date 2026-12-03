name := """mawa"""
organization := "ca.concordia.soen6441"
version := "1.0-SNAPSHOT"

// Delivery 2 runs on Apache Pekko. Play 3.0.5 bundles Pekko 1.0.3, and the
// testkit MUST be that exact version: a mismatch is a binary
// incompatibility whose errors look like our own code is at fault.
val pekkoVersion = "1.0.3"

lazy val root = (project in file("."))
  .enablePlugins(PlayJava)
  .settings(
    scalaVersion := "2.13.14",

    // Delivery 2: WebSocket keep-alive for development runs.
    //
    // Pekko HTTP closes a connection that passes no bytes for 75 seconds,
    // which kills a live feed watching a quiet hashtag. The fix is a periodic
    // Ping frame, configured in conf/application.conf - but "sbt run" starts
    // the HTTP server before the application classpath exists, so Play never
    // reads server settings from application.conf in development. devSettings
    // is the documented way to reach the development server, and every entry
    // here is passed to it as a system property.
    //
    // The same value therefore appears twice on purpose: here for "sbt run",
    // and in application.conf for a packaged run. Change both together.
    PlayKeys.devSettings += "play.server.websocket.periodic-keep-alive-max-idle" -> "30 seconds",

    libraryDependencies ++= Seq(
      // Guice: Play's dependency-injection container.
      guice,

      // javaWs: Play's non-blocking HTTP client, used to call Mastodon.
      javaWs,

      // Mockito: required by 5.6 for any class that would otherwise call the
      // live Mastodon API. JUnit itself comes from Play's own test
      // dependencies, which the PlayJava plugin adds automatically.
      "org.mockito" % "mockito-core" % "5.11.0" % Test,

      // Delivery 2: the Pekko Typed actor API. Play already puts this on
      // the classpath, but naming it makes the dependency explicit.
      "org.apache.pekko" %% "pekko-actor-typed" % pekkoVersion,

      // Pekko Streams interop for typed actors. This is what provides
      // ActorSource, the bridge that lets a typed actor push into the
      // Pekko Stream that Play uses for a WebSocket.
      "org.apache.pekko" %% "pekko-stream-typed" % pekkoVersion,

      // The Java Pekko Testkit, required by D2 for actor and ActorSystem
      // tests. Test scope only.
      "org.apache.pekko" %% "pekko-actor-testkit-typed" % pekkoVersion % Test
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
    // coverage requirement to "the classes and methods you wrote".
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

    // The assignment (5.4) requires Javadoc for private members too.
    Compile / doc / javacOptions ++= Seq("-private", "-author", "-Xdoclint:none")
  )

addCommandAlias("javadoc", "doc")