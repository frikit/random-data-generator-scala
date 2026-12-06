/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */

package io.github.frikit.rdg.scalatest

import io.github.frikit.rdg.scaladsl.Rdg
import org.scalatest.exceptions.{TestCanceledException, TestPendingException}
import org.scalatest.{Args, Failed, Outcome, Status, TestSuite, TestSuiteMixin}

import scala.util.control.NonFatal

/**
 * Gives each test of a synchronous ScalaTest suite its own seeded [[io.github.frikit.rdg.scaladsl.Rdg]] session,
 * which is the given `Rdg` of every `rdg[A]` in the suite, and reports the seed of a failing test with the commands
 * that replay it.
 *
 * {{{
 * class CheckoutSpec extends AnyFunSuite with RdgSuite {
 *   test("accepts a customer") {
 *     val customer = rdg[Customer]
 *     ...
 *   }
 * }
 * }}}
 *
 * A test's seed is, in this order:
 *
 *   1. the replay setting `rdg.scalatest.seed`, read from ScalaTest's config map (`-Drdg.scalatest.seed=<seed>`
 *      after `--` in sbt or Mill), then from the system property of that name, then from the environment variable
 *      `RDG_SCALATEST_SEED`;
 *   1. else [[rdgSeed]], the suite's pin;
 *   1. else a seed drawn at random for the test.
 *
 * When a test fails, `System.err` gets its seed and replay commands for sbt and Mill, which select that test alone. A
 * cancelled or a pending test is not reported, also when a teardown after it fails. A test that passed is reported
 * too when a teardown after it fails and aborts the suite, if the trait of that teardown comes before this one: write
 * `with BeforeAndAfterEach with RdgSuite`, not the other way round. Only the synchronous styles are
 * supported: the trait needs a `TestSuite`, so an async suite does not compile with it. A suite with a fixture
 * parameter (a `FixtureAny*` style) has the session only when its `withFixture(test: OneArgTest)` runs the test as
 * `withFixture(test.toNoArgTest(fixture))`. The session exists while
 * `withFixture` runs the test: in the suite body, `beforeAll`, `afterAll`, and the `beforeEach` and `afterEach` of
 * `BeforeAndAfterEach`, which run around `withFixture`, there is none and [[rdgSession]] fails. It exists on the
 * test's thread only: in an `IO`, a `Future` or another thread the test starts, read it on the test's thread first
 * (`val session = rdgSession`) and pass it with `using session`.
 */
trait RdgSuite extends TestSuiteMixin { this: TestSuite =>

  /** The suite's pin, the counterpart of the JUnit extension's `@RdgSeed`: every test uses it unless a replay setting is set. */
  protected def rdgSeed: Option[Long] = None

  /**
   * The running test's session, on the test's thread only. A plain `ThreadLocal`, not an inheritable one, so that a
   * thread a test starts, such as a worker of an `IO` runtime or an `ExecutionContext` that later tests use too,
   * never keeps that test's session: there an `rdg[A]` fails instead of silently using another test's seed.
   */
  private val rdgCurrent: ThreadLocal[Option[Rdg]] = ThreadLocal.withInitial(() => None)

  /** The seed of the test that `runTest` is running on this thread, until a report names it. */
  private val rdgUnreported: ThreadLocal[Option[RdgTestSeeds.Seed]] = ThreadLocal.withInitial(() => None)

  private def withRdgSession[R](session: Rdg)(body: => R): R = {
    val previous = rdgCurrent.get
    rdgCurrent.set(Some(session))
    try body
    finally rdgCurrent.set(previous)
  }

  /** The running test's session; fails outside a test. */
  protected final def rdgSession: Rdg = rdgCurrent.get.getOrElse(
    throw new IllegalStateException(
      s"random-data-generator: the RdgSuite session of ${getClass.getName} exists only while a test runs, on the " +
        "test's thread: not in the suite body, beforeAll, beforeEach, afterEach or afterAll, nor in an IO, a Future " +
        "or another thread the test starts. There, use a session read on the test's thread (val session = " +
        "rdgSession, then rdg[A](using session)) or one of your own, such as Rdg.seeded(42L)."
    )
  )

  /**
   * The given `Rdg` of the suite. It is inline, so each use reads the running test's session; a plain `given` would
   * be evaluated once and keep the first test's session.
   */
  protected inline given rdgGivenSession: Rdg = rdgSession

  /** Where the failure report goes; a seam for this module's own tests. */
  private[scalatest] def rdgReport(report: String): Unit = System.err.println(report)

  private[scalatest] def rdgSystemProperty(name: String): Option[String] = sys.props.get(name)

  private[scalatest] def rdgEnvironment(name: String): Option[String] = sys.env.get(name)

  abstract override def withFixture(test: NoArgTest): Outcome = {
    val settings = List(
      s"config map entry ${RdgSuite.SeedSetting}" -> test.configMap.get(RdgSuite.SeedSetting).map(_.toString),
      s"system property ${RdgSuite.SeedSetting}" -> rdgSystemProperty(RdgSuite.SeedSetting),
      s"environment variable ${RdgSuite.SeedVariable}" -> rdgEnvironment(RdgSuite.SeedVariable)
    )
    val resolved =
      try Right(RdgTestSeeds.resolve(settings, rdgSeed))
      catch { case invalid: IllegalArgumentException => Left(invalid) }
    resolved match {
      case Left(invalid) => Failed(invalid)
      case Right(seed) =>
        rdgUnreported.set(Some(seed))
        def tell(): Unit = {
          rdgUnreported.remove()
          rdgReport(report(test.name, seed))
        }
        val outcome =
          try withRdgSession(Rdg.seeded(seed.value))(super.withFixture(test))
          catch {
            // A fixture cancels a test, or marks it pending, by throwing: that test has not failed, and a teardown
            // that fails after it does not make it a failed test either.
            case notRun @ (_: TestCanceledException | _: TestPendingException) =>
              rdgUnreported.remove()
              throw notRun
            case NonFatal(thrown) =>
              tell()
              throw thrown
          }
        // The seed stays for runTest only after a test that succeeded: a cancelled or a pending one has not failed.
        if (outcome.isFailed) tell() else if (!outcome.isSucceeded) rdgUnreported.remove()
        outcome
    }
  }

  /**
   * Reports the seed of a test that did not fail when what runs after it in `runTest` fails, as the `afterEach` of
   * `BeforeAndAfterEach` does when that trait comes before this one: ScalaTest then aborts the suite, with no
   * failed test to report. A trait that comes after this one runs its teardown outside this method, out of sight.
   */
  abstract override protected def runTest(testName: String, args: Args): Status = {
    rdgUnreported.remove()
    def unreported(): Option[RdgTestSeeds.Seed] = {
      val seed = rdgUnreported.get
      rdgUnreported.remove()
      seed
    }
    def tell(seed: RdgTestSeeds.Seed): Unit = rdgReport(report(testName, seed))
    val status =
      try super.runTest(testName, args)
      catch {
        case NonFatal(thrown) =>
          unreported().foreach(tell)
          throw thrown
      }
    // A failed test completes its status with false; an exception that no event reported, with a failure.
    val seed = unreported()
    status.whenCompleted(completion => if (completion.isFailure) seed.foreach(tell))
    status
  }

  private def report(test: String, seed: RdgTestSeeds.Seed): String = {
    val suite = getClass.getName
    // -t selects the test of exactly this name; -z would take every test whose name holds it.
    val arguments = RdgTestSeeds.quoted(test).map(name => s"-t $name ").getOrElse("") +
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

  /** The replay setting: a config map entry or a system property. */
  val SeedSetting: String = "rdg.scalatest.seed"

  /** The environment variable of the replay setting. */
  val SeedVariable: String = "RDG_SCALATEST_SEED"
}
