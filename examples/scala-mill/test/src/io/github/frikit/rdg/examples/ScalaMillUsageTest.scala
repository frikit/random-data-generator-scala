package io.github.frikit.rdg.examples

import io.github.frikit.rdg.generator.GeneratorConfig
import io.github.frikit.rdg.munitsupport.RdgSuite
import io.github.frikit.rdg.scaladsl.*

/** rdg[A] in an MUnit suite with RdgSuite, which gives each test a seeded session. */
class ScalaMillUsageTest extends munit.FunSuite with RdgSuite {

  test("case classes come through their constructor, with Vector, BigDecimal and Option") {
    val order = rdg[Order]
    assert(order.email.contains("@"))
    assert(order.lines.isInstanceOf[Vector[?]])
    assert(order.total.isInstanceOf[BigDecimal])
    assertEquals(order.channel, "web", "a default is kept")
  }

  test("rdgGenerator continues the stream of rdg in the same session") {
    val first = rdg[Order]
    val next = rdgGenerator[Order].take(3)
    assert((first :: next).distinct.size == 4)
  }

  test("a seed of one's own repeats the same values") {
    val config = GeneratorConfig.builder().seed(42L).build()
    assertEquals(rdgList[Order](3)(using Rdg(config)), rdgList[Order](3)(using Rdg.seeded(42L)))
  }
}
