/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */

package io.github.frikit.rdg.scalatest

import io.github.frikit.rdg.scaladsl.*
import org.scalatest.events.{Event, TestFailed, TestSucceeded}
import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.{Args, ConfigMap, DoNotDiscover, Reporter}

import scala.collection.mutable.ListBuffer
import scala.util.Try

final case class Customer(firstName: String, email: String)

/** What a fixture run gave: the reports it printed, the values its tests generated, and the outcome of each test. */
final case class Run(reports: List[String], values: List[Customer], seeds: List[Long], failed: Int, succeeded: Int)

/** A suite whose settings, pin and report sink the tests choose; run only through [[Fixture.run]]. */
@DoNotDiscover
abstract class Fixture(
    settings: Map[String, String] = Map.empty,
    environment: Map[String, String] = Map.empty,
    pin: Option[Long] = None
) extends AnyFunSuite
    with RdgSuite {

  val reports = ListBuffer.empty[String]
  val values = ListBuffer.empty[Customer]
  val seeds = ListBuffer.empty[Long]

  override protected def rdgSeed: Option[Long] = pin
  override private[scalatest] def rdgReport(report: String): Unit = reports += report
  override private[scalatest] def rdgSystemProperty(name: String): Option[String] =
    settings.get(name).orElse(if (name == "user.dir") Some("/work") else None)
  override private[scalatest] def rdgEnvironment(name: String): Option[String] = environment.get(name)

  protected def record(): Customer = {
    seeds += rdgSession.config.getSeed.getAsLong
    val customer = rdg[Customer]
    values += customer
    customer
  }
}

object Fixture {

  def run(suite: Fixture, configMap: Map[String, Any] = Map.empty): Run = {
    val events = ListBuffer.empty[Event]
    val reporter = new Reporter { def apply(event: Event): Unit = events += event }
    suite.run(None, Args(reporter, configMap = ConfigMap(configMap.toSeq*)))
    Run(
      suite.reports.toList,
      suite.values.toList,
      suite.seeds.toList,
      events.count(_.isInstanceOf[TestFailed]),
      events.count(_.isInstanceOf[TestSucceeded])
    )
  }

  def failures(suite: Fixture, configMap: Map[String, Any] = Map.empty): List[String] = {
    val events = ListBuffer.empty[Event]
    val reporter = new Reporter { def apply(event: Event): Unit = events += event }
    suite.run(None, Args(reporter, configMap = ConfigMap(configMap.toSeq*)))
    events.collect { case failed: TestFailed => failed.message }.toList
  }
}

@DoNotDiscover
class FailingFixture(
    settings: Map[String, String] = Map.empty,
    environment: Map[String, String] = Map.empty,
    pin: Option[Long] = None
) extends Fixture(settings, environment, pin) {
  test("rejects a duplicate customer") {
    val customer = record()
    fail(s"simulated failure for $customer")
  }
  test("passes") {
    record()
  }
}

@DoNotDiscover
class QuotedNameFixture extends Fixture() {
  test("rejects \"quoted\" names") {
    record()
    fail("simulated")
  }
}

/** A fixture mixin below RdgSuite that throws instead of returning an outcome. */
trait Exploding extends org.scalatest.TestSuiteMixin { this: org.scalatest.TestSuite =>
  abstract override def withFixture(test: NoArgTest): org.scalatest.Outcome =
    throw new IllegalStateException("simulated fixture failure")
}

@DoNotDiscover
abstract class ExplodingBase extends AnyFunSuite with Exploding

@DoNotDiscover
class ThrowingFixture extends ExplodingBase with RdgSuite {
  val reports = ListBuffer.empty[String]
  override private[scalatest] def rdgReport(report: String): Unit = reports += report
  test("throws") {}
}

@DoNotDiscover
class TwoTestsFixture(pin: Option[Long] = None) extends Fixture(pin = pin) {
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
@DoNotDiscover
class PlainGivenFixture extends Fixture() {
  given stale: Rdg = rdgSession
  val sessions = ListBuffer.empty[(Rdg, Rdg)]
  test("first") { sessions += (summon[Rdg] -> rdgSession) }
  test("second") { sessions += (summon[Rdg] -> rdgSession) }
}

@DoNotDiscover
class OutsideFixture extends Fixture() with org.scalatest.BeforeAndAfterAll {
  val inBody: Try[Rdg] = Try(rdgSession)
  var inBeforeAll: Try[Rdg] = null
  override def beforeAll(): Unit = inBeforeAll = Try(rdgSession)
  test("runs") { record() }
}

/** BeforeAndAfterEach runs its methods around withFixture, so outside the test's session. */
@DoNotDiscover
class EachFixture extends Fixture() with org.scalatest.BeforeAndAfterEach {
  var inBeforeEach: Try[Rdg] = null
  var inAfterEach: Try[Rdg] = null
  override def beforeEach(): Unit = inBeforeEach = Try(rdgSession)
  override def afterEach(): Unit = inAfterEach = Try(rdgSession)
  test("runs") { record() }
}

/**
 * A worker thread started in the first test, as an `IO` runtime or an `ExecutionContext` starts one, and used again
 * in the second: it must not see either test's session.
 */
@DoNotDiscover
class WorkerFixture extends Fixture() {
  private val worker = java.util.concurrent.Executors.newSingleThreadExecutor()
  val onWorker = ListBuffer.empty[Try[Rdg]]
  private def fromWorker(): Try[Rdg] =
    worker.submit(new java.util.concurrent.Callable[Try[Rdg]] { def call(): Try[Rdg] = Try(rdgSession) }).get()
  test("first starts the worker") { onWorker += fromWorker() }
  test("second uses it") { onWorker += fromWorker() }
  def shutdown(): Unit = worker.shutdown()
}
