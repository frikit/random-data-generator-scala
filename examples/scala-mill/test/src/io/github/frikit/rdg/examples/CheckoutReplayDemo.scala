package io.github.frikit.rdg.examples

import io.github.frikit.rdg.munitsupport.RdgSuite
import io.github.frikit.rdg.scaladsl.*

/**
 * A failing test for scripts/verify_examples_local.sh, which runs the replay command that this failure prints. It is
 * skipped unless RDG_EXAMPLE_FAILING is true, so `mill app.test` passes.
 */
class CheckoutReplayDemo extends munit.FunSuite with RdgSuite {

  test("rejects a duplicate customer") {
    assume(sys.env.get("RDG_EXAMPLE_FAILING").contains("true"), "runs only for scripts/verify_examples_local.sh")
    val order = rdg[Order]
    println(s"rdg-example-value: $order")
    fail(s"simulated checkout failure for ${order.email}")
  }
}
