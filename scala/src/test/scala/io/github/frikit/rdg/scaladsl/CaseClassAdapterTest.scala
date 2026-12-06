/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */

package io.github.frikit.rdg.scaladsl

import io.github.frikit.rdg.generator.{Generator, GeneratorConfig}
import io.github.frikit.rdg.generator.`object`.{ObjectConstructionAdapter, ObjectGenerator}

import java.util.ServiceLoader
import scala.jdk.CollectionConverters.*

/** What the case class adapter builds: the Scala types it maps, defaults, exclusions, case objects and lazy vals. */
class CaseClassAdapterTest extends munit.FunSuite {

  private def session(seed: Long, tune: GeneratorConfig.Builder => GeneratorConfig.Builder = identity): Rdg =
    Rdg(tune(GeneratorConfig.builder().seed(seed)).build())

  private def constant[A](value: A): Generator[A] = () => value

  test("core finds the adapter as an ObjectConstructionAdapter service") {
    val adapters = ServiceLoader.load(classOf[ObjectConstructionAdapter]).asScala.map(_.getClass.getName).toList
    assert(adapters.contains("io.github.frikit.rdg.scaladsl.ScalaCaseClassAdapter"), adapters.toString)
  }

  test("the adapter claims concrete case classes outside the scala packages only") {
    val adapter = new ScalaCaseClassAdapter
    assert(adapter.supports(classOf[User]))
    assert(adapter.supports(Cash.getClass))
    assert(!adapter.supports(classOf[Payment]))
    assert(!adapter.supports(classOf[Some[?]]))
    assert(!adapter.supports(classOf[(String, String)]))
    assert(!adapter.supports(classOf[::[?]]))
    assert(!adapter.supports(classOf[java.util.ArrayList[?]]))
    assert(!adapter.supports(classOf[Product]))
  }

  test("parameters get core's name semantics, and @Fake on the field or on the parameter is honoured") {
    for (seed <- 1L to 30L) {
      given Rdg = session(seed)
      assert(rdg[User].email.contains("@"))
      val contact = rdg[Contact]
      assert(contact.reachAt.contains("@"), s"seed $seed: @(Fake @field)(\"email\") gave ${contact.reachAt}")
      assert(contact.onParameter.contains("@"), s"seed $seed: @Fake(\"email\") gave ${contact.onParameter}")
      assert(!contact.title.contains("@"), contact.title)
    }
  }

  test("Option, the Scala collections and the Scala numbers are generated and converted") {
    given Rdg = session(42L)
    val customers = rdgList[Customer](20)
    customers.foreach { customer =>
      assert(customer.tags.isInstanceOf[List[?]])
      assert(customer.visits.isInstanceOf[Vector[?]])
      assert(customer.history.forall(_.isInstanceOf[Address]))
      assert(customer.roles.isInstanceOf[Set[?]])
      assert(customer.scores.isInstanceOf[Map[?, ?]])
      assert(customer.nested.forall(_.isInstanceOf[Option[?]]))
      assert(customer.balance.isInstanceOf[BigDecimal])
      assert(customer.points.isInstanceOf[BigInt])
    }
    assert(customers.exists(_.nickname.isDefined), "the default empty probability gives Some")
    assert(customers.exists(_.address.exists(_.city.nonEmpty)))
    assert(customers.exists(_.tags.nonEmpty))
    assert(customers.exists(_.scores.nonEmpty))
    val inherited = rdg[Inherited]
    assert(inherited.names.isInstanceOf[List[?]] && inherited.labels.isInstanceOf[Set[?]])
    assert(inherited.index.isInstanceOf[Map[?, ?]])
  }

  test("Option follows objectOptionalEmptyProbability and a null Optional is None") {
    val empty = rdgList[Customer](5)(using session(3L, _.objectOptionalEmptyProbability(1.0)))
    assert(empty.forall(customer => customer.nickname.isEmpty && customer.address.isEmpty), empty.toString)
    // Core does not null an Optional member; a null that an override gives for it is None.
    val nulls = rdgList[OptionalTexts](5)(using session(3L, _.objectNullProbability(1.0)))
    assert(nulls.forall(value => value.nickname.nonEmpty && value.email.nonEmpty), nulls.toString)
    val nullOptional = session(3L, _.objectOverride(classOf[java.util.Optional[?]], constant(null)))
    assertEquals(rdg[Optionals](using nullOptional), Optionals(None, None))
  }

  test("objectNullProbability leaves no parameter that is not an Option null, and may leave a var or a Java field") {
    // Every parameter that is not an Option gets a value, one with a semantic name such as street included, also
    // inside an Option, whose content is a case class of its own.
    assertEquals(rdg[Nullable](using session(3L, _.objectNullProbability(1.0))), Nullable("FBdnrHD"))
    assertEquals(rdg[Address](using session(3L, _.objectNullProbability(1.0))), Address("9573 Union Xing", "Mobile"))
    assertEquals(
      rdg[Optionals](using session(3L, _.objectNullProbability(1.0))),
      Optionals(Some("EBFNBdnuZkmwbx"), Some(Address("1286 Maple Path", "Bloomington")))
    )
    // A collection, an Option inside one and a case class inside either are generated whole as well.
    for (seed <- 0L until 20L; probability <- List(0.5, 1.0)) {
      val customer = rdg[Customer](using session(seed, _.objectNullProbability(probability)))
      val addresses = customer.address.toList ++ customer.history
      assert(customer.firstName != null && customer.balance != null && customer.points != null, customer.toString)
      assert(addresses.forall(address => address.street != null && address.city != null), customer.toString)
    }
    // A var that core fills after construction, in the case class or a superclass, may hold null in Scala, and so
    // may a field of a Java class: the probability still reaches them.
    given Rdg = session(3L, _.objectNullProbability(1.0))
    assertEquals(rdg[Vars].label, null)
    val stateful = rdg[Stateful]
    assert(stateful.baseNote == null && stateful.traitNote == null, stateful.toString)
    val config = GeneratorConfig.builder().seed(3L).objectNullProbability(1.0).build()
    val bean = new ObjectGenerator(classOf[BeanBase], config).generate()
    assert(bean.getTitle == null && bean.open() == null && bean.secret() == null)
  }

  test("the adapter requires the parameters of its case classes that are not an Option, and nothing else") {
    val adapter = new ScalaCaseClassAdapter
    // The element is not read: the owner and the name find the parameter.
    def required(owner: Class[?], name: String) = adapter.requiresValue(owner, name, owner)
    assert(required(classOf[Address], "street") && required(classOf[Address], "city"))
    assert(required(classOf[Counter], "count"))
    assert(!required(classOf[Optionals], "first") && !required(classOf[Optionals], "second"))
    assert(!required(classOf[Address], "zip"), "no parameter of that name")
    assert(!required(classOf[Vars], "label"), "a var outside the constructor")
    assert(!required(classOf[Several], "label"), "a case class with two constructors, which the adapter refuses")
    assert(!required(classOf[WithBaseState], "baseNote"), "an abstract superclass")
    assert(!required(classOf[BeanBase], "title"), "a Java class")
    assert(!required(classOf[Some[?]], "value"), "a case class of the scala packages")
  }

  test("a case object is its one instance") {
    given Rdg = session(1L)
    assert(rdg[Cash.type] eq Cash)
    assert(rdg[Wallet].cash eq Cash)
    assert(new ObjectGenerator(Cash.getClass, GeneratorConfig.defaults()).generate() eq Cash)
  }

  test("a lazy val is computed from the constructed value and a var keeps its initial value") {
    given Rdg = session(11L)
    val cached = rdgList[Cached](5)
    cached.foreach { value =>
      assertEquals(value.doubled, value.seed.toString * 2)
      assertEquals(value.note, "initial")
    }
  }

  test("a parameter keeps its default unless an override names it, its type or the type it is generated as") {
    val plain = rdgList[WithDefaults](5)(using session(2L))
    assert(plain.forall(value => value.country == "Utopia" && value.retries == 3 && value.price == BigDecimal(0)))
    assert(plain.map(_.name).distinct.size == 5)

    val byName =
      rdg[WithDefaults](using session(2L, _.objectOverride(classOf[WithDefaults], "country", constant("Atlantis"))))
    assertEquals(byName.country, "Atlantis")
    assertEquals(byName.retries, 3)

    val byType = rdg[WithDefaults](using session(2L, _.objectOverride(classOf[Int], constant(9))))
    assertEquals(byType.retries, 9)
    assertEquals(byType.country, "Utopia")

    val byScalaType =
      rdg[WithDefaults](using session(2L, _.objectOverride(classOf[BigDecimal], constant(BigDecimal(5)))))
    assertEquals(byScalaType.price, BigDecimal(5))

    val javaPrice = new java.math.BigDecimal("12.50")
    val byJavaType =
      rdg[WithDefaults](using session(2L, _.objectOverride(classOf[java.math.BigDecimal], constant(javaPrice))))
    assertEquals(byJavaType.price, BigDecimal(javaPrice))

    val byPredicate = rdg[WithDefaults](
      using
      session(2L, _.objectOverride((field: java.lang.reflect.Field) => field.getName == "country", constant("Mu")))
    )
    assertEquals(byPredicate.country, "Mu")
  }

  test("a type override for a Scala type applies inside Option and the collections too") {
    val numbers = session(
      4L,
      _.collectionSize(2, 2)
        .objectOverride(classOf[BigDecimal], constant(BigDecimal(42)))
        .objectOverride(classOf[BigInt], constant(BigInt(7)))
    )
    val report = rdg[AmountReport](using numbers)
    assertEquals(report.single, BigDecimal(42))
    assertEquals(report.batch, List(BigDecimal(42), BigDecimal(42)))
    assertEquals(report.maybe, Some(BigDecimal(42)))
    assertEquals(report.counts.values.toList, List(BigInt(7), BigInt(7)))

    val inner = session(4L, _.collectionSize(2, 2).objectOverride(classOf[Option[?]], constant(Some("inner"))))
    assertEquals(rdg[OptionalTags](using inner).nested, List(Some("inner"), Some("inner")))
    val lists = session(4L, _.objectOverride(classOf[List[?]], constant(List("a", "b"))))
    assertEquals(rdg[MaybeTags](using lists).lists, Some(List("a", "b")))
    // A type that the module does not generate is generated inside a collection once a type override gives it.
    val square = session(4L, _.collectionSize(2, 2).objectOverride(classOf[Shape], constant(Shape.Square)))
    assertEquals(rdg[Shapes](using square).shapes, Vector(Shape.Square, Shape.Square))
  }

  test("an override for the Java collection gives the elements, which become the declared Scala type") {
    val javaList: Generator[java.util.List[?]] = () => java.util.List.of(new java.math.BigDecimal("12.00"))
    val both = session(
      4L,
      _.objectOverride(
        classOf[java.util.List[?]],
        javaList
      ).objectOverride(classOf[BigDecimal], constant(BigDecimal(7)))
    )
    val report = rdg[AmountReport](using both)
    // Read as a Scala BigDecimal: an element of another class would fail here, not at construction.
    assertEquals(report.batch.map(_.bigDecimal), List(new java.math.BigDecimal("12.00")))
    assertEquals(report.single, BigDecimal(7), "the parameter itself still takes the type override")

    val optionals: Generator[java.util.List[?]] = () => java.util.List.of(java.util.Optional.of("java"))
    val nested = session(
      4L,
      _.objectOverride(classOf[java.util.List[?]], optionals).objectOverride(classOf[Option[?]], constant(Some("x")))
    )
    assertEquals(rdg[OptionalTags](using nested).nested.map(_.map(_.length)), List(Some(4)))

    // A class without a Java counterpart is passed as the enclosing override gave it.
    val shapes: Generator[java.util.List[?]] = () => java.util.List.of(Shape.Square)
    val enums = session(
      4L,
      _.objectOverride(classOf[java.util.List[?]], shapes).objectOverride(classOf[Shape], constant(Shape.Square))
    )
    assertEquals(rdg[Shapes](using enums).shapes.map(_.ordinal), Vector(Shape.Square.ordinal))
  }

  test("a null that a type override gives for an Option inside a collection is None, and for another class fails") {
    val noOption = session(4L, _.collectionSize(2, 2).objectOverride(classOf[Option[?]], constant(null)))
    assertEquals(rdg[OptionalTags](using noOption).nested, List(None, None))
    val noShape = session(4L, _.collectionSize(2, 2).objectOverride(classOf[Shape], constant(null)))
    val failure = messages(intercept[Exception](rdg[Shapes](using noShape)))
    assert(failure.contains("An element of parameter 'shapes'") && failure.contains("resolved to null"), failure)
  }

  test("an override of an Option or a collection parameter gives the Scala value as it is") {
    val config = session(
      4L,
      _.objectOverride(classOf[Customer], "nickname", constant(Some("Ada")))
        .objectOverride(classOf[Customer], "tags", constant(List("a", "b")))
    )
    val customer = rdg[Customer](using config)
    assertEquals(customer.nickname, Some("Ada"))
    assertEquals(customer.tags, List("a", "b"))
    val primitive =
      rdg[Primitives](using session(4L, _.objectOverride(classOf[Primitives], "maybe", constant(Some(3)))))
    assertEquals(primitive.maybe, Some(3))
  }

  test("an excluded parameter takes its default, else None for an Option, else fails") {
    val failure = intercept[Exception](
      rdg[Excludable](using session(6L, _.objectExcludeField("required")))
    )
    assert(messages(failure).contains("Excluded parameter 'required'"), messages(failure))
    val excluded = rdg[Excludable](
      using session(6L, _.objectExcludeField("comment").objectExcludeField("kept"))
    )
    assertEquals(excluded.comment, None)
    assertEquals(excluded.kept, "kept")
    val overridden = rdg[Excludable](
      using session(6L, _.objectExcludeField("kept").objectOverride(classOf[Excludable], "kept", constant("ruled")))
    )
    assertEquals(overridden.kept, "kept", "an exclusion wins over an override")
  }

  test("a second parameter list, a case class in an object and an encoded name are built") {
    given Rdg = session(8L)
    val two = rdg[TwoLists]
    assert(two.first.nonEmpty && two.second.nonEmpty)
    val nested = rdg[Outer.Nested]
    assertEquals(nested.size, 7)
    assert(rdg[`Encoded-Name`].`first-name`.nonEmpty)
  }

  test("an exception of the constructor is reported with the class") {
    val failure = intercept[Exception](rdg[Validated](using session(1L)))
    assert(
      messages(failure).contains("The constructor of io.github.frikit.rdg.scaladsl.Validated rejected"),
      messages(failure)
    )
    assert(messages(failure).contains("code must be longer than 1000 characters"), messages(failure))
  }

  private def messages(failure: Throwable): String =
    Iterator.iterate(failure)(_.getCause).takeWhile(_ != null).map(_.getMessage).mkString(" <- ")
}
