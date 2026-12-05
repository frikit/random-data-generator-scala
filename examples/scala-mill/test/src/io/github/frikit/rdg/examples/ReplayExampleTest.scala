package io.github.frikit.rdg.examples

import io.github.frikit.rdg.munitsupport.RdgSuite
import io.github.frikit.rdg.scaladsl.*
import org.junit.runner.notification.{Failure, RunListener, RunNotifier}

import java.io.{ByteArrayOutputStream, PrintStream}
import scala.collection.mutable.ListBuffer

/**
 * Runs an unpinned failing suite, reads the Mill replay command that random-data-generator-munit prints, and replays
 * the run with its seed: the replay generates exactly the data of the failing run.
 */
class ReplayExampleTest extends munit.FunSuite {

  private val MillReplay = """Replay with Mill: mill (\S+)\.testOnly '(\S+)' -- "([^"]+)" -Drdg\.munit\.seed=(-?\d+)""".r

  test("the printed Mill replay command reproduces the failing data") {
    val (first, printed) = run(None)
    assertEquals(first.failures, 1)
    val MillReplay(module, suite, selector, seed) = MillReplay.findFirstIn(printed).getOrElse(fail(printed)): @unchecked
    assertEquals(module, "app.test", "Mill runs this suite in app.test")
    // The fixture is an anonymous class: MUnit's wildcard stands for each $ of its name.
    assertEquals(selector, s"${suite.replace('$', '*')}.rejects a duplicate customer")

    // -Drdg.munit.seed=<seed> after -- becomes this system property in the test JVM.
    val (replayed, _) = run(Some(seed))
    assertEquals(replayed.failures, 1)
    assertEquals(replayed.orders, first.orders)
  }

  /** A realistic unpinned test that fails; run only by this test, so it is abstract. */
  abstract class CheckoutFixture extends munit.FunSuite with RdgSuite {
    val orders = ListBuffer.empty[Order]
    test("rejects a duplicate customer") {
      val order = rdg[Order]
      orders += order
      fail(s"simulated checkout failure for ${order.email}")
    }
  }

  private final case class Outcome(orders: List[Order], failures: Int)

  private def run(seed: Option[String]): (Outcome, String) = {
    val suite = new CheckoutFixture {}
    var failures = 0
    val notifier = new RunNotifier
    notifier.addListener(new RunListener { override def testFailure(failure: Failure): Unit = failures += 1 })
    val buffer = new ByteArrayOutputStream()
    val original = System.err
    System.setErr(new PrintStream(buffer, true, "UTF-8"))
    seed.foreach(System.setProperty(RdgSuite.SeedSetting, _))
    try new munit.MUnitRunner(suite.getClass, suite).run(notifier)
    finally {
      System.setErr(original)
      System.clearProperty(RdgSuite.SeedSetting)
    }
    (Outcome(suite.orders.toList, failures), buffer.toString("UTF-8"))
  }
}
