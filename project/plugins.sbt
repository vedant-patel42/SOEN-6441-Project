// Play Framework 3.x. Play 3 runs on Apache Pekko, which is what Delivery 2
// needs for actors, streams and WebSockets. Starting on Play 2.9 (Akka) would
// force a framework migration later.
addSbtPlugin("org.playframework" % "sbt-plugin" % "3.0.5")

// JaCoCo branch-coverage reporting. 5.6 requires 100% branch coverage of the
// classes we write, and 5.3 requires `sbt jacoco` to work.
addSbtPlugin("com.github.sbt" % "sbt-jacoco" % "3.4.0")

// Force a JaCoCo new enough to read Java 21 class files. Without this,
// `sbt jacoco` fails on the plugin's own classpath.
dependencyOverrides ++= Seq(
  "org.jacoco" % "org.jacoco.core"   % "0.8.12",
  "org.jacoco" % "org.jacoco.report" % "0.8.12",
  "org.jacoco" % "org.jacoco.agent"  % "0.8.12"
)