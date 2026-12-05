/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */

package io.github.frikit.rdg.munitsupport

import io.github.frikit.rdg.scaladsl.Rdg

import java.util.concurrent.atomic.{AtomicBoolean, AtomicReference}
import scala.concurrent.Future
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
 * When a test fails, or passes and a teardown after it (`afterEach`, of the suite or of a fixture) fails,
 * `System.err` gets its seed and replay commands for sbt and Mill, which select that test alone. A test that an
 * assumption skips is not reported. A test transform of the suite itself (`munitTestTransforms`) is inside what is
 * reported. The session exists while the
 * test body runs, on the test's thread only: a test that returns a `Future` sees it only in its synchronous part,
 * though a failed `Future` is reported. In an `IO`, a `Future` or another thread the test starts, read it on the
 * test's thread first (`val session = rdgSession`) and pass it with `using session`. The setup of a `FunFixture` runs in the test body and sees it; in the suite body,
 * `beforeAll`, `afterAll`, `beforeEach` and `afterEach`, which MUnit runs around the body, [[rdgSession]] fails.
 */
trait RdgSuite extends munit.FunSuite {

  /** The suite's pin, the counterpart of the JUnit extension's `@RdgSeed`: every test uses it unless a replay setting is set. */
  protected def rdgSeed: Option[Long] = None

  /**
   * The running test's session, on the test's thread only. A plain `ThreadLocal`, not an inheritable one, so that a
   * thread a test starts, such as a worker of an `IO` runtime or an `ExecutionContext` that later tests use too,
   * never keeps that test's session: there an `rdg[A]` fails instead of silently using another test's seed.
   */
  private val rdgCurrent: ThreadLocal[Option[Rdg]] = ThreadLocal.withInitial(() => None)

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
  private[munitsupport] def rdgReport(report: String): Unit = System.err.println(report)

  private[munitsupport] def rdgSystemProperty(name: String): Option[String] = sys.props.get(name)

  private[munitsupport] def rdgEnvironment(name: String): Option[String] = sys.env.get(name)

  override def munitTestTransforms: List[TestTransform] =
    super.munitTestTransforms :+ new TestTransform("random-data-generator seed", seeded)

  /** Gives the test its session. It is the innermost part: a test transform of the suite itself comes after it. */
  private def seeded(test: Test): Test = test.withBody { () =>
    val seed = RdgTestSeeds.resolve(
      List(
        s"system property ${RdgSuite.SeedSetting}" -> rdgSystemProperty(RdgSuite.SeedSetting),
        s"environment variable ${RdgSuite.SeedVariable}" -> rdgEnvironment(RdgSuite.SeedVariable)
      ),
      rdgSeed
    )
    rdgStarted.set(Some(seed))
    withRdgSession(Rdg.seeded(seed.value))(test.body())
  }

  /**
   * The seed of the test that is running, once its session exists. MUnit runs the tests of a suite one after the
   * other, so one place for the suite holds it, whatever thread a test transform runs the body on.
   */
  private val rdgStarted = new AtomicReference[Option[RdgTestSeeds.Seed]](None)

  /**
   * The suite's tests, each reporting its seed when it fails. This is what MUnit's runner runs, so it is where a
   * failure is looked for: around the test as the suite's test transforms have left it, and in the teardown that
   * the runner chains to it. A subclass that overrides it should build on `super.munitTests()`.
   */
  override def munitTests(): Seq[Test] = super.munitTests().zipWithIndex.map(reporting)

  private def reporting(test: Test, index: Int): Test = test.withBody { () =>
    rdgStarted.set(None)
    // The first failure decides, and is the only one looked at: the test's own, or else its teardown's. A test
    // that failed before its session existed has no seed to report.
    val decided = new AtomicBoolean(false)
    def failed(failure: Throwable): Unit =
      if (decided.compareAndSet(false, true))
        rdgStarted.get.foreach(seed => reportFailure(failure, test.name, index, seed))
    val result: Future[Any] =
      try test.body()
      catch {
        case NonFatal(thrown) =>
          failed(thrown)
          throw thrown
      }
    // MUnit runs afterEach in what it chains to the body's Future, and fails the test when a teardown fails. No hook
    // of the suite sees that, so the Future that the runner gets watches the two steps the runner derives from it:
    // the body's outcome, then the teardown's.
    WatchedFuture.watch(result, steps = 3, failed)(munitExecutionContext)
  }

  /**
   * Reports a failure, unless it is what MUnit takes as a skipped test: a failed assumption, also as the cause of
   * an exception that MUnit unwraps.
   */
  private def reportFailure(failure: Throwable, test: String, index: Int, seed: RdgTestSeeds.Seed): Unit =
    munit.Exceptions.rootCause(failure) match {
      case _: org.junit.internal.AssumptionViolatedException => ()
      case _ => rdgReport(report(test, index, seed))
    }

  /**
   * The name that MUnit's runner gives the test at `index` of [[munitTests]], if it can be told. It is not always
   * the test's own: the runner numbers the later tests of one name (`name-1`) and writes a character that cannot
   * be seen as its escape. A runner made for the purpose tells it, and runs nothing of the suite.
   */
  private def runnerName(index: Int): Option[String] =
    try Option(new munit.MUnitRunner(getClass, this).getDescription().getChildren.get(index).getMethodName)
    catch { case NonFatal(_) => None }

  private def report(test: String, index: Int, seed: RdgTestSeeds.Seed): String = {
    val suite = getClass.getName
    // MUnit selects a test by a glob that has to match all of <suite>.<test>, with * as its one wildcard and the
    // test under the name the runner gives it. The whole name selects this test alone; a * in the test's own name
    // stays a wildcard, and matches the name too. The name of a nested or an anonymous class holds $, which the
    // quotes cannot hold: the wildcard stands for it. Without a name that the quotes can hold, the whole suite runs.
    val selector = runnerName(index).map(name => s"${suite.replace('$', '*')}.$name")
    val arguments = selector.flatMap(RdgTestSeeds.quoted).map(name => s"$name ").getOrElse("") +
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
