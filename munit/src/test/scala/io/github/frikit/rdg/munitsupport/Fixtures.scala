/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */

package io.github.frikit.rdg.munitsupport

import io.github.frikit.rdg.scaladsl.*
import org.junit.runner.Description
import org.junit.runner.notification.{Failure, RunListener, RunNotifier}

import scala.collection.mutable.ListBuffer
import scala.concurrent.Future
import scala.util.Try

final case class Customer(firstName: String, email: String)

/** What the tests choose for a fixture: its replay settings, its environment and its pin. */
final case class Options(
    settings: Map[String, String] = Map.empty,
    environment: Map[String, String] = Map.empty,
    pin: Option[Long] = None
)

/** What a fixture run gave. */
final case class Run(
    reports: List[String],
    values: List[Customer],
    seeds: List[Long],
    failures: List[String],
    finished: Int
)

/** A suite run only through [[Fixture.run]]; the build leaves suites whose name ends in Fixture out of `test`. */
abstract class Fixture(options: Options) extends munit.FunSuite with RdgSuite {

  val reports = ListBuffer.empty[String]
  val values = ListBuffer.empty[Customer]
  val seeds = ListBuffer.empty[Long]

  override protected def rdgSeed: Option[Long] = options.pin
  override private[munitsupport] def rdgReport(report: String): Unit = reports += report
  override private[munitsupport] def rdgSystemProperty(name: String): Option[String] =
    options.settings.get(name).orElse(if (name == "user.dir") Some("/work") else None)
  override private[munitsupport] def rdgEnvironment(name: String): Option[String] = options.environment.get(name)

  protected def record(): Customer = {
    seeds += rdgSession.config.getSeed.getAsLong
    val customer = rdg[Customer]
    values += customer
    customer
  }
}

object Fixture {

  def run(suite: Fixture): Run = {
    val failures = ListBuffer.empty[String]
    var finished = 0
    val notifier = new RunNotifier
    notifier.addListener(new RunListener {
      override def testFailure(failure: Failure): Unit = failures += failure.getMessage
      override def testFinished(description: Description): Unit = finished += 1
    })
    new munit.MUnitRunner(suite.getClass, suite).run(notifier)
    Run(suite.reports.toList, suite.values.toList, suite.seeds.toList, failures.toList, finished)
  }
}

class FailingFixture(options: Options) extends Fixture(options) {
  test("rejects a duplicate customer") {
    val customer = record()
    fail(s"simulated failure for $customer")
  }
  test("passes") {
    record()
  }
}

class QuotedNameFixture(options: Options) extends Fixture(options) {
  test("rejects \"quoted\" names") {
    record()
    fail("simulated")
  }
}

class TwoTestsFixture(options: Options) extends Fixture(options) {
  val inlineSessions = ListBuffer.empty[Rdg]
  test("first") {
    inlineSessions += summon[Rdg]
    assert(summon[Rdg] eq rdgSession)
    record()
  }
  test("second") {
    inlineSessions += summon[Rdg]
    assert(summon[Rdg] eq rdgSession)
    record()
  }
}

/** A suite that writes the plain given that the trait's inline given avoids: it keeps the first test's session. */
class PlainGivenFixture(options: Options) extends Fixture(options) {
  given stale: Rdg = rdgSession
  val sessions = ListBuffer.empty[(Rdg, Rdg)]
  test("first") { sessions += (summon[Rdg] -> rdgSession) }
  test("second") { sessions += (summon[Rdg] -> rdgSession) }
}

class OutsideFixture(options: Options) extends Fixture(options) {
  val inBody: Try[Rdg] = Try(rdgSession)
  var inBeforeAll: Try[Rdg] = null
  override def beforeAll(): Unit = inBeforeAll = Try(rdgSession)
  test("runs") { record() }
}

class SkippedFixture(options: Options) extends Fixture(options) {
  test("skipped") {
    record()
    assume(false, "not on this machine")
  }
}

class FutureFixture(options: Options) extends Fixture(options) {
  test("fails later") {
    record()
    Future.failed(new IllegalStateException("simulated asynchronous failure"))
  }
  test("succeeds later") {
    record()
    Future.successful(())
  }
}

/** An assumption that fails inside a Future that the test waits for: MUnit unwraps it and skips the test. */
class WrappedSkipFixture(options: Options) extends Fixture(options) {
  test("skipped") {
    record()
    throw new java.util.concurrent.ExecutionException(new org.junit.AssumptionViolatedException("not here"))
  }
}

/** A suite whose teardown fails: after a test that passed, after one that failed, and after one that was skipped. */
class TeardownFixture(options: Options, body: () => Unit) extends Fixture(options) {
  override def afterEach(context: AfterEach): Unit = throw new IllegalStateException("simulated teardown failure")
  test("generates, then its teardown fails") {
    record()
    body()
  }
}

/**
 * A suite with a test transform of its own, which MUnit applies after RdgSuite's, and a teardown that fails after a
 * test that passed.
 */
class TransformedFixture(wrap: munit.Test => munit.Test, teardown: () => Unit) extends Fixture(Options()) {
  override def munitTestTransforms: List[TestTransform] =
    super.munitTestTransforms :+ new TestTransform("the suite's own", wrap)
  override def afterEach(context: AfterEach): Unit = teardown()
  test("generates under a transform of the suite") {
    record()
  }
}

/**
 * Two tests, one of whose names ends with the other's: a replay must select the failing one only. MUnit's test
 * framework creates the suite through the constructor without parameters, where no test fails.
 */
class SiblingNamesFixture(fails: Boolean) extends Fixture(Options()) {
  def this() = this(fails = false)
  test("adds") {
    record()
    if (fails) fail("simulated")
  }
  test("v2.adds") {
    record()
  }
}

/**
 * Tests of the given names, in that order. The one whose position the system property `rdg.test.fails` holds
 * fails: MUnit's test framework creates a suite through the constructor without parameters.
 */
abstract class NamedTestsFixture(names: String*) extends Fixture(Options()) {
  private val failing = sys.props.get("rdg.test.fails")
  names.zipWithIndex.foreach { (name, position) =>
    test(name) {
      record()
      if (failing.contains(position.toString)) fail("simulated")
    }
  }
}

/** A suite that gives the runner its tests in another order than it declares them. */
class ReorderedFixture extends NamedTestsFixture("b", "a") {
  override def munitTests(): Seq[Test] = super.munitTests().sortBy(_.name)
}

/** A test whose own name is what MUnit's runner calls the second of two other tests. */
class NumberedNameFixture extends NamedTestsFixture("x", "x", "x-1")

/** A test whose name holds MUnit's wildcard, which matches the name of another test too. */
class WildcardNameFixture extends NamedTestsFixture("a*", "ab", "other")

/** A suite that gives the runner other tests than RdgSuite's: each wrapped once more. */
class RewrappedFixture extends NamedTestsFixture("fails", "passes") {
  override def munitTests(): Seq[Test] = super.munitTests().map(test => test.withBody(() => test.body()))
}

/**
 * Tests whose names MUnit's runner does not take as they are: it numbers the second of two tests of one name, and
 * writes a character that cannot be seen, such as a tab, as its escape.
 */
class RunnerNamesFixture(fails: String) extends Fixture(Options()) {
  def this() = this(sys.props.getOrElse("rdg.test.fails", ""))
  var suiteSetups = 0
  override def beforeAll(): Unit = suiteSetups += 1
  test("same") {
    record()
  }
  test("same") {
    record()
    if (fails == "second") fail("simulated")
  }
  test("with a\ttab") {
    record()
    if (fails == "tab") fail("simulated")
  }
}

/** A suite that gives its tests once only: asked again, it gives none, or fails. */
class TestsOnceFixture(again: () => Seq[munit.Test]) extends Fixture(Options()) {
  private var asked = false
  override def munitTests(): Seq[Test] =
    if (asked) again()
    else {
      asked = true
      super.munitTests()
    }
  test("fails") {
    record()
    fail("simulated")
  }
}

/** The same suite as a nested class, whose name holds a `$`. */
object Nested {
  class SiblingNamesFixture(fails: Boolean) extends io.github.frikit.rdg.munitsupport.SiblingNamesFixture(fails) {
    def this() = this(fails = false)
  }
}

/** A test transform before RdgSuite's that throws instead of returning a Future. */
class ThrowingFixture(options: Options) extends Fixture(options) {
  override def munitTestTransforms: List[TestTransform] =
    new TestTransform("explode", test => test.withBody(() => throw new IllegalStateException("simulated"))) ::
      super.munitTestTransforms
  test("throws") {}
}

/** A suite with RdgSuite's own settings lookup, which reads this JVM's system properties and environment. */
class RealFixture extends munit.FunSuite with RdgSuite {
  val sessions = ListBuffer.empty[Rdg]
  test("passes") { sessions += rdgSession; rdg[Customer] }
}

/** MUnit runs beforeEach and afterEach around the test body, so outside the test's session; a FunFixture runs inside. */
class EachFixture(options: Options) extends Fixture(options) {
  var inBeforeEach: Try[Rdg] = null
  var inAfterEach: Try[Rdg] = null
  var inFixtureSetup: Try[Rdg] = null
  override def beforeEach(context: BeforeEach): Unit = inBeforeEach = Try(rdgSession)
  override def afterEach(context: AfterEach): Unit = inAfterEach = Try(rdgSession)
  private val withSession = FunFixture[Rdg](_ => { inFixtureSetup = Try(rdgSession); rdgSession }, _ => ())
  withSession.test("runs") { session => assert(session eq rdgSession); record() }
}

/**
 * A worker thread started in the first test, as an `IO` runtime or an `ExecutionContext` starts one, and used again
 * in the second: it must not see either test's session.
 */
class WorkerFixture(options: Options) extends Fixture(options) {
  private val worker = java.util.concurrent.Executors.newSingleThreadExecutor()
  val onWorker = ListBuffer.empty[Try[Rdg]]
  private def fromWorker(): Try[Rdg] =
    worker.submit(new java.util.concurrent.Callable[Try[Rdg]] { def call(): Try[Rdg] = Try(rdgSession) }).get()
  test("first starts the worker") { onWorker += fromWorker() }
  test("second uses it") { onWorker += fromWorker() }
  def shutdown(): Unit = worker.shutdown()
}
