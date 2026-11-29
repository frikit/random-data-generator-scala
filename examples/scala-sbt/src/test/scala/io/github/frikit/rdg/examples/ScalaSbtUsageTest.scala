package io.github.frikit.rdg.examples

import io.github.frikit.rdg.generator.{Generator, GeneratorConfig, Generators}
import io.github.frikit.rdg.scaladsl.*
import io.github.frikit.rdg.scalatest.RdgSuite
import org.scalatest.funsuite.AnyFunSuite

/** rdg[A] in a ScalaTest suite with RdgSuite, which gives each test a seeded session. */
class ScalaSbtUsageTest extends AnyFunSuite with RdgSuite {

  test("case classes come through their constructor, with core's name semantics") {
    val customer = rdg[Customer]
    assert(customer.email.contains("@"))
    assert(customer.firstName.nonEmpty && customer.lastName.nonEmpty)
    assert(customer.country == "Utopia", "a default is kept")
    assert(customer.tags.isInstanceOf[List[?]])
  }

  test("repeated calls continue the test's stream") {
    val customers = rdgList[Customer](5)
    assert(customers.distinct.size == 5)
    assert(rdg[Cash.type] eq Cash)
  }

  test("a seed of one's own repeats the same values, which core's ObjectGenerator gives too") {
    val config = GeneratorConfig.builder().seed(42L).build()
    val expected = new io.github.frikit.rdg.generator.`object`.ObjectGenerator(classOf[Customer], config).generate()
    assert(rdg[Customer](using Rdg(config)) == expected)
    assert(rdgList[Customer](3)(using Rdg.seeded(42L)) == rdgList[Customer](3)(using Rdg.seeded(42L)))
  }

  test("a field override replaces one value, and core's generators take the session's configuration") {
    val ada: Generator[String] = () => "Ada"
    val config = GeneratorConfig.builder().seed(7L).objectOverride(classOf[Customer], "firstName", ada).build()
    assert(rdg[Customer](using Rdg(config)).firstName == "Ada")
    assert(Generators.ofEmail(rdgSession.config).sample.contains("@"))
  }
}
