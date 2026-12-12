// Versions, the pinned core and the documented facts live in rdg.properties, which the scripts read too.
val facts = RdgBuild.properties(file(".").getCanonicalFile)
val coreVersion = facts("coreVersion")
val apiBaselineVersion = facts("apiBaselineVersion")
val localRepository = RdgBuild.localRepository(file(".").getCanonicalFile)
// A release build: the release workflow passes -Drdg.releaseVersion=<version>, the version that developmentVersion
// prepares (docs/release-runbook.md). Every other build is developmentVersion and publishes into .rdg-local-repo/.
val releaseVersion = RdgBuild.releaseVersion(facts)

val scalaTestVersion = "3.2.20"
val munitVersion = "1.3.6"

ThisBuild / organization := "io.github.frikit"
// sbt-dynver, which sbt-ci-release brings, derives version and isSnapshot from git; this build takes both from here.
ThisBuild / version := releaseVersion.getOrElse(facts("developmentVersion"))
ThisBuild / isSnapshot := (ThisBuild / version).value.endsWith("-SNAPSHOT")
ThisBuild / scalaVersion := "3.3.9"
ThisBuild / organizationName := "random-data-generator contributors"
ThisBuild / startYear := Some(2026)
ThisBuild / licenses := Seq("MIT License" -> url("https://opensource.org/license/mit/"))
ThisBuild / homepage := Some(url("https://github.com/frikit/random-data-generator-scala"))
ThisBuild / scmInfo := Some(
  ScmInfo(
    url("https://github.com/frikit/random-data-generator-scala"),
    "scm:git:https://github.com/frikit/random-data-generator-scala.git",
    "scm:git:ssh://git@github.com/frikit/random-data-generator-scala.git"
  )
)
ThisBuild / developers := List(
  Developer("frikit", "Victor Osipov", "ofrikit94@gmail.com", url("https://github.com/frikit"))
)

// Maven Central, and the development core from the repository's own .rdg-local-repo/ (scripts/install_core.sh).
// Neither Maven local nor Ivy local: either can hold entries that shadow Maven Central.
ThisBuild / externalResolvers := Seq(
  Resolver.DefaultMavenRepository,
  "rdg-local-repo" at localRepository.toURI.toString
)
// The compiler bridge too: sbt sets scalaCompilerBridgeResolvers in every project, with Ivy local in its default
// chain, so each project sets it (bridgeSettings); a ThisBuild value would be shadowed.
lazy val bridgeSettings = Seq(scalaCompilerBridgeResolvers := Seq(Resolver.DefaultMavenRepository))

// The modules are published into .rdg-local-repo/, for the consumer examples (scripts/verify_examples_local.sh). A
// release build publishes into sbt's local staging directory (target/sona-staging), from which sonaRelease uploads
// the bundle to the Central Portal; sbt-ci-release keeps a publishTo that the build sets.
ThisBuild / publishTo := {
  if (releaseVersion.isDefined) localStaging.value
  else Some(MavenCache("rdg-local-publish", localRepository))
}
ThisBuild / publishConfiguration := publishConfiguration.value.withOverwrite(true)
ThisBuild / versionScheme := Some("early-semver")
// The POMs name no repository: users resolve these modules and core from Maven Central.
ThisBuild / pomIncludeRepository := { _ => false }

// Refuses to load the build with a core that scripts/install_core.sh did not build from coreRevision. The sbt shell
// lets a developer ignore a failed load, so each module's update checks the core again (moduleSettings).
Global / onLoad := {
  val previous = (Global / onLoad).value
  previous.andThen { state =>
    RdgBuild.coreProblem(file(".").getCanonicalFile, facts) match {
      case Some(problem) =>
        state.log.error(problem)
        state.fail
      case None => state
    }
  }
}

val header = HeaderLicense.Custom(
  """|Copyright (c) 2026 random-data-generator contributors
     |
     |Licensed under the MIT License. See LICENSE in the project root for license information.
     |""".stripMargin
)

lazy val moduleSettings = bridgeSettings ++ Seq(
  update := {
    RdgBuild.coreProblem((ThisBuild / baseDirectory).value, facts).foreach(problem => sys.error(problem))
    update.value
  },
  // The modules run on Java 17: the compiler links against the Java 17 API, whatever JDK runs it.
  scalacOptions ++= Seq("-release", facts("javaMinimumVersion"), "-deprecation", "-feature", "-unchecked", "-Werror"),
  javacOptions ++= Seq("--release", facts("javaMinimumVersion")),
  // Scaladoc cannot resolve some links in the ScalaTest documentation that RdgSuite inherits.
  Compile / doc / scalacOptions += "-no-link-warnings",
  headerLicense := Some(header),
  headerMappings := headerMappings.value + (HeaderFileType.scala -> HeaderCommentStyle.cStyleBlockComment),
  // No baseline before the first release; then every module is checked against apiBaselineVersion. MiMa reads only
  // the baseline's own jar, so it is resolved without its dependencies: a baseline that depends on an older core
  // downloads no jar that dependency-checksums.txt does not list.
  mimaPreviousArtifacts := {
    if (apiBaselineVersion.isEmpty) Set.empty
    else Set((organization.value %% moduleName.value % apiBaselineVersion).intransitive())
  },
  mimaFailOnNoPrevious := apiBaselineVersion.nonEmpty,
  // MiMa's report, compared with the accepted-breaks file of the development line (project/AcceptedBreaks.scala): it
  // fails on a break that the file does not list, on a listed one that no longer occurs, and on a file that the line
  // may not have. mimaFindBinaryIssues runs MiMa as mimaReportBinaryIssues would, and the same filters apply.
  mimaReportBinaryIssues := {
    val log = streams.value.log
    val issues = mimaFindBinaryIssues.value
    val found = AcceptedBreaks.reportedBreaks(
      issues,
      mimaBinaryIssueFilters.value,
      mimaReportSignatureProblems.value,
      mimaBackwardIssueFilters.value,
      mimaForwardIssueFilters.value
    )
    val verdict = AcceptedBreaks.verdict(
      (ThisBuild / baseDirectory).value,
      baseDirectory.value / "api",
      facts("developmentVersion"),
      name.value,
      issues.keys.map(_.revision).toSeq.distinct.sorted,
      found
    )
    verdict.passed.foreach(line => log.info(line))
    verdict.failure.foreach { lines =>
      if (mimaFailOnProblem.value) {
        lines.foreach(line => log.error(line))
        throw new MessageOnlyException(s"${name.value}: the public API check failed; see the lines above.")
      } else lines.foreach(line => log.warn(line))
    }
  },
  // Statement and branch floors per module (scoverage measures statements, its counterpart of lines), set from the
  // first measurement rounded down to two decimals. Raise them with tests; never lower them.
  coverageFailOnMinimum := true,
  Test / testOptions += Tests.Argument(TestFrameworks.MUnit, "-b"),
  Compile / packageBin / packageOptions +=
    Package.ManifestAttributes("Automatic-Module-Name" ->
      s"io.github.frikit.rdg.${name.value.stripPrefix("random-data-generator-")}")
)

// scripts/verify_dependency_checksums.sh: every jar that any project resolved for any configuration, the Scala
// compiler and its bridge, and the released jars that the public API check compares with (apiBaselineVersion).
lazy val rdgResolvedJars = taskKey[File]("Writes the path of every jar that the build resolved.")
lazy val everyProject = ScopeFilter(inAnyProject)

// sbt-scalafmt downloads scalafmt-core at run time, outside every classpath. The root project resolves the version
// that .scalafmt.conf names in a configuration of its own, so that its jars are listed and verified too.
lazy val RdgScalafmt = config("rdg-scalafmt").hide
val scalafmtVersion = IO
  .readLines(file(".scalafmt.conf"))
  .collectFirst { case line if line.startsWith("version") => line.split("=")(1).trim }
  .getOrElse(sys.error(".scalafmt.conf names no version"))

lazy val root = (project in file("."))
  .aggregate(scalaApi, scalatest, munit)
  .configs(RdgScalafmt)
  .settings(bridgeSettings)
  .settings(
    libraryDependencies += "org.scalameta" % "scalafmt-core_2.12" % scalafmtVersion % RdgScalafmt,
    // sbt-scalafmt loads the Scala 2.12 build of scalafmt-core, sbt's own Scala; its scala-library is the one it names.
    scalaModuleInfo := scalaModuleInfo.value.map(_.withOverrideScalaVersion(false)),
    rdgResolvedJars := {
      val jars = update.all(everyProject).value.flatMap(_.allFiles) ++
        scalaInstance.all(everyProject).value.flatMap(_.allJars) ++
        scalaCompilerBridgeBinaryJar.all(everyProject).value.flatten ++
        mimaPreviousClassfiles.all(everyProject).value.flatMap(_.values)
      val listing = target.value / "rdg-resolved-jars.txt"
      IO.writeLines(listing, jars.filter(_.getName.endsWith(".jar")).map(_.getAbsolutePath).distinct.sorted)
      listing
    },
    name := "random-data-generator-scala-build",
    headerLicense := Some(header),
    publish / skip := true,
    mimaPreviousArtifacts := Set.empty,
    mimaFailOnNoPrevious := false
  )

lazy val scalaApi = Project("scala", file("scala"))
  .settings(moduleSettings)
  .settings(
    name := "random-data-generator-scala",
    description := "Scala 3 API of random-data-generator: rdg[A], sessions and case class generation.",
    libraryDependencies ++= Seq(
      "io.github.frikit" % "random-data-generator-core" % coreVersion,
      "org.scalameta" %% "munit" % munitVersion % Test
    ),
    coverageMinimumStmtTotal := 100.00,
    coverageMinimumBranchTotal := 100.00
  )

lazy val scalatest = (project in file("scalatest"))
  .dependsOn(scalaApi)
  .settings(moduleSettings)
  .settings(
    name := "random-data-generator-scalatest",
    description := "ScalaTest integration of random-data-generator: a seed per test, reported on failure.",
    libraryDependencies ++= Seq(
      "org.scalatest" %% "scalatest-core" % scalaTestVersion,
      "org.scalatest" %% "scalatest" % scalaTestVersion % Test
    ),
    coverageMinimumStmtTotal := 96.66,
    coverageMinimumBranchTotal := 100.00
  )

lazy val munit = (project in file("munit"))
  .dependsOn(scalaApi)
  .settings(moduleSettings)
  .settings(
    name := "random-data-generator-munit",
    description := "MUnit integration of random-data-generator: a seed per test, reported on failure.",
    libraryDependencies += "org.scalameta" %% "munit" % munitVersion,
    // The fixture suites fail on purpose; RdgSuiteTest runs them.
    Test / testOptions += Tests.Filter(suite => !suite.endsWith("Fixture")),
    coverageMinimumStmtTotal := 96.77,
    coverageMinimumBranchTotal := 100.00
  )
