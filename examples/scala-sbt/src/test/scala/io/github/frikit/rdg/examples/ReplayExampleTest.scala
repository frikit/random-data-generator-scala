package io.github.frikit.rdg.examples

import io.github.frikit.rdg.scaladsl.*
import io.github.frikit.rdg.scalatest.RdgSuite
import org.scalatest.events.{Event, TestFailed}
import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.{Args, ConfigMap, Reporter}

import java.io.{ByteArrayOutputStream, PrintStream}
import scala.collection.mutable.ListBuffer

/**
 * Runs an unpinned failing suite, reads the sbt replay command that random-data-generator-scalatest prints, and
 * replays the run with its seed: the replay generates exactly the data of the failing run.
 */
class ReplayExampleTest extends AnyFunSuite {

  private val SbtReplay = """Replay with sbt: sbt 'testOnly (\S+) -- -t "([^"]+)" -Drdg\.scalatest\.seed=(-?\d+)'""".r

  test("the printed sbt replay command reproduces the failing data") {
    val (first, printed) = run(Map.empty)
    assert(first.failed == 1)
    val SbtReplay(suite, test, seed) = SbtReplay.findFirstIn(printed).getOrElse(fail(printed)): @unchecked
    assert(suite.startsWith(classOf[ReplayExampleTest].getName), suite)
    assert(test == "rejects a duplicate customer")

    // -Drdg.scalatest.seed=<seed> after -- arrives in the suite as this config map entry.
    val (replayed, _) = run(Map("rdg.scalatest.seed" -> seed))
    assert(replayed.failed == 1)
    assert(replayed.customers == first.customers)
  }

  /** A realistic unpinned test that fails; run only by this test, so it is abstract. */
  abstract class CheckoutFixture extends AnyFunSuite with RdgSuite {
    val customers = ListBuffer.empty[Customer]
    test("rejects a duplicate customer") {
      val customer = rdg[Customer]
      customers += customer
      fail(s"simulated checkout failure for ${customer.email}")
    }
  }

  private final case class Outcome(customers: List[Customer], failed: Int)

  private def run(configMap: Map[String, Any]): (Outcome, String) = {
    val suite = new CheckoutFixture {}
    val events = ListBuffer.empty[Event]
    val reporter: Reporter = event => events += event
    val buffer = new ByteArrayOutputStream()
    val original = System.err
    System.setErr(new PrintStream(buffer, true, "UTF-8"))
    try suite.run(None, Args(reporter, configMap = ConfigMap(configMap.toSeq*)))
    finally System.setErr(original)
    (Outcome(suite.customers.toList, events.count(_.isInstanceOf[TestFailed])), buffer.toString("UTF-8"))
  }
}
