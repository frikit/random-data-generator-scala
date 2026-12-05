/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */

package io.github.frikit.rdg.munitsupport

import io.github.frikit.rdg.scaladsl.*

import scala.jdk.CollectionConverters.*

/**
 * The seed contract of RdgSuite, the JUnit extension's: a replay setting, then the suite's pin, then a random seed per
 * test; the report of a failing test; and a session per test.
 */
class RdgSuiteTest extends munit.FunSuite {

  private val SbtLine = """Replay with sbt: sbt 'testOnly ([\w.$]+) -- "([^"]+)" -Drdg\.munit\.seed=(-?\d+)'""".r
  private val MillLine =
    """Replay with Mill: mill (\S+)\.testOnly '([\w.$]+)' -- "([^"]+)" -Drdg\.munit\.seed=(-?\d+)""".r

  private val suiteName = classOf[FailingFixture].getName

  test("an unpinned failing test prints its seed and replay commands that reproduce its data") {
    val first = Fixture.run(new FailingFixture(Options()))
    assertEquals(first.failures.size, 1)
    assertEquals(first.reports.size, 1, "only the failing test is reported")
    val report = first.reports.head
    assert(report.contains(s"random-data-generator: test 'rejects a duplicate customer' of $suiteName"), report)
    assert(report.contains("Override rdgSeed with Some("), report)
    val SbtLine(suite, selector, seed) = SbtLine.findFirstIn(report).getOrElse(fail(report)): @unchecked
    assertEquals(suite, suiteName)
    assertEquals(selector, "*.rejects a duplicate customer")
    assertEquals(seed.toLong, first.seeds.head)
    val MillLine(module, millSuite, millSelector, millSeed) =
      MillLine.findFirstIn(report).getOrElse(fail(report)): @unchecked
    assertEquals((module, millSuite, millSelector, millSeed), ("<module>.test", suite, selector, seed))

    // -Drdg.munit.seed=<seed> after -- becomes this system property in the test JVM.
    val replay = Fixture.run(new FailingFixture(Options(settings = Map(RdgSuite.SeedSetting -> seed))))
    assertEquals(replay.values.head, first.values.head, "the replay generates the failing run's data")
    assert(replay.reports.head.contains(s"failed with seed $seed, set by system property rdg.munit.seed"))
    assertEquals(rdg[Customer](using Rdg.seeded(seed.toLong)), first.values.head)
  }

  test("without a seam the settings come from this JVM, which sets none, so the seed is random") {
    val suite = new RealFixture
    val failures = scala.collection.mutable.ListBuffer.empty[String]
    val notifier = new org.junit.runner.notification.RunNotifier
    notifier.addListener(new org.junit.runner.notification.RunListener {
      override def testFailure(failure: org.junit.runner.notification.Failure): Unit = failures += failure.getMessage
    })
    new munit.MUnitRunner(classOf[RealFixture], suite).run(notifier)
    assertEquals(failures.toList, Nil)
    assertEquals(suite.sessions.size, 1)
  }

  test("unpinned tests get a seed each") {
    val run = Fixture.run(new TwoTestsFixture(Options()))
    assertEquals(run.seeds.distinct.size, 2)
  }

  test("the suite's pin seeds every test, and a replay setting wins over it") {
    val pinned = Fixture.run(new TwoTestsFixture(Options(pin = Some(42L))))
    assertEquals(pinned.seeds, List(42L, 42L))
    assertEquals(pinned.values, List.fill(2)(rdg[Customer](using Rdg.seeded(42L))))
    val replayed =
      Fixture.run(new TwoTestsFixture(Options(settings = Map(RdgSuite.SeedSetting -> "7"), pin = Some(42L))))
    assertEquals(replayed.seeds, List(7L, 7L))
    val report = Fixture.run(new FailingFixture(Options(pin = Some(42L)))).reports.head
    assert(report.contains("failed with pinned seed 42 (rdgSeed)."), report)
  }

  test("the replay setting is read from the system property, then the environment") {
    val both = Options(Map(RdgSuite.SeedSetting -> "2"), Map(RdgSuite.SeedVariable -> "3"))
    assertEquals(Fixture.run(new FailingFixture(both)).seeds.head, 2L)
    val environmentOnly = Fixture.run(new FailingFixture(Options(environment = Map(RdgSuite.SeedVariable -> "3"))))
    assertEquals(environmentOnly.seeds.head, 3L)
    assert(environmentOnly.reports.head.contains("set by environment variable RDG_MUNIT_SEED"))
  }

  test("an invalid replay setting fails the test and names where it was read") {
    val run = Fixture.run(new FailingFixture(Options(settings = Map(RdgSuite.SeedSetting -> "x"))))
    assertEquals(run.failures.size, 2)
    assert(run.failures.forall(_.contains("system property rdg.munit.seed is 'x'")), run.failures)
  }

  test("each test reads its own session through the inline given") {
    val suite = new TwoTestsFixture(Options())
    val run = Fixture.run(suite)
    assertEquals(run.failures, Nil, "each test checked that summon[Rdg] is its rdgSession")
    assert(suite.inlineSessions.size == 2 && !(suite.inlineSessions(0) eq suite.inlineSessions(1)))
  }

  test("a plain given would keep the first test's session") {
    val suite = new PlainGivenFixture(Options())
    Fixture.run(suite)
    val List((firstGiven, firstSession), (secondGiven, secondSession)) = suite.sessions.toList: @unchecked
    assert(firstGiven eq firstSession)
    assert(secondGiven eq firstSession, "the plain given was evaluated once")
    assert(!(secondGiven eq secondSession))
  }

  test("outside a test there is no session") {
    val suite = new OutsideFixture(Options())
    Fixture.run(suite)
    for (attempt <- List(suite.inBody, suite.inBeforeAll)) {
      val failure = attempt.failed.get
      assert(failure.isInstanceOf[IllegalStateException])
      assert(failure.getMessage.contains("exists only while a test runs"), failure.getMessage)
    }
  }

  test("beforeEach and afterEach run outside the test's session, a FunFixture's setup inside") {
    val suite = new EachFixture(Options())
    assertEquals(Fixture.run(suite).failures, Nil)
    for (attempt <- List(suite.inBeforeEach, suite.inAfterEach))
      assert(attempt.failed.get.getMessage.contains("exists only while a test runs"))
    assert(suite.inFixtureSetup.isSuccess)
  }

  test("a failed Future is reported, a successful one is not") {
    val run = Fixture.run(new FutureFixture(Options()))
    assertEquals(run.failures.size, 1)
    assertEquals(run.reports.size, 1)
    assert(run.reports.head.contains("test 'fails later'"), run.reports.head)
  }

  test("a test that an assumption skips is not reported") {
    val run = Fixture.run(new SkippedFixture(Options()))
    assertEquals(run.values.size, 1)
    assertEquals(run.reports, Nil)
  }

  test("a failure thrown before the body's Future is reported too") {
    val run = Fixture.run(new ThrowingFixture(Options()))
    assertEquals(run.reports.size, 1)
    assert(run.reports.head.contains("test 'throws'"), run.reports.head)
  }

  test("a name that the quotes cannot hold selects the whole suite, and Mill names the module it runs") {
    val report = Fixture.run(new QuotedNameFixture(Options())).reports.head
    assert(report.contains(s"sbt 'testOnly ${classOf[QuotedNameFixture].getName} -- -Drdg.munit.seed="), report)
    val underMill = Options(
      Map("user.dir" -> "/work/out/app/test/testForked.dest/sandbox"),
      Map("MILL_WORKSPACE_ROOT" -> "/work")
    )
    assert(
      Fixture.run(new FailingFixture(underMill)).reports.head.contains("Replay with Mill: mill app.test.testOnly ")
    )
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
    assertEquals(named, Set("Rdg", "Rdg$"))
  }

  test("a thread a test starts does not keep its session for later tests") {
    val suite = new WorkerFixture(Options())
    try assertEquals(Fixture.run(suite).failures, Nil)
    finally suite.shutdown()
    assertEquals(suite.onWorker.size, 2)
    for (attempt <- suite.onWorker)
      assert(attempt.failed.get.getMessage.contains("on the test's thread"), attempt)
  }
}
