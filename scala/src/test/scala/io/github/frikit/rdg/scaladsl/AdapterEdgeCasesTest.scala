/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */

package io.github.frikit.rdg.scaladsl

import io.github.frikit.rdg.generator.{Generator, GeneratorConfig}

final case class Tags(values: List[String])
final case class Arrays(names: Array[String], lists: Array[java.util.List[String]])
final case class JavaCollections(names: java.util.List[String])
final case class Bounded(addresses: List[? <: Address])
final case class GenericList[T](values: List[T])

class Animal {
  var label: String = ""
}
final class Dog extends Animal {
  def bark: String = "woof"
}
final case class Kennel[A <: Animal](pack: java.util.List[A])
final case class Crate[A <: Animal](animals: Array[A])
final case class Pen[A <: Animal](animals: java.util.List[? <: A])
final case class Feeder[A <: Animal](animals: java.util.function.Consumer[? >: A])
final case class Yard[A <: Animal](runs: java.util.Map[String, java.util.List[Array[A]]])
final case class Shelter(pack: java.util.List[Dog], rows: Array[java.util.List[Dog]])

object Local {

  /** A case class declared inside a method: the class file has no getter of its default. */
  def defaultsClass(): Class[?] = {
    final case class LocalDefaults(label: String, size: Int = 4)
    classOf[LocalDefaults]
  }
}

/** Nulls from overrides, arrays, classes without parameter names, local case classes, and the Java types built. */
class AdapterEdgeCasesTest extends munit.FunSuite {

  private def session(tune: GeneratorConfig.Builder => GeneratorConfig.Builder): Rdg =
    Rdg(tune(GeneratorConfig.builder().seed(1L)).build())

  private def nothing[A]: Generator[A] = () => null.asInstanceOf[A]

  private def messages(failure: Throwable): String =
    Iterator.iterate(failure)(_.getCause).takeWhile(_ != null).map(_.getMessage).mkString(" <- ")

  test("a null that an override gives fails for the parameter, and for an element of a collection") {
    val parameter = intercept[Exception](rdg[User](using session(_.objectOverride(classOf[User], "name", nothing))))
    assert(messages(parameter).contains("parameter 'name' of io.github.frikit.rdg.scaladsl.User resolved to null"))
    val element = intercept[Exception](rdg[Tags](using session(_.objectOverride(classOf[String], nothing[String]))))
    assert(messages(element).contains("An element of parameter 'values'"), messages(element))
  }

  test("a default and the content of a field override's value are the caller's, and are passed as they are") {
    assertEquals(rdg[NullDefault](using Rdg.seeded(1L)), NullDefault(null, null))
    val withNull: Generator[List[String]] = () => List("good", null)
    val tags = rdg[Tags](using session(_.objectOverride(classOf[Tags], "values", withNull)))
    assertEquals(tags.values, List("good", null))
  }

  test("a null that a field override gives for an Option parameter is None") {
    val optionals = rdg[Optionals](using session(_.objectOverride(classOf[Optionals], "first", nothing)))
    assertEquals(optionals.first, None)
  }

  test("core resolves arrays, generic ones included") {
    val arrays = rdg[Arrays](using Rdg.seeded(1L))
    assert(arrays.names.nonEmpty && arrays.lists.forall(_.isInstanceOf[java.util.List[?]]))
  }

  test("a Java collection goes to core as it is, and a bounded type argument is its bound") {
    given Rdg = Rdg.seeded(2L)
    assert(rdg[JavaCollections].names.isInstanceOf[java.util.List[?]])
    assert(rdgList[Bounded](3).forall(_.addresses.forall(_.isInstanceOf[Address])))
  }

  test("a type parameter inside a collection names the limit") {
    val failure = intercept[Exception](rdg[GenericList[String]](using Rdg.seeded(2L)))
    assert(messages(failure).contains("generic case classes are not supported"), messages(failure))
  }

  test("a type parameter inside a Java collection, an array or a wildcard names the limit") {
    given Rdg = Rdg.seeded(2L)
    def limit(body: => Any): String = messages(intercept[Exception](body))
    val kennel = limit(rdg[Kennel[Dog]])
    assert(kennel.contains("parameter 'pack' of io.github.frikit.rdg.scaladsl.Kennel"), kennel)
    assert(kennel.contains("generic case classes are not supported"), kennel)
    assert(limit(rdg[Crate[Dog]]).contains("parameter 'animals' of io.github.frikit.rdg.scaladsl.Crate"))
    assert(limit(rdg[Pen[Dog]]).contains("parameter 'animals' of io.github.frikit.rdg.scaladsl.Pen"))
    assert(limit(rdg[Feeder[Dog]]).contains("parameter 'animals' of io.github.frikit.rdg.scaladsl.Feeder"))
    assert(limit(rdg[Yard[Dog]]).contains("parameter 'runs' of io.github.frikit.rdg.scaladsl.Yard"))
  }

  test("a field override is the way out for a type parameter inside a Java collection") {
    val dogs: Generator[java.util.List[Dog]] = () => java.util.List.of(new Dog)
    val kennel = rdg[Kennel[Dog]](using session(_.objectOverride(classOf[Kennel[?]], "pack", dogs)))
    assertEquals(kennel.pack.get(0).bark, "woof")
  }

  test("a Java collection or an array of a concrete class goes to core as before") {
    val shelter = rdg[Shelter](using Rdg.seeded(2L))
    assert(shelter.pack.size > 0 && shelter.rows.length > 0)
    shelter.pack.forEach(dog => assertEquals(dog.bark, "woof"))
    shelter.rows.foreach(_.forEach(dog => assertEquals(dog.bark, "woof")))
  }

  test("a Product compiled without parameter names fails clearly") {
    val failure = intercept[Exception](rdg[NamelessProduct](using Rdg.seeded(1L)))
    assert(messages(failure).contains("compiled without parameter names"), messages(failure))
  }

  test("a case class declared inside a method has its defaults generated, since no getter of them exists") {
    val generated = rdgGenerator(using Rdg.seeded(1L))(using scala.reflect.ClassTag(Local.defaultsClass()))
    val sizes = List.fill(5)(generated.generate().asInstanceOf[Product].productElement(1))
    assert(sizes.exists(_ != 4), sizes.toString)
  }

  test("the Java types built for core equal the JDK's reflected types of the same structure") {
    val reflected = classOf[JavaTypes].getDeclaredField("names").getGenericType
    val built = new JavaParameterizedType(classOf[java.util.List[?]], Array(classOf[String]))
    assertEquals(built, reflected)
    assertEquals(reflected, built)
    assertEquals(built.hashCode, reflected.hashCode)
    assertEquals(built.toString, "java.util.List<java.lang.String>")
    assertEquals(built.getOwnerType, null)
    assertNotEquals(built, new JavaParameterizedType(classOf[java.util.List[?]], Array(classOf[Integer])))
    assertNotEquals(built: Any, "java.util.List<java.lang.String>")
    val entry = new JavaParameterizedType(classOf[java.util.Map.Entry[?, ?]], Array(classOf[String], classOf[String]))
    assertEquals(entry.getOwnerType, classOf[java.util.Map[?, ?]])
  }
}
