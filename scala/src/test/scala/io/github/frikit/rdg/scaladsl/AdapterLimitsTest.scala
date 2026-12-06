/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */

package io.github.frikit.rdg.scaladsl

/** Each shape that this version does not generate fails with a message that names the limit and the way out. */
class AdapterLimitsTest extends munit.FunSuite {

  private given Rdg = Rdg.seeded(1L)

  /** A case class inside a class is an inner class, whose constructor takes the enclosing instance. */
  final case class Inner(label: String)

  private def failure(body: => Any): String = {
    val thrown = intercept[Throwable](body)
    Iterator.iterate(thrown)(_.getCause).takeWhile(_ != null).map(_.getMessage).mkString(" <- ")
  }

  private def assertMentions(message: String, parts: String*)(using munit.Location): Unit =
    parts.foreach(part => assert(message.contains(part), s"'$part' is missing from: $message"))

  test("primitive type arguments name the parameter and the boxed Java type") {
    assertMentions(failure(rdg[Primitives]), "parameter 'maybe'", "Option[java.lang.Integer]", "field override")
    assertMentions(failure(rdg[PrimitiveList]), "parameter 'values'", "List[java.lang.Long]")
    assertMentions(failure(rdg[PrimitiveMap]), "parameter 'values'", "records as Object")
  }

  test("generic case classes, tuples and Either name the limit") {
    assertMentions(failure(rdg[Boxed]), "parameter 'value'", "generic case classes are not supported")
    assertMentions(failure(rdg[Generic[String]]), "parameter 'value'", "generic case classes are not supported")
    assertMentions(failure(rdg[Pair]), "parameter 'both'", "tuples are not")
    assertMentions(failure(rdg[Choice]), "parameter 'result'", "is an Either")
  }

  test("Scala 3 enums and their cases name the limit") {
    assertMentions(failure(rdg[Drawing]), "parameter 'shape'", "is a Scala 3 enum")
    assertMentions(failure(rdg[Shape.Circle]), "is a case of a Scala 3 enum")
  }

  test("a Scala 3 enum as the root names the limit, and a type override for it is the way out") {
    assertMentions(failure(rdg[Shape]), "Scala 3 enum", "objectOverride(classOf[Shape]")
    val square: io.github.frikit.rdg.generator.Generator[Shape] = () => Shape.Square
    val config = io.github.frikit.rdg.generator.GeneratorConfig.builder().objectOverride(classOf[Shape], square).build()
    assertEquals(rdg[Shape](using Rdg(config)), Shape.Square)
  }

  test("a type override for a Scala 3 enum that fails keeps core's message") {
    val broken: io.github.frikit.rdg.generator.Generator[Shape] = () => throw new IllegalStateException("no shape")
    val config = io.github.frikit.rdg.generator.GeneratorConfig.builder().objectOverride(classOf[Shape], broken).build()
    val message = failure(rdg[Shape](using Rdg(config)))
    assert(!message.contains("Register a type override"), message)
    assert(message.contains("no shape"), message)
  }

  test("a collection that is not mapped names the mapped ones") {
    assertMentions(failure(rdg[Mutable]), "parameter 'values'", "List, Vector, Seq, Set and Map")
  }

  test("a trait-typed using parameter that is no field names the limit") {
    assertMentions(failure(rdg[WithUsing]), "parameter 'ordering'", "never looks up a given instance")
  }

  test("a trait, an abstract class or a JVM enum as the root names the way out, a type override") {
    import io.github.frikit.rdg.generator.{Generator, GeneratorConfig}
    assertMentions(
      failure(rdg[Payment]),
      "is a trait or an abstract class",
      "objectSubtype(classOf[Payment], classOf[",
      "objectOverride(classOf[Payment]"
    )
    assertMentions(failure(rdgList[Payment](2)), "is a trait or an abstract class")
    assertMentions(failure(rdg[WithBaseState]), "is a trait or an abstract class", "classOf[WithBaseState]")
    assertMentions(failure(rdg[Weekday]), "is an enum", "a case class that holds it", "classOf[Weekday]")

    val card: Generator[Payment] = () => Card("4111")
    assertEquals(
      rdg[Payment](using Rdg(GeneratorConfig.builder().objectOverride(classOf[Payment], card).build())),
      Card("4111")
    )
    val tuesday: Generator[Weekday] = () => Weekday.Tue
    val days = Rdg(GeneratorConfig.builder().objectOverride(classOf[Weekday], tuesday).build())
    assertEquals(rdg[Weekday](using days), Weekday.Tue)

    // A type override that fails keeps core's message.
    val broken: Generator[Payment] = () => throw new IllegalStateException("no payment")
    val message =
      failure(rdg[Payment](using Rdg(GeneratorConfig.builder().objectOverride(classOf[Payment], broken).build())))
    assert(message.contains("no payment") && !message.contains("is a trait or an abstract class"), message)
  }

  test("a subtype configured for a trait is built, and its own failure is core's, without the trait's way out") {
    import io.github.frikit.rdg.generator.GeneratorConfig
    import io.github.frikit.rdg.generator.`object`.exception.ObjectGenerationException
    val cards = Rdg(GeneratorConfig.builder().seed(1L).objectSubtype(classOf[Payment], classOf[Card]).build())
    assert(rdg[Payment](using cards).isInstanceOf[Card])
    assert(rdg[Holder](using cards).payment.isInstanceOf[Card], "a parameter of the trait's type is built too")
    val ambiguous =
      Rdg(GeneratorConfig.builder().seed(1L).objectSubtype(classOf[Payment], classOf[AmbiguousPay]).build())
    for (attempt <- List(() => rdg[Payment](using ambiguous), () => rdgList[Payment](2)(using ambiguous))) {
      val thrown = intercept[ObjectGenerationException](attempt())
      val message = failure(throw thrown)
      assertMentions(message, "io.github.frikit.rdg.scaladsl.AmbiguousPay")
      assert(!message.contains("nothing says which subclass"), message)
    }
  }

  test("a type override for a scalar root that fails keeps core's message") {
    import io.github.frikit.rdg.generator.{Generator, GeneratorConfig}
    val broken: Generator[String] = () => throw new IllegalStateException("no text")
    val message =
      failure(rdg[String](using Rdg(GeneratorConfig.builder().objectOverride(classOf[String], broken).build())))
    assert(message.contains("no text") && !message.contains("is core's object generation"), message)
  }

  test("rdgGenerator gives core's generator, whose failure for a root that core does not build is core's own") {
    import io.github.frikit.rdg.generator.`object`.exception.ObjectGenerationException
    val forTrait = intercept[ObjectGenerationException](rdgGenerator[Payment](using Rdg.seeded(1L)).sample)
    assert(forTrait.getMessage.contains("Could not construct type at 'Payment'"), forTrait.getMessage)
    intercept[ObjectGenerationException](rdgGenerator[String](using Rdg.seeded(1L)).sample)
    intercept[ObjectGenerationException](rdgGenerator[Weekday](using Rdg.seeded(1L)).sample)
    // A root whose class does not say what to generate fails before a generator is returned.
    for (
      attempt <- List(
        () => rdgGenerator[List[String]],
        () => rdgGenerator[Option[User]],
        () => rdgGenerator[Either[String, Int]]
      )
    )
      assertMentions(intercept[IllegalArgumentException](attempt()).getMessage, "rdg[A] sees only the class of A")
  }

  test("a sealed trait fails with core's message, since the JVM does not mark it sealed") {
    val message = failure(rdg[Holder])
    assert(!message.contains("Scala 3 enum"), message)
    assertMentions(message, "Unsupported type at 'Holder.payment'", "io.github.frikit.rdg.scaladsl.Payment")
    assertMentions(message, "No generator is registered")
  }

  test("an inner case class and several constructors name the limit") {
    assertMentions(failure(rdg[Inner]), "is an inner class", "Declare it at the top level or in an object")
    assertMentions(failure(rdg[Several]), "it has 2 constructors")
  }

  test("core alone builds a class that is not a case class, and fails on its Option, as on an Array[BigDecimal]") {
    assertMentions(failure(rdg[PlainClass]), "No generator is registered")
    assertMentions(failure(rdg[Amounts]), "unambiguous declared constructor")
  }
}
