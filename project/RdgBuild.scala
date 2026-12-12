import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import java.util.Properties
import java.util.regex.Pattern

/** The facts in rdg.properties, and the check that the pinned development core is the one install_core.sh built. */
object RdgBuild {

  /** Reads rdg.properties at the root of the build. */
  def properties(root: File): Map[String, String] = {
    val file = new File(root, "rdg.properties")
    val loaded = new Properties()
    val input = Files.newInputStream(file.toPath)
    try loaded.load(input)
    finally input.close()
    val names = loaded.stringPropertyNames().toArray(Array.empty[String])
    names.map(name => name -> loaded.getProperty(name).trim).toMap
  }

  /**
   * The version of a release build, which the release workflow passes as the system property rdg.releaseVersion, or
   * None for every other build. It must be the version that developmentVersion prepares (0.1.0 on 0.1.0-SNAPSHOT), so
   * a release publishes the version that rdg.properties and the changelog name and no other.
   */
  def releaseVersion(facts: Map[String, String]): Option[String] =
    sys.props.get("rdg.releaseVersion").map(_.trim).filter(_.nonEmpty).map { version =>
      val development = facts.getOrElse("developmentVersion", "")
      if (!development.endsWith("-SNAPSHOT") || version != development.stripSuffix("-SNAPSHOT"))
        sys.error(
          s"rdg.releaseVersion $version is not the version that developmentVersion $development prepares " +
            "(rdg.properties, docs/release-runbook.md)."
        )
      version
    }

  /** The repository of this build's own that install_core.sh fills; the only place the development core comes from. */
  def localRepository(root: File): File = new File(root, ".rdg-local-repo")

  /**
   * Why the build cannot use the pinned core, or None when it can: a development core must be named after
   * coreRevision, as `<X.Y.Z>-dev.<the first 12 characters of coreRevision>` with X.Y.Z core's next release, and its
   * marker must name that commit and the jar's SHA-256, so a jar installed some other way fails here. A released core
   * comes from Maven Central and is not checked.
   */
  def coreProblem(root: File, facts: Map[String, String]): Option[String] = {
    val version = facts.getOrElse("coreVersion", "")
    val revision = facts.getOrElse("coreRevision", "")
    // String.matches is anchored at both ends; the revision part is matched literally.
    val developmentName = """[0-9]+\.[0-9]+\.[0-9]+-dev\.""" + Pattern.quote(revision.take(12))
    if (!version.contains("-dev.")) None
    else if (!version.matches(developmentName))
      Some(
        s"coreVersion $version must be <X.Y.Z>-dev.<the first 12 characters of coreRevision $revision>, with X.Y.Z " +
          "the next core release (rdg.properties)."
      )
    else {
      val directory = new File(localRepository(root), s"io/github/frikit/random-data-generator-core/$version")
      val jar = new File(directory, s"random-data-generator-core-$version.jar")
      val marker = new File(directory, "rdg-core-revision.txt")
      val installed = jar.isFile && marker.isFile && {
        val digest = MessageDigest
          .getInstance("SHA-256")
          .digest(Files.readAllBytes(jar.toPath))
          .map(byte => f"$byte%02x")
          .mkString
        new String(Files.readAllBytes(marker.toPath), "UTF-8").trim == s"$revision $digest"
      }
      if (installed) None
      else
        Some(
          s".rdg-local-repo has no random-data-generator-core $version built from coreRevision $revision " +
            "(rdg.properties). Run scripts/install_core.sh and retry."
        )
    }
  }
}
