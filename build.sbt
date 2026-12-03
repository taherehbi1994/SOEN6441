name := """MAWA"""
organization := "com.example"

version := "1.0-SNAPSHOT"

lazy val root = (project in file(".")).enablePlugins(PlayJava)
  //.enablePlugins(PlayNettyServer).disablePlugins(PlayPekkoHttpServer) // uncomment to use the Netty backend

crossScalaVersions := Seq("2.13.18", "3.3.8")

scalaVersion := crossScalaVersions.value.head

libraryDependencies += guice
libraryDependencies += ws
libraryDependencies += "org.jsoup" % "jsoup" % "1.17.2"

// Compile first, so the generated view and route classes exist
EclipseKeys.preTasks := Seq(Compile / compile, Test / compile)

// Plain Java project (no Scala IDE needed)
EclipseKeys.projectFlavor := EclipseProjectFlavor.Java

// Put the compiled template and route classes on the Eclipse classpath
EclipseKeys.createSrc := EclipseCreateSrc.ValueSet(
  EclipseCreateSrc.ManagedClasses,
  EclipseCreateSrc.ManagedResources
)
libraryDependencies += "org.mockito" % "mockito-core" % "5.11.0" % Test

jacocoExcludes := Seq("router*", "views*", "controllers.Reverse*", "controllers.javascript*","controllers.routes*")
// Javadoc: document only Java files and include private methods (section 5.4.4)
Compile / doc / sources := (Compile / unmanagedSources).value.filter(_.getName.endsWith(".java"))
Compile / doc / javacOptions ++= Seq("-private", "-author", "-Xdoclint:none", "-encoding", "UTF-8")
javacOptions ++= Seq("--release", "17")
libraryDependencies += "org.apache.pekko" %% "pekko-actor-testkit-typed" % "1.0.3" % Test

// Dev mode (sbt run) ignores this setting in application.conf, so set it here too.
PlayKeys.devSettings += "play.server.websocket.periodic-keep-alive-max-idle" -> "10 seconds"
