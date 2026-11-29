/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */

package io.github.frikit.rdg.munitsupport

import io.github.frikit.rdg.scaladsl.{Rdg, RdgTestSeeds}

import scala.concurrent.Future
import scala.util.DynamicVariable
import scala.util.control.NonFatal

/**
 * Gives each test of an MUnit `FunSuite` its own seeded [[io.github.frikit.rdg.scaladsl.Rdg]] session, which is the
 * given `Rdg` of every `rdg[A]` in the suite, and reports the seed of a failing test with the commands that replay
 * it. It mixes into any suite derived from `munit.FunSuite`.
 *
 * {{{
 * class CheckoutSuite extends munit.FunSuite with RdgSuite {
 *   test("accepts a customer") {
 *     val customer = rdg[Customer]
 *     ...
 *   }
 * }
 * }}}
 *
 * A test's seed is, in this order:
 *
 *   1. the replay setting: the system property `rdg.munit.seed` (MUnit sets `-Drdg.munit.seed=<seed>` after `--` in
 *      sbt or Mill as one), then the environment variable `RDG_MUNIT_SEED`;
 *   1. else [[rdgSeed]], the suite's pin;
 *   1. else a seed drawn at random for the test.
 *
 * When a test fails, `System.err` gets its seed and replay commands for sbt and Mill. The session exists while the
 * test body runs on the test's thread: a test that returns a `Future` sees it only in its synchronous part, though
 * a failed `Future` is reported. The setup of a `FunFixture` runs in the test body and sees it; in the suite body,
 * `beforeAll`, `afterAll`, `beforeEach` and `afterEach`, which MUnit runs around the body, [[rdgSession]] fails.
 */
trait RdgSuite extends munit.FunSuite {

  /** The suite's pin, the counterpart of the JUnit extension's `@RdgSeed`: every test uses it unless a replay setting is set. */
  protected def rdgSeed: Option[Long] = None

  private val rdgCurrent = new DynamicVariable[Option[Rdg]](None)

  /** The running test's session; fails outside a test. */
  protected final def rdgSession: Rdg = rdgCurrent.value.getOrElse(
    throw new IllegalStateException(
      s"random-data-generator: the RdgSuite session of ${getClass.getName} exists only while a test runs, not in " +
        "the suite body, beforeAll, beforeEach, afterEach or afterAll. There, use a session of your own, such as " +
        "Rdg.seeded(42L)."
    )
  )

  /**
   * The given `Rdg` of the suite. It is inline, so each use reads the running test's session; a plain `given` would
   * be evaluated once and keep the first test's session.
   */
  protected inline given rdgGivenSession: Rdg = rdgSession

  /** Where the failure report goes; a seam for this module's own tests. */
  private[munitsupport] def rdgReport(report: String): Unit = System.err.println(report)

  private[munitsupport] def rdgSystemProperty(name: String): Option[String] = sys.props.get(name)

  private[munitsupport] def rdgEnvironment(name: String): Option[String] = sys.env.get(name)

  override def munitTestTransforms: List[TestTransform] =
    super.munitTestTransforms :+ new TestTransform("random-data-generator seed", seeded)

  private def seeded(test: Test): Test = test.withBody { () =>
    val seed = RdgTestSeeds.resolve(
      List(
        s"system property ${RdgSuite.SeedSetting}" -> rdgSystemProperty(RdgSuite.SeedSetting),
        s"environment variable ${RdgSuite.SeedVariable}" -> rdgEnvironment(RdgSuite.SeedVariable)
      ),
      rdgSeed
    )
    val result: Future[Any] =
      try rdgCurrent.withValue(Some(Rdg.seeded(seed.value)))(test.body())
      catch {
        case NonFatal(thrown) =>
          reportFailure(thrown, test.name, seed)
          throw thrown
      }
    result.transform { attempt =>
      attempt.failed.foreach(reportFailure(_, test.name, seed))
      attempt
    }(munitExecutionContext)
  }

  /** Reports a failure; a test that an assumption skips has not failed. */
  private def reportFailure(failure: Throwable, test: String, seed: RdgTestSeeds.Seed): Unit = failure match {
    case _: org.junit.internal.AssumptionViolatedException => ()
    case _ => rdgReport(report(test, seed))
  }

  private def report(test: String, seed: RdgTestSeeds.Seed): String = {
    val suite = getClass.getName
    // MUnit selects a test by a glob over <suite>.<test>; testOnly has already selected the suite.
    val arguments = RdgTestSeeds.quoted(s"*.$test").map(name => s"$name ").getOrElse("") +
      s"-D${RdgSuite.SeedSetting}=${seed.value}"
    val millModule = RdgTestSeeds.millTestModule(rdgEnvironment, rdgSystemProperty("user.dir").getOrElse(""))
    RdgTestSeeds.failureReport(
      suite,
      test,
      seed,
      List(
        "sbt" -> s"sbt 'testOnly $suite -- $arguments'",
        "Mill" -> s"mill $millModule.testOnly '$suite' -- $arguments"
      )
    )
  }
}

/** The names of the replay setting. */
object RdgSuite {

  /** The replay setting: a system property. */
  val SeedSetting: String = "rdg.munit.seed"

  /** The environment variable of the replay setting. */
  val SeedVariable: String = "RDG_MUNIT_SEED"
}
