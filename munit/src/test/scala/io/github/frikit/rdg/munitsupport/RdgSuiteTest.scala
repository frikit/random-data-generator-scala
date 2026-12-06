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
    assertEquals(selector, s"$suiteName.rejects a duplicate customer")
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
    assert(report.contains("failed with seed 42, pinned by rdgSeed."), report)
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

  test("an assumption that MUnit unwraps from the failure skips the test, which is not reported") {
    val run = Fixture.run(new WrappedSkipFixture(Options()))
    assertEquals((run.values.size, run.failures, run.reports), (1, Nil, Nil))
  }

  test("a teardown that fails after a test that passed is reported with the test's seed") {
    val run = Fixture.run(new TeardownFixture(Options(), () => ()))
    assertEquals(run.failures.size, 1, "MUnit fails the test for its teardown")
    assertEquals(run.reports.size, 1)
    assert(run.reports.head.contains("test 'generates, then its teardown fails'"), run.reports.head)
    assert(run.reports.head.contains(s"failed with seed ${run.seeds.head}."), run.reports.head)
  }

  test("a test that fails and whose teardown fails too is reported once, and a skipped one is not") {
    val failing = Fixture.run(new TeardownFixture(Options(), () => throw new IllegalStateException("simulated")))
    assertEquals((failing.failures.size, failing.reports.size), (1, 1))
    val skipped = Fixture.run(new TeardownFixture(Options(), () => munit.Assertions.assume(false, "not here")))
    assertEquals((skipped.values.size, skipped.failures, skipped.reports), (1, Nil, Nil))
  }

  /** What follows `--` in the sbt replay command of a report. */
  private val SbtCommand = """Replay with sbt: sbt 'testOnly \S+ -- ([^']*)'""".r

  private def teardownFails(): Unit = throw new IllegalStateException("simulated teardown failure")

  test("a teardown that fails is reported under a test transform of the suite, whatever it does with the body") {
    import scala.concurrent.{ExecutionContext, Future}
    val derived = Fixture.run(
      new TransformedFixture(
        test => test.withBody(() => test.body().map(identity)(ExecutionContext.parasitic)),
        () => teardownFails()
      )
    )
    assertEquals(derived.failures.size, 1, "MUnit fails the test for its teardown")
    assertEquals(derived.reports.size, 1)
    assert(derived.reports.head.contains(s"failed with seed ${derived.seeds.head}."), derived.reports.head)

    // The body runs on another thread, and its Future is not the one the runner gets. The thread is this test's
    // own: one of a shared pool can outlive the classes of a build that is compiled again.
    val thread = java.util.concurrent.Executors.newSingleThreadExecutor()
    val elsewhere =
      try
        Fixture.run(
          new TransformedFixture(
            test => test.withBody(() => Future(test.body())(ExecutionContext.fromExecutor(thread)).flatten),
            () => teardownFails()
          )
        )
      finally thread.shutdown()
    assertEquals((elsewhere.failures.size, elsewhere.reports.size), (1, 1))
    assert(elsewhere.reports.head.contains(s"failed with seed ${elsewhere.seeds.head}."), elsewhere.reports.head)
  }

  test("a test transform of the suite that fails the test is reported when the body ran, and not before it runs") {
    import scala.concurrent.{ExecutionContext, Future}
    val after = Fixture.run(
      new TransformedFixture(
        test =>
          test.withBody { () =>
            test.body().flatMap(_ => Future.failed(new IllegalStateException("simulated")))(ExecutionContext.parasitic)
          },
        () => ()
      )
    )
    assertEquals((after.failures.size, after.reports.size), (1, 1))
    assert(after.reports.head.contains(s"failed with seed ${after.seeds.head}."), after.reports.head)

    // No session was created, so there is no seed to report; the teardown that fails as well changes nothing.
    val before = Fixture.run(
      new TransformedFixture(
        test => test.withBody(() => throw new IllegalStateException("simulated")),
        () => teardownFails()
      )
    )
    assertEquals((before.values.size, before.failures.size, before.reports), (0, 1, Nil))
  }

  /** The names of the tests that MUnit's test framework runs for these arguments after `--`. */
  private def selectedBy(suite: Class[?], arguments: String*): List[String] = ranBy(suite, arguments*).map(_._1)

  /** The tests that MUnit's test framework runs for these arguments after `--`, each with how it ended. */
  private def ranBy(suite: Class[?], arguments: String*): List[(String, sbt.testing.Status)] = {
    val framework = new munit.Framework
    // Without loggers the framework prints the failures of the fixture itself.
    val runner = framework.runner(("--logger=sbt" +: arguments).toArray, Array.empty, getClass.getClassLoader)
    val ran = scala.collection.mutable.ListBuffer.empty[(String, sbt.testing.Status)]
    val handler: sbt.testing.EventHandler = event =>
      event.selector match {
        case test: sbt.testing.TestSelector => ran += test.testName -> event.status
        case _ => ()
      }
    val task =
      new sbt.testing.TaskDef(suite.getName, framework.munitFingerprint, false, Array(new sbt.testing.SuiteSelector))
    try runner.tasks(Array(task)).foreach(_.execute(handler, Array.empty))
    finally runner.done()
    ran.toList
  }

  /** The tests that the sbt replay command of `report` runs, with the suite failing as `fails` says. */
  private def replayed(suite: Class[?], report: String, fails: String): List[(String, sbt.testing.Status)] = {
    val SbtCommand(arguments) = SbtCommand.findFirstIn(report).getOrElse(fail(report)): @unchecked
    val selectors = arguments.split(' ').toList.filterNot(_.startsWith("-D")).map(_.stripPrefix("\"").stripSuffix("\""))
    sys.props("rdg.test.fails") = fails
    try ranBy(suite, selectors*)
    finally sys.props.remove("rdg.test.fails")
  }

  /** What `Fixture.run` gives for a suite of named tests of which the one at `position` fails. */
  private def failingAt(position: Int)(suite: => io.github.frikit.rdg.munitsupport.Fixture): Run = {
    sys.props("rdg.test.fails") = position.toString
    try Fixture.run(suite)
    finally sys.props.remove("rdg.test.fails")
  }

  private def wholeSuite(suite: Class[?], report: String)(using munit.Location): Unit =
    assert(report.contains(s"sbt 'testOnly ${suite.getName} -- -D"), report)

  test("the replay command selects the failing test when the suite gives the runner its tests in another order") {
    import sbt.testing.Status.{Failure, Success}
    val suite = classOf[ReorderedFixture]
    val run = failingAt(0)(new ReorderedFixture)
    assertEquals(run.reports.size, 1)
    assert(run.reports.head.contains("test 'b' of"), run.reports.head)
    assert(run.reports.head.contains(s"""-- "${suite.getName}.b" -D"""), run.reports.head)
    assertEquals(replayed(suite, run.reports.head, fails = "0"), List(s"${suite.getName}.b" -> Failure))
    assertEquals(replayed(suite, run.reports.head, fails = ""), List(s"${suite.getName}.b" -> Success))
  }

  test("the replay command runs the whole suite for one of two tests of one name, which MUnit numbers by order") {
    import sbt.testing.Status.{Failure, Success}
    val suite = classOf[RunnerNamesFixture]
    val fixture = new RunnerNamesFixture("second")
    val run = Fixture.run(fixture)
    assertEquals(run.reports.size, 1)
    assert(run.reports.head.contains("test 'same' of"), run.reports.head)
    wholeSuite(suite, run.reports.head)
    val names = List("same", "same-1", "with a\\ttab").map(name => s"${suite.getName}.$name")
    assertEquals(replayed(suite, run.reports.head, fails = "second"), names.zip(List(Success, Failure, Success)))
    assertEquals(fixture.suiteSetups, 1, "looking the names up runs nothing of the suite")
  }

  test("the replay command runs the whole suite when its selector could run another test") {
    import sbt.testing.Status.{Failure, Success}
    // MUnit calls the second test x-1, which is the third test's own name; the third is x-1-1 then.
    val numbered = classOf[NumberedNameFixture]
    val literal = failingAt(2)(new NumberedNameFixture)
    assertEquals(literal.reports.size, 1)
    assert(literal.reports.head.contains("test 'x-1' of"), literal.reports.head)
    wholeSuite(numbered, literal.reports.head)
    val names = List("x", "x-1", "x-1-1").map(name => s"${numbered.getName}.$name")
    assertEquals(replayed(numbered, literal.reports.head, fails = "2"), names.zip(List(Success, Success, Failure)))

    // The * of the first test's name is MUnit's wildcard, and matches the second test's name as well.
    val wildcard = classOf[WildcardNameFixture]
    val starred = failingAt(0)(new WildcardNameFixture)
    wholeSuite(wildcard, starred.reports.head)
    val other = failingAt(2)(new WildcardNameFixture)
    assert(other.reports.head.contains(s"""-- "${wildcard.getName}.other" -D"""), other.reports.head)
    assertEquals(replayed(wildcard, other.reports.head, fails = "2"), List(s"${wildcard.getName}.other" -> Failure))
  }

  test("the replay command runs the whole suite when the failing test is not among the tests the suite gives") {
    import sbt.testing.Status.{Failure, Success}
    val suite = classOf[RewrappedFixture]
    val run = failingAt(0)(new RewrappedFixture)
    assertEquals(run.reports.size, 1)
    wholeSuite(suite, run.reports.head)
    val names = List("fails", "passes").map(name => s"${suite.getName}.$name")
    assertEquals(replayed(suite, run.reports.head, fails = "0"), names.zip(List(Failure, Success)))

    // Asked again, the suite gives no tests, or fails.
    val none = Fixture.run(new TestsOnceFixture(() => Nil))
    assertEquals(none.reports.size, 1)
    wholeSuite(classOf[TestsOnceFixture], none.reports.head)
    val throwing = Fixture.run(new TestsOnceFixture(() => throw new IllegalStateException("simulated")))
    assertEquals(throwing.reports.size, 1)
    wholeSuite(classOf[TestsOnceFixture], throwing.reports.head)
  }

  test("the replay command runs the whole suite when the quotes cannot hold the name MUnit runs the test under") {
    import sbt.testing.Status.{Failure, Success}
    val suite = classOf[RunnerNamesFixture]
    val run = Fixture.run(new RunnerNamesFixture("tab"))
    assertEquals(run.reports.size, 1)
    wholeSuite(suite, run.reports.head)
    val names = List("same", "same-1", "with a\\ttab").map(name => s"${suite.getName}.$name")
    assertEquals(replayed(suite, run.reports.head, fails = "tab"), names.zip(List(Success, Success, Failure)))
  }

  test("the replay command selects the failing test only, also when another test's name ends with its name") {
    val report = Fixture.run(new SiblingNamesFixture(fails = true)).reports.head
    val SbtLine(suite, selector, _) = SbtLine.findFirstIn(report).getOrElse(fail(report)): @unchecked
    assertEquals(selector, s"${classOf[SiblingNamesFixture].getName}.adds")
    assertEquals(selectedBy(classOf[SiblingNamesFixture], selector), List(selector))
    assertEquals(selectedBy(classOf[SiblingNamesFixture], "*.adds").size, 2, "a glob over the test's name takes both")

    // A nested class has a $ in its name, which the quotes of the command cannot hold: the wildcard stands for it.
    val nested = classOf[Nested.SiblingNamesFixture]
    val nestedReport = Fixture.run(new Nested.SiblingNamesFixture(fails = true)).reports.head
    val SbtLine(_, nestedSelector, _) = SbtLine.findFirstIn(nestedReport).getOrElse(fail(nestedReport)): @unchecked
    assertEquals(nestedSelector, "io.github.frikit.rdg.munitsupport.Nested*SiblingNamesFixture.adds")
    assertEquals(selectedBy(nested, nestedSelector), List(s"${nested.getName}.adds"))
  }

  test("a watched Future is its underlying one, and tells of a failure for as many steps as it is given") {
    import scala.concurrent.duration.DurationInt
    import scala.concurrent.{Await, BlockContext, CanAwait, ExecutionContext, Future, Promise}
    given ExecutionContext = ExecutionContext.parasitic
    val seen = scala.collection.mutable.ListBuffer.empty[String]
    def watch[T](future: Future[T], steps: Int): Future[T] =
      WatchedFuture.watch(future, steps, failure => seen += failure.getMessage)

    val promise = Promise[Int]()
    val pending = watch(promise.future, steps = 2)
    assert(!pending.isCompleted && pending.value.isEmpty)
    var completed = Option.empty[Int]
    pending.onComplete(attempt => completed = attempt.toOption)
    promise.success(1)
    assertEquals((pending.isCompleted, pending.value.flatMap(_.toOption), completed), (true, Some(1), Some(1)))
    assertEquals(Await.result(pending, 1.second), 1)

    // Await asks a Future that is not complete for its result, or to be ready; these complete it once it has asked.
    def completedWhenAwaited(): (Future[Int], BlockContext) = {
      val late = Promise[Int]()
      val completing = new BlockContext {
        def blockOn[T](thunk: => T)(implicit permission: CanAwait): T = {
          late.success(2)
          thunk
        }
      }
      (watch(late.future, steps = 2), completing)
    }
    val (forResult, completingResult) = completedWhenAwaited()
    assertEquals(BlockContext.withBlockContext(completingResult)(Await.result(forResult, 1.second)), 2)
    val (forReady, completingReady) = completedWhenAwaited()
    assert(BlockContext.withBlockContext(completingReady)(Await.ready(forReady, 1.second)) eq forReady)

    // The second step is watched, the third is not: its failure is its own.
    val second = pending.map(_ => throw new IllegalStateException("second"))
    assertEquals(seen.toList, List("second"))
    val third = second.recover { case _ => 3 }.flatMap(_ => Future.failed(new IllegalStateException("third")))
    assertEquals(third.failed.value.flatMap(_.toOption).map(_.getMessage), Some("third"))
    assertEquals(seen.toList, List("second"))

    val failing = watch(Future.failed[Int](new IllegalStateException("first")), steps = 1)
    assertEquals(seen.toList, List("second", "first"))
    assert(!failing.isInstanceOf[WatchedFuture[?]], "nothing more to watch")
    val chained =
      watch(Future.successful(1), steps = 3).flatMap(_ => Future.failed(new IllegalStateException("chained")))
    assertEquals(seen.toList, List("second", "first", "chained"))
    assertEquals(chained.failed.value.flatMap(_.toOption).map(_.getMessage), Some("chained"))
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
