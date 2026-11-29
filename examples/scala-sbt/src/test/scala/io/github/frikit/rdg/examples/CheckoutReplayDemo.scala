package io.github.frikit.rdg.examples

import io.github.frikit.rdg.scaladsl.*
import io.github.frikit.rdg.scalatest.RdgSuite
import org.scalatest.funsuite.AnyFunSuite

/**
 * A failing test for scripts/verify_examples_local.sh, which runs the replay command that this failure prints. It is
 * canceled unless RDG_EXAMPLE_FAILING is true, so `sbt test` passes.
 */
class CheckoutReplayDemo extends AnyFunSuite with RdgSuite {

  test("rejects a duplicate customer") {
    assume(sys.env.get("RDG_EXAMPLE_FAILING").contains("true"), "runs only for scripts/verify_examples_local.sh")
    val customer = rdg[Customer]
    println(s"rdg-example-value: $customer")
    fail(s"simulated checkout failure for ${customer.email}")
  }
}
