/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */

package io.github.frikit.rdg.scaladsl

import io.github.frikit.rdg.generator.Generator
import io.github.frikit.rdg.generator.`object`.exception.ObjectGenerationException
import io.github.frikit.rdg.generator.failure.GenerationFailureCategory

import scala.jdk.CollectionConverters.*
import scala.reflect.ClassTag

// The definitions in this file compile to the class RdgSyntax$package: its name is binary API.

/**
 * A value of `A` from the given session, or from a new unseeded one when no `Rdg` is given.
 *
 * `A` is known only by its class, so `rdg[List[User]]` and `rdg[Option[User]]` fail: use [[rdgList]] for a list.
 * Case classes are built through their constructor; the README lists what is supported. A scalar, a JDK class or an
 * array as `A` fails with a pointer to core's generators, and a trait, an abstract class or an enum as `A` fails
 * too, unless a type override for it is registered (or, for a trait or an abstract class, `objectSubtype` names
 * the subclass to build).
 */
def rdg[A](using session: Rdg = Rdg.unseeded())(using tag: ClassTag[A]): A =
  explained(runtimeClass(tag))(session.objectGenerator(runtimeClass(tag)).generate())

/** `count` values of `A` from the session's generator for `A`, which then continues after them. */
def rdgList[A](count: Int)(using session: Rdg = Rdg.unseeded())(using tag: ClassTag[A]): List[A] =
  explained(runtimeClass(tag))(session.objectGenerator(runtimeClass(tag)).generateList(count).asScala.toList)

/**
 * Core's failure for a root that it does not build, explained with the way out: a `String` or another scalar, a
 * Scala 3 enum, a trait, an abstract class and a JVM enum. Only a failure that core reports for the root itself is
 * explained: one for a subclass that `objectSubtype` names, and one of a type override, keep core's own message.
 */
private def explained[R](`type`: Class[?])(body: => R): R =
  try ScalaCaseClassAdapter.rootGeneration(body)
  catch {
    case failure: ObjectGenerationException if ofRoot(failure, `type`) && ScalaLimits.isScalarRoot(`type`) =>
      throw new IllegalArgumentException(ScalaLimits.scalarRoot(`type`), failure)
    case failure: ObjectGenerationException if ofRoot(failure, `type`) && ScalaLimits.isEnumRoot(`type`) =>
      throw new IllegalArgumentException(ScalaLimits.enumRoot(`type`), failure)
    case failure: ObjectGenerationException if ofRoot(failure, `type`) && ScalaLimits.isAbstractRoot(`type`) =>
      throw new IllegalArgumentException(ScalaLimits.abstractRoot(`type`), failure)
  }

/** Whether core failed to build `type` itself, and not a subclass of it or through a type override for it. */
private def ofRoot(failure: ObjectGenerationException, `type`: Class[?]): Boolean =
  failure.getContext
    .filter(context => context.ownerType == `type` && context.category != GenerationFailureCategory.CUSTOM_GENERATOR)
    .isPresent

/**
 * The session's generator for `A`: the one that `rdg[A]` and `rdgList[A]` draw from with this session, so the three
 * share one stream. As with `rdg[A]`, an `A` whose class does not say what to generate, a Scala collection, an
 * `Option`, a tuple or an `Either`, fails here with this module's `IllegalArgumentException` before a generator is
 * returned. The generator it returns is core's as it is: a failure that it raises when it generates, for an `A`
 * that core does not build, is core's own, without the way out that `rdg[A]` and `rdgList[A]` add.
 */
def rdgGenerator[A](using session: Rdg = Rdg.unseeded())(using tag: ClassTag[A]): Generator[A] =
  session.objectGenerator(runtimeClass(tag))

private def runtimeClass[A](tag: ClassTag[A]): Class[A] = tag.runtimeClass.asInstanceOf[Class[A]]

extension [A](generator: Generator[A]) {

  /** One value: `generator.generate()`. */
  def sample: A = ScalaCaseClassAdapter.rootGeneration(generator.generate())

  /** The next `count` values as a `List`. */
  def take(count: Int): List[A] = ScalaCaseClassAdapter.rootGeneration(generator.generateList(count).asScala.toList)

  /** The generator's values as a lazy, infinite list; each element is generated when it is first read. */
  def lazyList: LazyList[A] = LazyList.continually(ScalaCaseClassAdapter.rootGeneration(generator.generate()))
}
