/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */

package io.github.frikit.rdg.scaladsl

import io.github.frikit.rdg.generator.`object`.Fake

import scala.annotation.meta.field
import scala.collection.mutable

final case class User(name: String, email: String, age: Int, active: Boolean)

final case class Address(street: String, city: String)

final case class Customer(
    firstName: String,
    nickname: Option[String],
    address: Option[Address],
    tags: List[String],
    visits: Vector[java.lang.Integer],
    history: Seq[Address],
    roles: Set[String],
    scores: Map[String, java.lang.Long],
    nested: List[Option[String]],
    balance: BigDecimal,
    points: BigInt
)

final case class Inherited(
    names: scala.collection.Seq[String],
    labels: scala.collection.Set[String],
    index: scala.collection.Map[String, String]
)

/** `@Fake` declares FIELD as its target, so `@(Fake @field)` is its spelling; on the parameter alone it works too. */
final case class Contact(@(Fake @field)("email") reachAt: String, @Fake("email") onParameter: String, title: String)

sealed trait Payment
case object Cash extends Payment
final case class Card(number: String) extends Payment

final case class Wallet(cash: Cash.type, label: String)

final case class Unsafe(seed: Int) {
  @scala.annotation.threadUnsafe
  lazy val doubled: String = seed.toString * 2
}

abstract class WithBaseLazy {
  lazy val baseLazy: String = "base-computed"
  @scala.annotation.threadUnsafe
  lazy val baseUnsafe: String = "base-unsafe"
}
final case class FromBase(id: Int) extends WithBaseLazy

trait WithTraitLazy { lazy val traitLazy: String = "trait-computed" }
final case class FromTrait(id: Int) extends WithTraitLazy

final case class Tree(label: String, children: List[Tree])
final case class Forest(trees: Vector[Tree], kinds: Set[Tree])
final case class Org(name: String, parent: Option[Org], units: Map[String, Org])
final case class Loop(label: String, next: Loop)
final case class Department(name: String, staff: List[Employee])
final case class Employee(name: String, department: Option[Department])
final case class Category(name: String, children: List[Category] = Nil)
final case class Grid(label: String, cells: Array[Grid])
final case class Shelf(label: String, rows: Option[Array[Shelf]])
final case class Resident(name: String, home: Address)
final class HomeBean {
  var home: Address = null
}
final class ResidentBean {
  var resident: Resident = null
}
final case class Keeper(name: String, bean: KeeperBean)
final class KeeperBean {
  var keepers: java.util.List[Keeper] = null
}

final case class N7(v: String)
final case class N6(n: N7)
final case class N5(n: N6)
final case class N4(n: N5)
final case class N3(n: N4)
final case class N2(n: N3)
final case class N1(n: N2)
final case class N0(n: N1)

final case class Counter(count: Long, ratio: Double, small: Short)

final case class Vars(id: Long) {
  var count: Int = 0
  var label: String = null
  var on: Boolean = false
  var text: String = "initial"
}

final case class Settings(level: Int)
final case class UsingConcrete(label: String)(using val settings: Settings)
final case class UsingField(label: String)(using val ordering: Ordering[String])

final case class TwoDefaults(a: String = "A")(val b: String = "B")

enum Color extends java.lang.Enum[Color] {
  case Red, Green, Blue
}
final case class Paint(color: Color)

enum Weekday extends java.lang.Enum[Weekday] {
  case Mon, Tue, Wed, Thu, Fri, Sat, Sun
}
final case class Rota(days: Set[Weekday], shifts: Map[Weekday, String])
final case class Labelled(labels: Set[String], byLabel: Map[String, java.lang.Integer])
final case class QuoteBook(quotes: Map[BigDecimal, String])
final case class PriceSet(prices: Set[BigDecimal])
final case class LabelledInherited(
    labels: scala.collection.Set[String],
    byLabel: scala.collection.Map[String, java.lang.Integer]
)

final case class Nick(nickname: Option[String])

final case class OptionalValues(values: Map[String, Option[String]])

final case class Chain(label: String, next: Option[Chain])
final class PlainClass(val label: String, val nickname: Option[String])
final case class Amounts(values: Array[BigDecimal])

final case class Cached(seed: Int) {
  lazy val doubled: String = seed.toString * 2
  var note: String = "initial"
}

final case class WithDefaults(name: String, country: String = "Utopia", retries: Int = 3, price: BigDecimal = 0)

final case class Excludable(label: String, comment: Option[String], kept: String = "kept", required: String)

final case class TwoLists(first: String)(val second: String)

final case class Validated(code: String) {
  require(code.length > 1000, "code must be longer than 1000 characters")
}

final case class `Encoded-Name`(`first-name`: String)

final case class Boxed(value: Box[String])
final case class Box[T](content: T)

final case class Primitives(maybe: Option[Int])
final case class PrimitiveList(values: List[Long])
final case class PrimitiveMap(values: Map[String, Double])
final case class Pair(both: (String, String))
final case class Choice(result: Either[String, String])
final case class Mutable(values: mutable.ArrayBuffer[String])
final case class Holder(payment: Payment)
final case class WithUsing(label: String)(using ordering: Ordering[String])

enum Shape {
  case Circle(radius: Double)
  case Square
}

final case class Drawing(shape: Shape)

final case class Several(label: String) {
  def this() = this("none")
}

final case class Generic[T](value: T)

final case class Nullable(label: String)
final case class Optionals(first: Option[String], second: Option[Address])

object Outer {
  final case class Nested(label: String, size: Int = 7)
}

final case class DependentDefault(first: Int)(second: Int = first + 1) {
  def both: (Int, Int) = (first, second)
}
