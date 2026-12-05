/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */

package io.github.frikit.rdg.scaladsl

import io.github.frikit.rdg.generator.{Generator, GeneratorConfig}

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

  test("a Set and a Map are this module's insertion-ordered ones, whatever their size") {
    for (size <- List(0, 1, 4, 5)) {
      val config = GeneratorConfig.builder().seed(3L).collectionSize(size, size).build()
      val value = rdg[Labelled](using Rdg(config))
      assertEquals(value.labels.getClass.getName, "io.github.frikit.rdg.scaladsl.OrderedSet")
      assertEquals(value.byLabel.getClass.getName, "io.github.frikit.rdg.scaladsl.OrderedMap")
      assertEquals((value.labels.size, value.labels.knownSize), (size, size))
      assertEquals((value.byLabel.size, value.byLabel.knownSize), (size, size))
    }
  }

  test("a generated Set is a Set like any other, and what is derived from it keeps the order") {
    val config = GeneratorConfig.builder().seed(3L).collectionSize(6, 6).build()
    val labels = rdg[Labelled](using Rdg(config)).labels
    val order = labels.toList
    assertEquals(order.distinct.size, 6)
    assertEquals(labels.toString, order.mkString("Set(", ", ", ")"))
    // Equal to a hash-based Set of the same elements, in both directions, with its hash code.
    val hashed = scala.collection.immutable.HashSet.from(order)
    assert(labels == hashed && hashed == labels)
    assertEquals(labels.hashCode, hashed.hashCode)
    assert(order.forall(labels.contains) && !labels.contains("no such label"))

    assertEquals((labels + "added").toList, order :+ "added")
    assert((labels + order.head) eq labels, "an element that is there adds nothing")
    assertEquals((labels - order(2)).toList, order.patch(2, Nil, 1))
    assert((labels - "no such label") eq labels, "an element that is not there removes nothing")
    assertEquals(labels.filter(_ != order.head).toList, order.tail)
    assertEquals(labels.map(_.reverse).toList, order.map(_.reverse))
    assertEquals(labels.empty.toList, Nil)
    assertEquals((labels ++ List("x", "y")).toList, order ++ List("x", "y"))

    val bytes = new java.io.ByteArrayOutputStream()
    val out = new java.io.ObjectOutputStream(bytes)
    out.writeObject(labels)
    out.close()
    val read = new java.io.ObjectInputStream(new java.io.ByteArrayInputStream(bytes.toByteArray)).readObject()
    assertEquals(read.getClass, labels.getClass)
    assertEquals(read.asInstanceOf[Set[String]].toList, order)
  }

  test("a generated Map is serializable, and comes back in the same order") {
    val config = GeneratorConfig.builder().seed(3L).collectionSize(6, 6).build()
    val byLabel = rdg[Labelled](using Rdg(config)).byLabel
    val bytes = new java.io.ByteArrayOutputStream()
    val out = new java.io.ObjectOutputStream(bytes)
    out.writeObject(byLabel)
    out.close()
    val read = new java.io.ObjectInputStream(new java.io.ByteArrayInputStream(bytes.toByteArray)).readObject()
    assertEquals(read.getClass, byLabel.getClass)
    assertEquals(read.asInstanceOf[Map[String, java.lang.Integer]].toList, byLabel.toList)
  }

  test("a case class is read back with the references of its entries to its Set and Map intact") {
    val node: Generator[Node] = () => new Node
    val config = GeneratorConfig.builder().seed(3L).collectionSize(3, 3).objectOverride(classOf[Node], node).build()
    val graph = rdg[Graph](using Rdg(config))
    assert(graph.nodes.values.forall(_.index eq graph.nodes) && graph.members.forall(_.peers eq graph.members))

    val bytes = new java.io.ByteArrayOutputStream()
    val out = new java.io.ObjectOutputStream(bytes)
    out.writeObject(graph)
    out.close()
    val read = new java.io.ObjectInputStream(new java.io.ByteArrayInputStream(bytes.toByteArray)).readObject()
    val restored = read.asInstanceOf[Graph]
    assertEquals(restored.nodes.keys.toList, graph.nodes.keys.toList)
    assertEquals((restored.nodes.size, restored.members.size), (3, 3))
    assert(restored.nodes.values.forall(_.index eq restored.nodes), "the nodes of the Map point at the Map")
    assert(restored.members.forall(_.peers eq restored.members), "the members of the Set point at the Set")
    assertEquals(restored.nodes.getClass, graph.nodes.getClass)
    assertEquals(restored.members.getClass, graph.members.getClass)
    // A collection that was read back works like any other once its index is built again.
    assertEquals((restored.members + new Node).size, 4)
    assertEquals(restored.nodes.updated("added", new Node).keys.toList, graph.nodes.keys.toList :+ "added")
  }

  test("a generated Map is a Map like any other, and what is derived from it keeps the order") {
    val config = GeneratorConfig.builder().seed(3L).collectionSize(6, 6).build()
    val byLabel = rdg[Labelled](using Rdg(config)).byLabel
    val order = byLabel.toList
    val keys = order.map(_._1)
    assertEquals(keys.distinct.size, 6)
    assertEquals(byLabel.toString, order.map((key, value) => s"$key -> $value").mkString("Map(", ", ", ")"))
    // Equal to a hash-based Map of the same entries, in both directions, with its hash code.
    val hashed = scala.collection.immutable.HashMap.from(order)
    assert(byLabel == hashed && hashed == byLabel)
    assertEquals(byLabel.hashCode, hashed.hashCode)
    assertEquals(keys.map(byLabel), order.map(_._2))
    assertEquals(byLabel.get("no such label"), None)

    val one = Integer.valueOf(1)
    assertEquals(byLabel.updated("added", one).toList, order :+ ("added" -> one))
    assertEquals(byLabel.updated(keys(2), one).toList, order.updated(2, keys(2) -> one), "a key keeps its place")
    assertEquals(byLabel.removed(keys(2)).toList, order.patch(2, Nil, 1))
    assert(byLabel.removed("no such label") eq byLabel, "a key that is not there removes nothing")
    assertEquals(byLabel.filter((key, _) => key != keys.head).toList, order.tail)
    assertEquals(byLabel.map((key, value) => key.reverse -> value).toList, order.map((k, v) => k.reverse -> v))
    assertEquals(byLabel.keySet.toList, keys)
    assertEquals(byLabel.empty.toList, Nil)
  }

  test("a Set and a Map are built with a bounded number of comparisons for each entry, whatever their size") {
    def comparisons(size: Int): Long = {
      var next = 0
      val tracked: Generator[Tracked] = () => {
        next += 1
        new Tracked(next)
      }
      val config = GeneratorConfig
        .builder()
        .seed(1L)
        .collectionSize(size, size)
        .objectOverride(classOf[Tracked], tracked)
        .build()
      Tracked.comparisons.set(0)
      val roster = rdg[Roster](using Rdg(config))
      val compared = Tracked.comparisons.get
      assertEquals((roster.members.size, roster.seats.size), (size, size))
      assertEquals(roster.members.toList.map(_.id), roster.members.toList.map(_.id).sorted, "in generation order")
      compared
    }
    // A set that looks each new element up among those it holds compares it with all of them: half a million
    // comparisons for 1,000 elements.
    assert(comparisons(1000) <= 8 * 1000, "1,000 entries")
    assert(comparisons(4000) <= 8 * 4000, "4,000 entries")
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
