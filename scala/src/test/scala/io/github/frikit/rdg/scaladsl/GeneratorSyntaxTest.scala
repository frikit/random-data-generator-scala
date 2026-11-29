/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */

package io.github.frikit.rdg.scaladsl

import io.github.frikit.rdg.generator.{GeneratorConfig, Generators}

/** The extension methods on core's Generator draw from the generator in order. */
class GeneratorSyntaxTest extends munit.FunSuite {

  private def emails() = Generators.ofEmail(GeneratorConfig.builder().seed(21L).build())

  test("sample, take and lazyList read the generator's next values") {
    val reference = emails()
    val expected = List.fill(7)(reference.generate())
    val generator = emails()
    val first = generator.sample
    val next = generator.take(3)
    val rest = generator.lazyList.take(3).toList
    assertEquals(first :: next ::: rest, expected)
  }

  test("lazyList generates an element when it is first read") {
    var calls = 0
    val counting: io.github.frikit.rdg.generator.Generator[Int] = () => { calls += 1; calls }
    val values = counting.lazyList
    assertEquals(calls, 0)
    assertEquals(values.take(2).toList, List(1, 2))
    assertEquals(values.take(2).toList, List(1, 2))
    assertEquals(calls, 2)
  }

  test("take refuses a negative count as core does") {
    intercept[IllegalArgumentException](emails().take(-1))
  }

  test("rdgGenerator composes with core's map and filter") {
    given Rdg = Rdg.seeded(3L)
    val adults = rdgGenerator[User].map(_.copy(age = 30)).take(3)
    assert(adults.forall(_.age == 30))
  }
}
