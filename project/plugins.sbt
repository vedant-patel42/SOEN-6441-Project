// Play Framework 3.x. Play 3 runs on Apache Pekko, which is what Delivery 2
// needs for actors, streams and WebSockets. Starting on Play 2.9 (Akka) would
// force a framework migration later.
addSbtPlugin("org.playframework" % "sbt-plugin" % "3.0.5")
