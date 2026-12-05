/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */

package io.github.frikit.rdg.scalatest

import io.github.frikit.rdg.scaladsl.*
import org.scalatest.funsuite.AnyFunSuite

import scala.jdk.CollectionConverters.*

/**
 * The seed contract of RdgSuite, the JUnit extension's: a replay setting, then the suite's pin, then a random seed per
 * test; the report of a failing test; and a session per test.
 */
class RdgSuiteTest extends AnyFunSuite {

  private val SeedLine =
    """Replay with sbt: sbt 'testOnly ([\w.$]+) -- -t "([^"]+)" -Drdg\.scalatest\.seed=(-?\d+)'""".r
  private val MillLine =
    """Replay with Mill: mill (\S+)\.testOnly '([\w.$]+)' -- -t "([^"]+)" -Drdg\.scalatest\.seed=(-?\d+)""".r

  test("an unpinned failing test prints its seed and replay commands that reproduce its data") {
    val first = Fixture.run(new FailingFixture())
    assert(first.failed == 1 && first.succeeded == 1)
    assert(first.reports.size == 1, "only the failing test is reported")
    val report = first.reports.head
    assert(report.contains("random-data-generator: test 'rejects a duplicate customer' of " +
      classOf[FailingFixture].getName))
    assert(report.contains("Override rdgSeed with Some("), report)
    val SeedLine(suite, test, seed) = SeedLine.findFirstIn(report).getOrElse(fail(report)): @unchecked
    assert(suite == classOf[FailingFixture].getName)
    assert(test == "rejects a duplicate customer")
    assert(seed.toLong == first.seeds.head)
    val MillLine(module, millSuite, millTest, millSeed) =
      MillLine.findFirstIn(report).getOrElse(fail(report)): @unchecked
    assert(module == "<module>.test" && millSuite == suite && millTest == test && millSeed == seed)

    // -Drdg.scalatest.seed=<seed> after -- reaches the suite as this config map entry.
    val replay = Fixture.run(new FailingFixture(), Map(RdgSuite.SeedSetting -> seed))
    assert(replay.values.head == first.values.head, "the replay generates the failing run's data")
    assert(replay.reports.head.contains(s"failed with seed $seed, set by config map entry rdg.scalatest.seed"))
    assert(Rdg.seeded(seed.toLong).config.getSeed.getAsLong == seed.toLong)
    assert(rdg[Customer](using Rdg.seeded(seed.toLong)) == first.values.head)
  }

  test("unpinned tests get a seed each") {
    val run = Fixture.run(new TwoTestsFixture())
    assert(run.seeds.size == 2 && run.seeds.distinct.size == 2)
  }

  test("the suite's pin seeds every test, and a replay setting wins over it") {
    val pinned = Fixture.run(new TwoTestsFixture(pin = Some(42L)))
    assert(pinned.seeds == List(42L, 42L))
    assert(pinned.values == List.fill(2)(rdg[Customer](using Rdg.seeded(42L))))
    val replayed = Fixture.run(new TwoTestsFixture(pin = Some(42L)), Map(RdgSuite.SeedSetting -> 7L))
    assert(replayed.seeds == List(7L, 7L))
    val report = Fixture.run(new FailingFixture(pin = Some(42L))).reports.head
    assert(report.contains("failed with seed 42, pinned by rdgSeed."), report)
    assert(report.contains("-Drdg.scalatest.seed=42"), report)
  }

  test("the replay setting is read from the config map, then the system property, then the environment") {
    val all = new FailingFixture(Map(RdgSuite.SeedSetting -> "2"), Map(RdgSuite.SeedVariable -> "3"))
    assert(Fixture.run(all, Map(RdgSuite.SeedSetting -> "1")).seeds.head == 1L)
    val noConfigMap = new FailingFixture(Map(RdgSuite.SeedSetting -> "2"), Map(RdgSuite.SeedVariable -> "3"))
    assert(Fixture.run(noConfigMap).seeds.head == 2L)
    val environmentOnly = Fixture.run(new FailingFixture(environment = Map(RdgSuite.SeedVariable -> " 3 ")))
    assert(environmentOnly.seeds.head == 3L)
    assert(environmentOnly.reports.head.contains("set by environment variable RDG_SCALATEST_SEED"))
  }

  test("an invalid replay setting fails the test and names where it was read") {
    val messages = Fixture.failures(new FailingFixture(environment = Map(RdgSuite.SeedVariable -> "forty-two")))
    assert(messages.size == 2)
    assert(messages.forall(_.contains("environment variable RDG_SCALATEST_SEED is 'forty-two'")), messages)
  }

  test("each test reads its own session through the inline given") {
    val suite = new TwoTestsFixture()
    val run = Fixture.run(suite)
    assert(run.succeeded == 2, "each test checked that summon[Rdg] is its rdgSession")
    assert(suite.inlineSessions.size == 2 && !(suite.inlineSessions(0) eq suite.inlineSessions(1)))
  }

  test("a plain given would keep the first test's session") {
    val suite = new PlainGivenFixture()
    Fixture.run(suite)
    val List((firstGiven, firstSession), (secondGiven, secondSession)) = suite.sessions.toList: @unchecked
    assert(firstGiven eq firstSession)
    assert(secondGiven eq firstSession, "the plain given was evaluated once")
    assert(!(secondGiven eq secondSession))
  }

  test("outside a test there is no session") {
    val suite = new OutsideFixture()
    Fixture.run(suite)
    for (attempt <- List(suite.inBody, suite.inBeforeAll)) {
      val failure = attempt.failed.get
      assert(failure.isInstanceOf[IllegalStateException])
      assert(failure.getMessage.contains("exists only while a test runs"), failure.getMessage)
    }
  }

  test("beforeEach and afterEach run outside the test's session") {
    val suite = new EachFixture()
    assert(Fixture.run(suite).succeeded == 1)
    for (attempt <- List(suite.inBeforeEach, suite.inAfterEach))
      assert(attempt.failed.get.getMessage.contains("exists only while a test runs"))
  }

  test("a name that the quotes cannot hold selects the whole suite, and Mill names the module it runs") {
    val report = Fixture.run(new QuotedNameFixture()).reports.head
    assert(report.contains(s"sbt 'testOnly ${classOf[QuotedNameFixture].getName} -- -Drdg.scalatest.seed="), report)
    val underMill = new FailingFixture(
      Map("user.dir" -> "/work/out/app/test/testForked.dest/sandbox"),
      Map("MILL_WORKSPACE_ROOT" -> "/work")
    )
    assert(Fixture.run(underMill).reports.head.contains("Replay with Mill: mill app.test.testOnly "))
  }

  test("a failure that a fixture below RdgSuite throws is reported too") {
    val suite = new ThrowingFixture()
    val ignore: org.scalatest.Reporter = _ => ()
    suite.run(None, org.scalatest.Args(ignore))
    assert(suite.reports.size == 1 && suite.reports.head.contains("test 'throws'"), suite.reports.toString)
  }

  test("a cancelled or a pending test has not failed, and is not reported") {
    val run = Fixture.run(new NotRunFixture())
    assert(run.values.size == 2 && run.failed == 0)
    assert(run.reports == Nil)
    for (pends <- List(false, true)) {
      val suite = new InterruptedFixture(pends)
      val ignore: org.scalatest.Reporter = _ => ()
      suite.run(None, org.scalatest.Args(ignore))
      assert(suite.reports.toList == Nil, s"a fixture that throws to ${if (pends) "mark pending" else "cancel"}")
    }
  }

  test("a teardown that fails after a test that passed is reported with the test's seed") {
    val suite = new TeardownFixture(() => ())
    val ignore: org.scalatest.Reporter = _ => ()
    val status = suite.run(None, org.scalatest.Args(ignore))
    assert(status.unreportedException.map(_.getMessage) == Some("simulated teardown failure"))
    assert(suite.reports.size == 1, suite.reports.toString)
    assert(suite.reports.head.contains("test 'generates, then its teardown fails'"), suite.reports.head)
    assert(suite.reports.head.contains(s"failed with seed ${suite.seeds.head}."), suite.reports.head)
  }

  test("a test that fails and whose teardown fails too is reported once") {
    val suite = new TeardownFixture(() => fail("simulated"))
    val ignore: org.scalatest.Reporter = _ => ()
    suite.run(None, org.scalatest.Args(ignore))
    assert(suite.reports.size == 1, suite.reports.toString)
  }

  test("a teardown that fails after a cancelled or a pending test is not reported: the test did not fail") {
    val ignore: org.scalatest.Reporter = _ => ()
    val endings = List[(String, () => Unit)](
      "cancelled" -> (() => cancel("the database is not reachable")),
      "pending" -> (() => { pending; () })
    )
    for ((ending, body) <- endings) {
      val suite = new TeardownFixture(body)
      val status = suite.run(None, org.scalatest.Args(ignore))
      assert(status.unreportedException.map(_.getMessage) == Some("simulated teardown failure"))
      assert(suite.seeds.size == 1 && suite.reports.toList == Nil, s"$ending: ${suite.reports}")
    }
    for (pends <- List(false, true)) {
      val suite = new InterruptedTeardownFixture(pends)
      val status = suite.run(None, org.scalatest.Args(ignore))
      assert(status.unreportedException.map(_.getMessage) == Some("simulated teardown failure"))
      assert(suite.reports.toList == Nil, s"a fixture that throws to ${if (pends) "mark pending" else "cancel"}")
    }
  }

  test("a teardown that throws out of runTest is reported, and a setup that fails before the test is not") {
    val ignore: org.scalatest.Reporter = _ => ()
    val thrown = new ThrownTeardownFixture()
    intercept[IllegalStateException](thrown.run(None, org.scalatest.Args(ignore)))
    assert(thrown.reports.size == 1 && thrown.reports.head.contains("test 'generates'"), thrown.reports.toString)
    val setup = new SetupFixture()
    val failure = intercept[IllegalStateException](setup.run(None, org.scalatest.Args(ignore)))
    assert(failure.getMessage == "simulated setup failure")
    assert(setup.reports.toList == Nil, "the test generated nothing")
  }

  /** The names of the tests that ScalaTest's runner starts for these arguments, those after `--` in sbt and Mill. */
  private def selectedBy(suite: Class[?], arguments: String*): List[String] = SelectedTests.synchronized {
    SelectedTests.names.clear()
    org.scalatest.tools.Runner.run(Array("-s", suite.getName) ++ arguments ++
      Array("-C", classOf[SelectedTests].getName))
    SelectedTests.names.toList
  }

  test("the replay command selects the failing test only, also when another test's name holds its name") {
    val report = Fixture.run(new SiblingNamesFixture(fails = true)).reports.head
    val SeedLine(_, test, _) = SeedLine.findFirstIn(report).getOrElse(fail(report)): @unchecked
    assert(test == "adds")
    assert(selectedBy(classOf[SiblingNamesFixture], "-t", test) == List("adds"))
    assert(
      selectedBy(classOf[SiblingNamesFixture], "-z", test).size == 2,
      "-z takes each test whose name holds the text"
    )
  }

  test("a suite with a fixture parameter has the session when it runs the test through toNoArgTest") {
    val ignore: org.scalatest.Reporter = _ => ()
    val through = new OneArgFixture(throughNoArgTest = true)
    through.run(None, org.scalatest.Args(ignore))
    assert(through.session.isSuccess)
    val direct = new OneArgFixture(throughNoArgTest = false)
    direct.run(None, org.scalatest.Args(ignore))
    assert(direct.session.failed.get.getMessage.contains("exists only while a test runs"))
  }

  test("async suites do not compile with RdgSuite") {
    assertCompiles("new org.scalatest.funsuite.AnyFunSuite with RdgSuite")
    assertTypeError("new org.scalatest.funsuite.AsyncFunSuite with RdgSuite")
  }

  test("the module names only the public API of the Scala module, which its compatibility check covers") {
    // The Scala module and this one are versioned apart, so a later Scala module can run with this one. The class
    // files of this module must then name nothing of it but what its public API keeps: the session type Rdg.
    val root = java.nio.file.Paths.get(classOf[RdgSuite].getProtectionDomain.getCodeSource.getLocation.toURI)
    val paths = java.nio.file.Files.walk(root)
    val named =
      try {
        val reference = """io/github/frikit/rdg/scaladsl/([\w$]+)""".r
        paths.iterator.asScala.filter(_.toString.endsWith(".class")).flatMap { file =>
          val text = new String(java.nio.file.Files.readAllBytes(file), java.nio.charset.StandardCharsets.ISO_8859_1)
          reference.findAllMatchIn(text).map(_.group(1))
        }.toSet
      } finally paths.close()
    assert(named == Set("Rdg", "Rdg$"))
  }

  test("a thread a test starts does not keep its session for later tests") {
    val suite = new WorkerFixture()
    try assert(Fixture.run(suite).succeeded == 2)
    finally suite.shutdown()
    assert(suite.onWorker.size == 2)
    for (attempt <- suite.onWorker)
      assert(attempt.failed.get.getMessage.contains("on the test's thread"), attempt)
  }
}
