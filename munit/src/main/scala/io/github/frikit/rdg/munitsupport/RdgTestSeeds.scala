/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */

package io.github.frikit.rdg.munitsupport

import java.util.Random
import scala.jdk.CollectionConverters.*

/**
 * The seed contract of [[RdgSuite]], the JUnit extension's: a replay setting is the seed the test uses; else the
 * suite's pin; else a seed drawn at random for the test, reported on failure with the commands that replay it.
 *
 * The ScalaTest module has the same object in its own package, and the two are kept the same. Each module has its
 * own, so that neither calls a declaration of the Scala module that is not public API: the modules are versioned
 * apart, and nothing checks such a declaration for compatibility.
 */
private[munitsupport] object RdgTestSeeds {

  /** A test's seed: whether it was set (a replay setting or the suite's pin), and where it came from. */
  final case class Seed(value: Long, pinned: Boolean, source: String)

  /** Shared by the JVM, as the JUnit extension's unpinned seeds are. */
  private val unpinned = new Random()

  /**
   * The seed of one test. `settings` are the replay setting's sources in precedence order, each a label and the value
   * found there; the first value found wins. An invalid value fails, naming its source.
   */
  def resolve(settings: List[(String, Option[String])], pin: Option[Long]): Seed =
    settings.collectFirst { case (label, Some(text)) => (label, text) } match {
      case Some((label, text)) =>
        text.trim.toLongOption match {
          case Some(value) => Seed(value, pinned = true, label)
          case None =>
            throw new IllegalArgumentException(
              s"random-data-generator: $label is '$text', which is not a numeric seed (a Long, such as 42)."
            )
        }
      case None =>
        pin match {
          case Some(value) => Seed(value, pinned = true, "rdgSeed")
          case None => Seed(unpinned.nextLong(), pinned = false, "random")
        }
    }

  /**
   * The failure report of a test: its seed, how to pin it in source, and one replay command per build tool, each a
   * label and the command. The first line starts with `random-data-generator: test '<test>' of <suite> failed with
   * seed <seed>` however the seed was set: that text is promised to tools that read the report.
   */
  def failureReport(suite: String, test: String, seed: Seed, replays: List[(String, String)]): String = {
    val headline =
      if (!seed.pinned)
        s"random-data-generator: test '$test' of $suite failed with seed ${seed.value}. " +
          s"Override rdgSeed with Some(${seed.value}L) in the suite to pin it in source."
      else if (seed.source == "rdgSeed")
        s"random-data-generator: test '$test' of $suite failed with seed ${seed.value}, pinned by rdgSeed."
      else s"random-data-generator: test '$test' of $suite failed with seed ${seed.value}, set by ${seed.source}."
    (headline :: replays.map { case (tool, command) => s"Replay with $tool: $command" }).mkString(System.lineSeparator)
  }

  /**
   * `text` in double quotes for a command line, or None when it holds a character that the quotes of sbt or a shell
   * do not keep; the replay command then selects the whole suite.
   */
  def quoted(text: String): Option[String] =
    Option.when(text.nonEmpty && !text.exists(character => "\"'\\$`\n\r".contains(character)))("\"" + text + "\"")

  /**
   * The Mill test module that runs this JVM, such as `app.test`, or `<module>.test` when it is not known. Mill sets
   * `MILL_WORKSPACE_ROOT` and runs a test task in `out/<module path>/<task>.dest/sandbox` under it; a module path of
   * other segments, such as a cross module's, is not named.
   */
  def millTestModule(environment: String => Option[String], workingDirectory: String): String = {
    val named = environment("MILL_WORKSPACE_ROOT").flatMap { root =>
      val out = java.nio.file.Paths.get(root, "out").normalize
      val directory = java.nio.file.Paths.get(workingDirectory).normalize
      Option.when(directory.startsWith(out)) {
        out.relativize(directory).iterator.asScala.map(_.toString).toList.takeWhile(!_.endsWith(".dest"))
      }
    }
    named
      .filter(segments => segments.nonEmpty && segments.forall(_.matches("[A-Za-z_][A-Za-z0-9_]*")))
      .map(_.mkString("."))
      .getOrElse("<module>.test")
  }
}
