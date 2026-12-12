// Exact versions only; scripts/verify_dependency_checksums.sh checks the SHA-256 of every jar these resolve.
// The plugins, and the sources of the compiler bridge that sbt compiles for this meta-build, come from Maven Central
// alone: sbt's default resolvers put Ivy local (~/.ivy2/local) first.
externalResolvers := Seq(Resolver.DefaultMavenRepository)
scalaCompilerBridgeResolvers := Seq(Resolver.DefaultMavenRepository)
addSbtPlugin("org.scalameta" % "sbt-scalafmt" % "2.6.2")
addSbtPlugin("org.scoverage" % "sbt-scoverage" % "2.4.4")
addSbtPlugin("com.typesafe" % "sbt-mima-plugin" % "1.2.1")
addSbtPlugin("com.github.sbt" % "sbt-header" % "5.11.0")
// The release workflow's ci-release command: it signs with sbt-pgp, and the workflow then uploads with sbt's
// sonaRelease. It brings sbt-dynver, whose version from git build.sbt replaces with the one from rdg.properties.
addSbtPlugin("com.github.sbt" % "sbt-ci-release" % "1.12.1")

// sbt compiles the Scala 2.12 compiler bridge of this meta-build from a sources jar that it resolves on its own,
// outside every classpath. A hidden configuration resolves the same module, so that its jars are listed too.
lazy val RdgBridge = config("rdg-bridge").hide
ivyConfigurations += RdgBridge
libraryDependencies += scalaCompilerBridgeSource.value.withConfigurations(Some(RdgBridge.name)).classifier("sources")

// scripts/verify_dependency_checksums.sh: every jar of the meta-build, the plugins and sbt's own jars included.
lazy val rdgResolvedJars = taskKey[File]("Writes the path of every jar that the meta-build resolved.")
rdgResolvedJars := {
  val jars = update.value.allFiles ++ scalaInstance.value.allJars ++ (Compile / fullClasspath).value.files
  val listing = target.value / "rdg-resolved-jars.txt"
  IO.writeLines(listing, jars.filter(_.getName.endsWith(".jar")).map(_.getAbsolutePath).distinct.sorted)
  listing
}
