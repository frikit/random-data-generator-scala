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

/** A subclass of Payment that core cannot construct: it has two constructors with parameters, and is no case class. */
final class AmbiguousPay(val amount: Int) extends Payment {
  def this(label: String) = this(label.length)
}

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

/** A cycle through a bean that comes back to the bean's own type at a parameter of a case class. */
final case class Lodger(name: String, lodge: Lodge)
final class Lodge {
  var tenant: Tenant = null
}
final case class Tenant(name: String, lodge: Lodge)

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

/** A case class that memoizes in private vars, as a cached hash code does. */
final case class Memo(a: Int, b: String) {
  private var hash: Int = 0
  private var description: String = null
  private var counted: Boolean = false
  var visits: Int = 0
  def cachedHash: Int = {
    if (!counted) {
      hash = (a, b).hashCode
      counted = true
    }
    hash
  }
  def describe: String = {
    if (description == null) description = s"$b/$a"
    description
  }
}

abstract class WithBaseState {
  private var baseCache: String = null
  var baseNote: String = null
  def cached: String = {
    if (baseCache == null) baseCache = "computed"
    baseCache
  }
}
trait WithTraitState {
  private var traitCache: String = null
  var traitNote: String = null
  def traitCached: String = {
    if (traitCache == null) traitCache = "computed"
    traitCache
  }
}
final case class Stateful(id: Int) extends WithBaseState with WithTraitState {
  private[scaladsl] var shared: String = null
  protected var guarded: String = null
  def guardedValue: String = guarded
}

final case class Peeked(id: Int) {
  private var peeked: String = null
  def value: String = peeked
}
object Peeked {
  def clear(value: Peeked): Unit = value.peeked = null
}

final case class FromBean(id: Int) extends BeanBase

final case class FromTitled(id: Int) extends TitledBase

/** The case class brings the interface whose default method sets the superclass's private field. */
final case class TitledHere(id: Int) extends TitleKeeper with Titled

/** A property of the name of a private field of the superclass: of another type, and of the same. */
final case class ShadowsNumber(id: Int) extends HiddenNumber {
  var memo: String = null
}
final case class ShadowsText(id: Int) extends HiddenText {
  var memo: String = null
}

/** A constructor parameter of that name: the constructor sets it, and core fills no field of a parameter's name. */
final case class ParameterShadows(var memo: String) extends HiddenText

/** Private vars beside methods that are named like their setters and are none. */
final case class Lookalikes(id: Int) {
  private var memo: String = null
  private var count: String = null
  private var tally: String = null
  def setMemo(): String = { if (memo == null) memo = "computed"; memo }
  def setCount(to: Int): Unit = count = to.toString
  def state: (String, String, String) = (memo, count, tally)
}
object Lookalikes {
  // The class file of Lookalikes gets a static method of this name, which sets nothing of an instance.
  def setTally(value: String): Unit = ()
}

final case class AmountReport(
    single: BigDecimal,
    batch: List[BigDecimal],
    maybe: Option[BigDecimal],
    counts: Map[String, BigInt]
)
final case class OptionalTags(nested: List[Option[String]])
final case class MaybeTags(lists: Option[List[String]])
final case class Shapes(shapes: Vector[Shape])

/** An opaque type is its underlying type in the class file: its constructor's check is not seen. */
opaque type Code = String
object Code {
  def apply(text: String): Code = {
    require(text.length == 3, "a code has three letters")
    text
  }
  extension (code: Code) def text: String = code
}
final case class Coupon(code: Code, email: Code)

final case class Delayed(delay: scala.concurrent.duration.FiniteDuration, grace: java.time.Duration)

final case class Settings(level: Int)
final case class UsingConcrete(label: String)(using val settings: Settings)
final case class UsingField(label: String)(using val ordering: Ordering[String])

final case class TwoDefaults(a: String = "A")(val b: String = "B")

/** Later parameters that are no fields: the body reads them once, so the class keeps none of them. */
final case class LaterPlain(label: String)(count: Int, names: Array[String]) {
  val total: Int = count + names.length
}

enum Color extends java.lang.Enum[Color] {
  case Red, Green, Blue
}
final case class Paint(color: Color)

enum Weekday extends java.lang.Enum[Weekday] {
  case Mon, Tue, Wed, Thu, Fri, Sat, Sun
}
final case class Rota(days: Set[Weekday], shifts: Map[Weekday, String])

/** A key that counts how often it is compared; each has a hash code of its own. */
final class Tracked(val id: Int) {
  override def hashCode: Int = id
  override def equals(other: Any): Boolean = {
    Tracked.comparisons.incrementAndGet()
    other match {
      case that: Tracked => that.id == id
      case _ => false
    }
  }
}
object Tracked {
  val comparisons = new java.util.concurrent.atomic.AtomicLong
}
final case class Roster(members: Set[Tracked], seats: Map[Tracked, String])

/** A node that points back at the collections that hold it, as the nodes of a graph do. */
final class Node extends Serializable {
  var index: Map[String, Node] = null
  var peers: Set[Node] = null
}
final case class Graph(nodes: Map[String, Node], members: Set[Node]) {
  nodes.values.foreach(_.index = nodes)
  members.foreach(_.peers = members)
}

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
final case class NullDefault(label: String = null, note: Option[String] = null)
final case class Optionals(first: Option[String], second: Option[Address])

/** Options whose content core generates without a member of its own that objectNullProbability could leave null. */
final case class OptionalTexts(nickname: Option[String], email: Option[String])

/** An Option as a parameter and inside a collection, one level below the root. */
final case class OptionMix(direct: Option[Address], items: List[Option[Address]])
final case class OptionMixHolder(mix: OptionMix)

object Outer {
  final case class Nested(label: String, size: Int = 7)
}

final case class DependentDefault(first: Int)(second: Int = first + 1) {
  def both: (Int, Int) = (first, second)
}
