/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */

package io.github.frikit.rdg.scaladsl

import io.github.frikit.rdg.generator.{Generator, GeneratorConfig}

/** Lazy vals in every form, recursive case classes, body vars, later parameter lists and Java-compatible enums. */
class CaseClassShapesTest extends munit.FunSuite {

  private def messages(failure: Throwable): String =
    Iterator.iterate(failure)(_.getCause).takeWhile(_ != null).map(_.getMessage).mkString(" <- ")

  test("a @threadUnsafe lazy val is computed from the constructed value, its bitmap untouched") {
    val values = rdgList[Unsafe](40)(using Rdg.seeded(42L))
    values.foreach(value => assertEquals(value.doubled, value.seed.toString * 2))
  }

  test("a lazy val inherited from an abstract class, or from a trait, is computed") {
    val fromBase = rdgList[FromBase](20)(using Rdg.seeded(42L))
    assert(fromBase.forall(value => value.baseLazy == "base-computed" && value.baseUnsafe == "base-unsafe"))
    assert(rdgList[FromTrait](20)(using Rdg.seeded(42L)).forall(_.traitLazy == "trait-computed"))
  }

  test("a map keeps a null Option value as None") {
    val noOptional: Generator[java.util.Optional[String]] = () => null
    val config = GeneratorConfig.builder().seed(2L).objectOverride(classOf[java.util.Optional[?]], noOptional).build()
    val values = rdgList[OptionalValues](5)(using Rdg(config))
    assert(values.exists(_.values.nonEmpty), values.toString)
    assert(values.forall(_.values.values.forall(_.isEmpty)), values.toString)
  }

  test("a null element fails, among other elements or alone") {
    var calls = 0
    val everyOther: Generator[String] = () => { calls += 1; if (calls % 2 == 0) null else "x" }
    val failure = intercept[Exception](
      rdg[Tags](using Rdg(GeneratorConfig.builder().seed(1L).objectOverride(classOf[String], everyOther).build()))
    )
    assert(messages(failure).contains("An element of parameter 'values'"), messages(failure))
  }

  test("a case class nested deeper than objectMaxDepth fails and names it, and a higher objectMaxDepth builds it") {
    val failure = intercept[Exception](rdg[N0](using Rdg.seeded(1L)))
    assert(messages(failure).contains("resolved to null"), messages(failure))
    assert(messages(failure).contains("Raise objectMaxDepth"), messages(failure))
    val deeper = rdg[N0](using Rdg(GeneratorConfig.builder().seed(1L).objectMaxDepth(8).build()))
    assert(deeper.n.n.n.n.n.n.n.v != null)
  }

  test("an override may give a narrower number for a primitive parameter, as the constructor widens it") {
    val five: Generator[Integer] = () => Integer.valueOf(5)
    val config = GeneratorConfig.builder().seed(1L)
      .objectOverride(classOf[Counter], "count", five)
      .objectOverride(classOf[Counter], "ratio", five)
      .build()
    val counter = rdg[Counter](using Rdg(config))
    assertEquals((counter.count, counter.ratio), (5L, 5.0))
    val narrowing = GeneratorConfig.builder().seed(1L).objectOverride(classOf[Counter], "small", five).build()
    val failure = intercept[Exception](rdg[Counter](using Rdg(narrowing)))
    assert(messages(failure).contains("parameter 'small' of io.github.frikit.rdg.scaladsl.Counter"), messages(failure))
    val text: Generator[String] = () => "5"
    val wrongType = GeneratorConfig.builder().seed(1L).objectOverride(classOf[Counter], "count", text).build()
    assert(messages(intercept[Exception](rdg[Counter](using Rdg(wrongType)))).contains("gave a java.lang.String"))
  }

  test("a var that still holds 0, false or null after construction is filled, any other keeps its value") {
    val values = rdgList[Vars](10)(using Rdg.seeded(42L))
    assert(values.forall(_.text == "initial"))
    assert(values.forall(_.label != null))
    assert(values.exists(_.count != 0) && values.exists(_.on))
  }

  test("a private var keeps what the class gave it, so a value it memoizes is its own") {
    val values = rdgList[Memo](20)(using Rdg.seeded(42L))
    values.foreach { value =>
      assertEquals(value.cachedHash, (value.a, value.b).hashCode)
      assertEquals(value.describe, s"${value.b}/${value.a}")
    }
    assert(values.exists(_.visits != 0), "a var that other code can set is still filled")
  }

  test("private state of a superclass or a trait is left alone, and a var with a setter there is filled") {
    val values = rdgList[Stateful](10)(using Rdg.seeded(42L))
    values.foreach { value =>
      assertEquals(value.cached, "computed")
      assertEquals(value.traitCached, "computed")
      assert(value.baseNote != null && value.traitNote != null, value.toString)
      assert(value.shared != null && value.guardedValue != null, "a qualified private or protected var has a setter")
    }
    assert(rdgList[Peeked](10)(using Rdg.seeded(42L)).forall(_.value == null), "only the companion writes it")
  }

  test("a Java superclass keeps its bean properties and visible fields filled, and its private fields its own") {
    val values = rdgList[FromBean](10)(using Rdg.seeded(42L))
    assert(values.forall(value => value.getTitle != null && value.open != null), values.map(_.getTitle).toString)
    assert(values.forall(_.secret == null), values.map(_.secret).toString)
  }

  test("a method that is only named like a setter does not make a private var settable") {
    val values = rdgList[Lookalikes](10)(using Rdg.seeded(42L))
    assertEquals(values.map(_.state).distinct, List((null, null, null)))
    assertEquals(values.head.setMemo(), "computed")
  }

  test("a setter that an interface gives, or that takes the wrapper of the field's type, makes the field settable") {
    val values = rdgList[FromTitled](10)(using Rdg.seeded(42L))
    assert(values.forall(_.getTitle != null), values.map(_.getTitle).toString)
    assert(values.exists(_.getSize != 0), values.map(_.getSize).toString)
  }

  test("a setter that the case class brings with an interface makes the superclass's field settable") {
    val values = rdgList[TitledHere](10)(using Rdg.seeded(42L))
    assert(values.forall(_.getTitle != null), values.map(_.getTitle).toString)
  }

  test("a property of the name of a superclass's private field is refused, and both classes are named") {
    for (
      attempt <- List(() => rdg[ShadowsNumber](using Rdg.seeded(42L)), () => rdg[ShadowsText](using Rdg.seeded(42L)))
    ) {
      val message = messages(intercept[Exception](attempt()))
      assert(message.contains("each declare a field 'memo'"), message)
      assert(message.contains("io.github.frikit.rdg.scaladsl.Shadows"), message)
      assert(message.contains("io.github.frikit.rdg.scaladsl.Hidden"), message)
      assert(message.contains("Rename one of the fields"), message)
    }
    // A constructor parameter of that name is set by the constructor, and the superclass's field is left alone.
    val values = rdgList[ParameterShadows](10)(using Rdg.seeded(42L))
    assert(values.forall(value => value.memo != null && value.hidden == null), values.toString)
  }

  test("a later parameter list is generated like the first, and a default there is kept") {
    given Rdg = Rdg.seeded(6L)
    assert(rdg[UsingConcrete].settings.isInstanceOf[Settings])
    assertEquals(rdg[TwoDefaults].b, "B")
    assertEquals(rdg[TwoDefaults].a, "A")
    val dependent = rdgList[DependentDefault](5)
    assert(dependent.forall(value => value.both._2 == value.both._1 + 1), dependent.map(_.both).toString)
  }

  test("an opaque type is generated as its underlying type, by the parameter's name; an override gives a checked one") {
    val coupons = rdgList[Coupon](20)(using Rdg.seeded(1L))
    assert(coupons.exists(_.code.text.length != 3), "the check of Code.apply is not applied")
    assert(coupons.forall(_.email.text.contains("@")), "a String named email")
    val checked: io.github.frikit.rdg.generator.Generator[String] = () => Code("ABC").text
    val config = io.github.frikit.rdg.generator.GeneratorConfig
      .builder()
      .seed(1L)
      .objectOverride(classOf[Coupon], "code", checked)
      .build()
    assertEquals(rdg[Coupon](using Rdg(config)).code.text, "ABC")
  }

  test("a FiniteDuration comes from a type override, and core generates a java.time.Duration") {
    import scala.concurrent.duration.{DurationInt, FiniteDuration}
    val fiveSeconds: io.github.frikit.rdg.generator.Generator[FiniteDuration] = () => 5.seconds
    val config = io.github.frikit.rdg.generator.GeneratorConfig
      .builder()
      .seed(1L)
      .objectOverride(classOf[FiniteDuration], fiveSeconds)
      .build()
    val delayed = rdg[Delayed](using Rdg(config))
    assertEquals(delayed.delay, 5.seconds)
    assert(delayed.grace != null)
  }

  test("an Option is a Some unless objectOptionalEmptyProbability is set") {
    val values = rdgList[Optionals](200)(using Rdg.seeded(3L))
    assert(values.forall(value => value.first.isDefined && value.second.isDefined))
  }

  test("an Option whose case class would be nested deeper than objectMaxDepth is None, at any place") {
    def mixes(tune: GeneratorConfig.Builder => GeneratorConfig.Builder): List[OptionMix] = {
      val config = tune(GeneratorConfig.builder().seed(3L).collectionSize(2, 2)).build()
      rdgList[OptionMixHolder](20)(using Rdg(config)).map(_.mix)
    }
    assert(mixes(identity).forall(mix => mix.direct.isDefined && mix.items.forall(_.isDefined)))
    // The holder is at depth 0 and the mix at 1, so the Address inside an Option would be at 2.
    assertEquals(mixes(_.objectMaxDepth(1)).distinct, List(OptionMix(None, List(None, None))))
  }

  test("objectOptionalEmptyProbability empties an Option parameter, not an Option inside a collection") {
    val config =
      GeneratorConfig.builder().seed(3L).collectionSize(2, 2).objectOptionalEmptyProbability(1.0).build()
    val mixes = rdgList[OptionMixHolder](20)(using Rdg(config)).map(_.mix)
    assert(mixes.forall(_.direct.isEmpty), mixes.toString)
    assert(mixes.forall(mix => mix.items.size == 2 && mix.items.forall(_.isDefined)), mixes.toString)
  }

  test("a later parameter of a primitive or an array type that is no field is generated") {
    val values = rdgList[LaterPlain](20)(using Rdg.seeded(6L))
    assert(values.map(_.total).distinct.size > 1, values.map(_.total).toString)
  }

  test("a trait-typed using parameter kept as a field fails with core's message") {
    val failure = intercept[Exception](rdg[UsingField](using Rdg.seeded(6L)))
    assert(messages(failure).contains("No generator is registered"), messages(failure))
  }

  test("a Scala enum that extends java.lang.Enum is generated as a JVM enum") {
    val colors = rdgList[Paint](20)(using Rdg.seeded(7L)).map(_.color).toSet
    assert(colors.nonEmpty && colors.subsetOf(Color.values.toSet), colors.toString)
  }

  test("an override that gives a value of another type names the parameter and the declared type") {
    val ada: Generator[String] = () => "Ada"
    val config = GeneratorConfig.builder().seed(1L).objectOverride(classOf[Nick], "nickname", ada).build()
    val failure = intercept[Exception](rdg[Nick](using Rdg(config)))
    assert(messages(failure).contains("parameter 'nickname' of io.github.frikit.rdg.scaladsl.Nick"), messages(failure))
    assert(messages(failure).contains("scala.Option"), messages(failure))
  }
}
