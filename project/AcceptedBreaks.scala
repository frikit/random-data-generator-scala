import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files

import scala.collection.JavaConverters._
import scala.util.Try

import com.typesafe.tools.mima.core.{
  IncompatibleClassSignatureProblem, IncompatibleSignatureProblem, Problem, ProblemFilters
}

/**
 * The accepted breaks of the public API check (docs/release-runbook.md, Accepted breaks). While developmentVersion in
 * rdg.properties is a major N.0.0-SNAPSHOT, <module>/api/accepted-breaks-N.0.txt lists the breaks of the apiBaselineVersion
 * API that the major release intends, and before 1.0.0, while it is a 0.N.0-SNAPSHOT, <module>/api/accepted-breaks-0.N.txt
 * lists those of the 0.N release (N >= 1 in both). Each line names one break exactly as the check prints it: the
 * description that MiMa gives the problem. Blank lines and lines that start with '#' are ignored.
 *
 * The check fails on a break that the file does not list, on a listed break that no longer occurs, on a break listed
 * twice, on any accepted-breaks file while the line is neither (a 0.N.M patch line, an N.M.0 minor line from 1.0.0,
 * 0.0.0), and on the file of another line. The line is developmentVersion, not the build version, so the release
 * build of N.0.0 or 0.N.0 still accepts the breaks that its line lists.
 */
object AcceptedBreaks {

  private val LinePattern = """(?:([1-9]\d*)\.0|0\.([1-9]\d*))\.0-SNAPSHOT""".r

  /** The line whose breaks an accepted-breaks file lists: N.0 for N.0.0-SNAPSHOT, 0.N for 0.N.0-SNAPSHOT, else None. */
  def line(developmentVersion: String): Option[String] = developmentVersion match {
    case LinePattern(major, null) => Some(s"$major.0")
    case LinePattern(null, minor) => Some(s"0.$minor")
    case _ => None
  }

  /**
   * The breaks that MiMa's own report would list, one per problem as MiMa describes it: the problems of
   * mimaFindBinaryIssues that pass mimaBinaryIssueFilters, the exclusion of signature problems unless
   * mimaReportSignatureProblems is set, and the filters of mimaBackwardIssueFilters or mimaForwardIssueFilters for the
   * baseline's version, as sbt-mima-plugin's mimaReportBinaryIssues applies them.
   */
  def reportedBreaks(
      issues: Map[sbt.ModuleID, (List[Problem], List[Problem])],
      binaryIssueFilters: Seq[Problem => Boolean],
      reportSignatureProblems: Boolean,
      backwardFilters: Map[String, Seq[Problem => Boolean]],
      forwardFilters: Map[String, Seq[Problem => Boolean]]
  ): Seq[String] = {
    val signatureFilters =
      if (reportSignatureProblems) Nil
      else
        Seq(
          ProblemFilters.exclude[IncompatibleSignatureProblem]("*"),
          ProblemFilters.exclude[IncompatibleClassSignatureProblem]("*")
        )
    val filters = binaryIssueFilters ++ signatureFilters
    issues.toSeq.sortBy(_._1.toString).flatMap { case (module, (backward, forward)) =>
      backward.filter(isReported(module.revision, filters, backwardFilters)).map(_.description("current")) ++
        forward.filter(isReported(module.revision, filters, forwardFilters)).map(_.description("other"))
    }
  }

  // sbt-mima-plugin 1.2.1 decides with com.typesafe.tools.mima.core.ProblemReporting.isReported, which is private to
  // MiMa; this is the same rule: the filters for the baseline's version or a later one, and the unversioned filters.
  private def isReported(
      version: String,
      filters: Seq[Problem => Boolean],
      versionedFilters: Map[String, Seq[Problem => Boolean]]
  )(problem: Problem): Boolean = {
    val versionMatchingFilters = versionedFilters.collect {
      case (filterVersion, versionFilters) if versionOrdering.gteq(filterVersion, version) => versionFilters
    }.flatten
    (versionMatchingFilters.iterator ++ filters).forall(filter => filter(problem))
  }

  private val versionOrdering: Ordering[String] = {
    val VersionRegex = """(\d+)\.?(\d+)?\.?(.*)?""".r
    def long(versionPart: String) =
      Try(versionPart.replace("x", Long.MaxValue.toString).filter(_.isDigit).toLong).getOrElse(0L)
    Ordering[(Long, Long, Long)].on[String] {
      case VersionRegex(x, y, z) => (long(x), long(y), long(z))
      case bad => throw new IllegalArgumentException(bad)
    }
  }

  /** The outcome of the check of one module: the failure, if any, and otherwise the line that the check logs. */
  final case class Verdict(failure: Option[Seq[String]], passed: Option[String])

  /**
   * Compares the breaks that MiMa reports for a module with its accepted-breaks file.
   *
   * @param root the root of the build, against which the file paths in messages are relative
   * @param apiDirectory the module's api directory, which holds its accepted-breaks files
   * @param developmentVersion developmentVersion in rdg.properties
   * @param projectName the module's name, such as random-data-generator-scala
   * @param baselines the versions MiMa compared the module with; empty before the first release
   * @param found the breaks that MiMa reports, as reportedBreaks gives them
   */
  def verdict(
      root: File,
      apiDirectory: File,
      developmentVersion: String,
      projectName: String,
      baselines: Seq[String],
      found: Seq[String]
  ): Verdict = {
    def plural(count: Int, noun: String) = s"$count $noun${if (count == 1) "" else "s"}"
    def relative(file: File) = root.toPath.relativize(file.toPath).toString.replace(File.separatorChar, '/')

    val lineName = line(developmentVersion)
    val baselineText =
      if (baselines.isEmpty) "the public API of the last release" else s"the ${baselines.mkString(", ")} public API"
    val files = Option(apiDirectory.listFiles()).toSeq.flatten
      .filter(file => file.isFile && file.getName.startsWith("accepted-breaks-") && file.getName.endsWith(".txt"))
      .sortBy(_.getName)
    val expected = lineName.map(name => new File(apiDirectory, s"accepted-breaks-$name.txt"))
    val path = expected.map(relative)
    val sections = Seq.newBuilder[Seq[String]]

    files.filterNot(file => expected.exists(_.getName == file.getName)).foreach { file =>
      sections += Seq(expected match {
        case None =>
          s"${relative(file)} exists, but the development line $developmentVersion is neither a major N.0.0-SNAPSHOT " +
            s"nor a 0.N.0-SNAPSHOT: only a major release, or before 1.0.0 a 0.N minor release, may break $baselineText. " +
            "Delete the file (docs/release-runbook.md, Accepted breaks)."
        case Some(expectedFile) =>
          s"${relative(file)} does not belong to the development line $developmentVersion, whose accepted breaks are " +
            s"in ${relative(expectedFile)}. Delete it."
      })
    }

    val entries = expected.filter(_.isFile).toSeq.flatMap(entriesOf)
    val listed = entries.distinct
    val duplicates = entries.diff(listed).distinct
    if (duplicates.nonEmpty)
      sections += s"${path.get} lists ${plural(duplicates.size, "break")} more than once; keep one line each:" +:
        duplicates.map("  " + _)

    val breaks = found.map(_.trim).distinct
    val unlisted = breaks.filterNot(listed.contains)
    if (unlisted.nonEmpty)
      sections +=
        (s"$projectName breaks $baselineText (${plural(unlisted.size, "incompatible change")}" +
          path.fold("")(p => s" not listed in $p") + "):") +:
          (unlisted.map("  " + _) ++ Seq(
            s"To fix it, keep each declaration of $baselineText as it was: retire one by deprecating it and naming its " +
              "replacement (only a major release, or before 1.0.0 a 0.N minor release, removes it; " +
              "docs/development/determinism-and-compatibility.md, Removing or changing API)."
          ) ++ lineName.toSeq.map(name =>
            s"If the $name plan names this break, add each line above to ${path.get}, under a comment that gives the " +
              "reason (docs/release-runbook.md, Accepted breaks)."
          ))

    val stale = listed.filterNot(breaks.contains)
    if (stale.nonEmpty)
      sections += (
        if (baselines.isEmpty)
          s"${path.get} lists ${plural(stale.size, "break")}, but apiBaselineVersion is empty, so there is no " +
            "released API to break; delete each line below, with its comment:"
        else
          s"${path.get} lists ${plural(stale.size, "break")} that $projectName no longer makes; delete each line " +
            "below, with its comment:"
      ) +: stale.map("  " + _)

    val failure = sections.result()
    if (failure.nonEmpty) Verdict(Some(failure.flatten), None)
    else if (baselines.isEmpty) Verdict(None, None)
    else {
      val accepted = breaks.count(listed.contains)
      val suffix = if (accepted == 0) "" else s" (${plural(accepted, "accepted break")} in ${path.get})"
      Verdict(None, Some(s"$projectName: compatible with $baselineText$suffix."))
    }
  }

  /**
   * The entries of an accepted-breaks file: its lines without the [error] or [warn] tag that sbt prints before each
   * line of a failure, trimmed, neither blank nor comments. So the lines of a failure can be pasted as they are.
   */
  private def entriesOf(file: File): Seq[String] =
    Files
      .readAllLines(file.toPath, StandardCharsets.UTF_8)
      .asScala
      .toList
      .map(_.trim.replaceFirst("""^\[(?:error|warn)\]""", "").trim)
      .filter(entry => entry.nonEmpty && !entry.startsWith("#"))
}
