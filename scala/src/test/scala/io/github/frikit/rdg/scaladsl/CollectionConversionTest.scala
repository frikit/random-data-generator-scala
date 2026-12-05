/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */

package io.github.frikit.rdg.scaladsl

import io.github.frikit.rdg.generator.{Generator, GeneratorConfig}

import scala.collection.immutable.{ListSet, VectorMap}
import scala.collection.mutable.ListBuffer

/** The Scala sets and maps that core's Java collections become: their order and their classes. */
class CollectionConversionTest extends munit.FunSuite {

  /** A session whose strings are numbered in the order core asks for them, with eight entries per collection. */
  private def numbered(seed: Long): (Rdg, ListBuffer[String]) = {
    val generated = ListBuffer.empty[String]
    // Texts whose hash codes follow no order, so a hash-based collection would not keep them in this one.
    val labels: Generator[String] = () => {
      generated += s"label-${(generated.size + 1) * 7919}"
      generated.last
    }
    val config =
      GeneratorConfig.builder().seed(seed).collectionSize(8, 8).objectOverride(classOf[String], labels).build()
    (Rdg(config), generated)
  }

  test("a Set and a Map of more than four entries iterate in the order core generated them") {
    val (session, generated) = numbered(1L)
    val value = rdg[Labelled](using session)
    assertEquals(value.labels.size, 8)
    assertEquals(value.byLabel.size, 8)
    assertEquals(value.labels.toList, generated.toList.filter(value.labels))
    assertEquals(value.byLabel.keys.toList, generated.toList.filter(value.byLabel.contains))
    assertEquals(value.byLabel.toList.map(_._1), value.byLabel.keys.toList)
  }

  test("a scala.collection Set and Map keep core's order too") {
    val (session, generated) = numbered(2L)
    val value = rdg[LabelledInherited](using session)
    assertEquals(value.labels.toList, generated.toList.filter(value.labels))
    assertEquals(value.byLabel.keys.toList, generated.toList.filter(value.byLabel.contains))
  }

  test("a Set is a ListSet and a Map a VectorMap, whatever their size") {
    for (size <- List(0, 1, 4, 5)) {
      val config = GeneratorConfig.builder().seed(3L).collectionSize(size, size).build()
      val value = rdg[Labelled](using Rdg(config))
      assert(value.labels.isInstanceOf[ListSet[?]], value.labels.getClass.getName)
      assert(value.byLabel.isInstanceOf[VectorMap[?, ?]], value.byLabel.getClass.getName)
      assertEquals((value.labels.size, value.byLabel.size), (size, size))
    }
  }

  /** Java decimals that differ in scale only: distinct for core's collections, equal as Scala BigDecimals. */
  private def sameAmounts(): Rdg = {
    var calls = 0
    val prices: Generator[java.math.BigDecimal] = () => {
      calls += 1
      new java.math.BigDecimal(if (calls % 2 == 1) "1.0" else "1.00")
    }
    Rdg(
      GeneratorConfig.builder().seed(42L).collectionSize(2, 2).objectOverride(classOf[java.math.BigDecimal], prices)
        .build()
    )
  }

  private def messages(failure: Throwable): String =
    Iterator.iterate(failure)(_.getCause).takeWhile(_ != null).map(_.getMessage).mkString(" <- ")

  test("a Map whose keys core generated as distinct but that are equal as Scala values fails, naming the parameter") {
    val failure = messages(intercept[Exception](rdg[QuoteBook](using sameAmounts())))
    assert(failure.contains("parameter 'quotes' of io.github.frikit.rdg.scaladsl.QuoteBook"), failure)
    assert(failure.contains("core generated 2") && failure.contains("only 1"), failure)
  }

  test("a Set whose elements are equal as Scala values fails too") {
    val failure = messages(intercept[Exception](rdg[PriceSet](using sameAmounts())))
    assert(failure.contains("parameter 'prices' of io.github.frikit.rdg.scaladsl.PriceSet"), failure)
    assert(failure.contains("core generated 2") && failure.contains("only 1"), failure)
  }

  test("core's own decimals keep one scale, so a Set or a Map of them keeps every entry") {
    val config = GeneratorConfig.builder().seed(9L).collectionSize(8, 8).build()
    given Rdg = Rdg(config)
    assert(rdgList[PriceSet](40).forall(_.prices.size == 8))
    assert(rdgList[QuoteBook](40).forall(_.quotes.size == 8))
  }

  test("seed 5 gives these enum constants in this order, in every JVM") {
    val config = GeneratorConfig.builder().seed(5L).collectionSize(7, 7).build()
    val rota = rdg[Rota](using Rdg(config))
    assertEquals(rota.days.toList.map(_.toString), List("Sat", "Mon", "Tue", "Thu", "Wed", "Sun", "Fri"))
    assertEquals(rota.shifts.keys.toList.map(_.toString), List("Tue", "Thu", "Mon", "Sat", "Fri", "Sun", "Wed"))
  }
}
