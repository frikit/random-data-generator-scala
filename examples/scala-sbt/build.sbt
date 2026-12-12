// A consumer of random-data-generator-scala and random-data-generator-scalatest, with core, run by
// scripts/verify_examples_local.sh against the modules published into the repository's .rdg-local-repo/.
ThisBuild / scalaVersion := "3.3.9"
ThisBuild / organization := "io.github.frikit.rdg.examples"

// The versions under test: -Drdg.version / RDG_VERSION and -Drdg.core.version / RDG_CORE_VERSION.
val rdgVersion = sys.props.getOrElse("rdg.version", sys.env.getOrElse("RDG_VERSION", "0.2.0-SNAPSHOT"))
val rdgCoreVersion =
  sys.props.getOrElse("rdg.core.version", sys.env.getOrElse("RDG_CORE_VERSION", "0.2.0"))

// The modules, and a development build of core, come from the repository's own Maven repository, everything else,
// a core release included, from Maven Central; neither Maven local nor Ivy local takes part. -Drdg.local.repo /
// RDG_LOCAL_REPO names another directory.
val localRepository = sys.props
  .get("rdg.local.repo")
  .orElse(sys.env.get("RDG_LOCAL_REPO"))
  .map(file)
  .getOrElse(file("../../.rdg-local-repo"))
  .getCanonicalFile

externalResolvers := Seq(Resolver.DefaultMavenRepository, "rdg-local-repo" at localRepository.toURI.toString)

libraryDependencies ++= Seq(
  "io.github.frikit" % "random-data-generator-core" % rdgCoreVersion,
  "io.github.frikit" %% "random-data-generator-scala" % rdgVersion,
  "io.github.frikit" %% "random-data-generator-scalatest" % rdgVersion % Test,
  "org.scalatest" %% "scalatest" % "3.2.20" % Test
)
