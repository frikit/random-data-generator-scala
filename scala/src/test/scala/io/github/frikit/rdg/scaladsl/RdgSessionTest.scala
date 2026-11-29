/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */

package io.github.frikit.rdg.scaladsl

import io.github.frikit.rdg.generator.GeneratorConfig
import io.github.frikit.rdg.generator.`object`.ObjectGenerator

/** The session contract: what rdg, rdgList and rdgGenerator draw from, and that they agree with core. */
class RdgSessionTest extends munit.FunSuite {

  test("the first rdg[A] of a session is the first value of core's ObjectGenerator for the same configuration") {
    val config = GeneratorConfig.builder().seed(42L).build()
    val expected = new ObjectGenerator(classOf[Customer], config).generate()
    assertEquals(rdg[Customer](using Rdg(config)), expected)
    assertEquals(rdg[User](using Rdg.seeded(7L)), new ObjectGenerator(classOf[User], seeded(7L)).generate())
  }

  test("repeated calls continue one stream, which the same seed repeats") {
    given Rdg = Rdg.seeded(42L)
    val first = rdg[User]
    val second = rdg[User]
    assertNotEquals(first, second)
    val again = Rdg.seeded(42L)
    assertEquals(List(rdg[User](using again), rdg[User](using again)), List(first, second))
  }

  test("rdgList and rdgGenerator draw from the session's generator, after and before rdg") {
    val reference = new ObjectGenerator(classOf[User], seeded(5L))
    val expected = List.fill(6)(reference.generate())
    given Rdg = Rdg.seeded(5L)
    val one = rdg[User]
    val two = rdgList[User](2)
    val generator = rdgGenerator[User]
    val three = generator.generate()
    val four = rdgList[User](2)
    assertEquals(one :: two ::: three :: four, expected)
    assertEquals(rdgGenerator[User], generator)
  }

  test("each class has its own generator in a session") {
    given Rdg = Rdg.seeded(9L)
    val user = rdg[User]
    rdg[Address]
    assertNotEquals(rdg[User], user)
    assertEquals(rdg[Address](using Rdg.seeded(9L)), new ObjectGenerator(classOf[Address], seeded(9L)).generate())
  }

  test("without a given session every call is unseeded") {
    val users = List.fill(5)(rdg[User])
    assertEquals(users.distinct.size, 5)
    assertEquals(rdgList[User](3).size, 3)
    assert(rdgGenerator[User].generate() != null)
  }

  test("a text seed is core's seed(String)") {
    val expected = new ObjectGenerator(classOf[User], GeneratorConfig.builder().seed("checkout").build()).generate()
    assertEquals(rdg[User](using Rdg.seeded("checkout")), expected)
  }

  test("a session keeps its configuration and names its seed") {
    val config = GeneratorConfig.builder().seed(3L).objectNullProbability(0.0).build()
    val session = Rdg(config)
    assert(session.config eq config)
    assertEquals(session.toString, "Rdg(seed 3)")
    assertEquals(Rdg.unseeded().toString, "Rdg(unseeded)")
    intercept[NullPointerException](Rdg(null))
  }

  test("rdg[A] of a collection, an Option, an Either or a tuple fails and points to rdgList") {
    given Rdg = Rdg.seeded(1L)
    val list = intercept[IllegalArgumentException](rdg[List[User]])
    assert(list.getMessage.contains("rdgList[X](n)"), list.getMessage)
    assert(list.getMessage.contains("scala.collection.immutable.List"), list.getMessage)
    val option = intercept[IllegalArgumentException](rdg[Option[User]])
    assert(option.getMessage.contains("rdg[Option[X]] cannot know X"), option.getMessage)
    assert(option.getMessage.contains("rdgList[X](n)"), option.getMessage)
    intercept[IllegalArgumentException](rdgList[Map[String, User]](2))
    intercept[IllegalArgumentException](rdgGenerator[Vector[User]])
    val either = intercept[IllegalArgumentException](rdg[Either[String, User]])
    assert(either.getMessage.contains("tuples and Either"), either.getMessage)
    intercept[IllegalArgumentException](rdg[(String, User)])
  }

  test("rdg of a scalar, a JDK type or an array points to core's generators, and a type override still serves it") {
    given Rdg = Rdg.seeded(1L)
    for (attempt <- List(() => rdg[String], () => rdg[Int], () => rdg[java.util.UUID], () => rdgList[Array[User]](1))) {
      val failure = intercept[IllegalArgumentException](attempt())
      assert(failure.getMessage.contains("use core's generators"), failure.getMessage)
      assert(failure.getCause != null)
    }
    val fixed = java.util.UUID.fromString("00000000-0000-0000-0000-000000000042")
    val config = GeneratorConfig.builder().seed(1L).objectOverride(classOf[java.util.UUID], () => fixed).build()
    assertEquals(rdg[java.util.UUID](using Rdg(config)), fixed)
  }

  test("rdgList refuses a negative count as core does") {
    intercept[IllegalArgumentException](rdgList[User](-1)(using Rdg.seeded(1L)))
  }

  private def seeded(seed: Long): GeneratorConfig = GeneratorConfig.builder().seed(seed).build()
}
