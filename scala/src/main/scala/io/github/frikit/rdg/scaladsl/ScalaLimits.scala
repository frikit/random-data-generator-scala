/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */

package io.github.frikit.rdg.scaladsl

import java.lang.reflect.Type

/** The messages of the shapes that this version does not generate, each naming the limit and the way out. */
private[scaladsl] object ScalaLimits {

  private val overrideHint = "give the parameter a field override that returns a value of its declared type, " +
    "GeneratorConfig.builder().objectOverride(classOf[Owner], \"name\", generator)"

  /** Why `rdg[A]` cannot generate the class `type`, which is all that its `ClassTag` carries. */
  def rootProblem(`type`: Class[?]): Option[String] = {
    val name = `type`.getName
    if (classOf[Option[?]].isAssignableFrom(`type`))
      Some(
        s"rdg[A] sees only the class of A, $name, so rdg[Option[X]] cannot know X. " +
          "Generate the value with rdg[X] and wrap it in Some, or several with rdgList[X](n)."
      )
    else if (classOf[scala.collection.IterableOnce[?]].isAssignableFrom(`type`))
      Some(
        s"rdg[A] sees only the class of A, $name, so rdg[List[X]] and other collections cannot know X. " +
          "Use rdgList[X](n) for a List of n values, or generate a case class that holds the collection."
      )
    else if (classOf[Either[?, ?]].isAssignableFrom(`type`) || isTuple(`type`))
      Some(
        s"rdg[A] sees only the class of A, $name, so tuples and Either cannot know their type arguments. " +
          "Generate each value with rdg[X], or a case class that holds them."
      )
    else None
  }

  /** A tuple class: `scala.Tuple1` to `scala.Tuple22`, or the larger tuples' `scala.runtime.TupleXXL`. */
  def isTuple(`type`: Class[?]): Boolean =
    `type`.getName.matches("scala\\.Tuple\\d+(\\$.*)?") || `type`.getName == "scala.runtime.TupleXXL"

  private def parameter(owner: Class[?], name: String): String = s"parameter '$name' of ${owner.getName}"

  def erasedTypeArgument(owner: Class[?], name: String, declared: Type): String =
    s"Cannot generate ${parameter(owner, name)}: its type ${declared.getTypeName} has a type argument that the class " +
      "file records as Object, as Scala does for a primitive type argument (Option[Int], List[Long], " +
      "Map[String, Double]) and for Any, so it does not say what to generate. Declare it with the boxed Java type, " +
      s"such as Option[java.lang.Integer] or List[java.lang.Long], or $overrideHint."

  def generic(owner: Class[?], name: String, declared: Type): String =
    s"Cannot generate ${parameter(owner, name)}: its type ${declared.getTypeName} needs a type argument at run " +
      "time, and generic case classes are not supported in this version, because core passes the adapter only a " +
      s"class. Use a case class without type parameters, or $overrideHint."

  def tuple(owner: Class[?], name: String, declared: Type): String =
    s"Cannot generate ${parameter(owner, name)}: its type ${declared.getTypeName} is a tuple, and tuples are not " +
      s"supported in this version. Use a case class, or $overrideHint."

  def either(owner: Class[?], name: String, declared: Type): String =
    s"Cannot generate ${parameter(owner, name)}: its type ${declared.getTypeName} is an Either, which is not " +
      s"supported in this version. Use a case class or an Option, or $overrideHint."

  def enumType(owner: Class[?], name: String, declared: Type): String =
    s"Cannot generate ${parameter(owner, name)}: its type ${declared.getTypeName} is a Scala 3 enum, and enums are " +
      s"not supported in this version; $overrideHint."

  /** A Scala 3 enum itself, which compiles to an abstract class; one that extends `java.lang.Enum` is a JVM enum. */
  def isEnumRoot(`type`: Class[?]): Boolean =
    classOf[scala.reflect.Enum].isAssignableFrom(`type`) && !`type`.isEnum &&
      java.lang.reflect.Modifier.isAbstract(`type`.getModifiers)

  def enumRoot(`type`: Class[?]): String =
    s"rdg[A] cannot generate ${`type`.getName}: it is a Scala 3 enum, and enums are not supported in this version. " +
      "Register a type override that picks a case, GeneratorConfig.builder().objectOverride(classOf[" +
      s"${`type`.getSimpleName}], generator)."

  /** A root without a constructor to call: a trait, an abstract class, or a JVM enum, which core generates as a field only. */
  def isAbstractRoot(`type`: Class[?]): Boolean =
    `type`.isEnum || `type`.isInterface || java.lang.reflect.Modifier.isAbstract(`type`.getModifiers)

  def abstractRoot(`type`: Class[?]): String = {
    val reason =
      if (`type`.isEnum)
        "it is an enum, which core generates as a field and not as a root value. Generate a case class that holds it"
      else
        "it is a trait or an abstract class, and nothing says which subclass to build (the JVM does not mark a " +
          "sealed trait). Generate one of its case classes, name the subclass to build, " +
          s"GeneratorConfig.builder().objectSubtype(classOf[${`type`.getSimpleName}], classOf[<subclass>])"
    s"rdg[A] cannot generate ${`type`.getName}: $reason, or register a type override that picks a value, " +
      s"GeneratorConfig.builder().objectOverride(classOf[${`type`.getSimpleName}], generator)."
  }

  def enumCase(owner: Class[?]): String =
    s"Cannot generate ${owner.getName}: it is a case of a Scala 3 enum, and enums are not supported in this version. " +
      "Use a case class, or register a type override for it (GeneratorConfig.builder().objectOverride(type, generator))."

  def collection(owner: Class[?], name: String, declared: Type): String =
    s"Cannot generate ${parameter(owner, name)}: its type ${declared.getTypeName} is a Scala collection that this " +
      "version does not map; it maps List, Vector, Seq, Set and Map, immutable or scala.collection. " +
      s"Use one of them, or $overrideHint."

  def lostEntries(owner: Class[?], name: String, generated: Int, kept: Int): String =
    s"Cannot generate ${parameter(owner, name)}: core generated $generated distinct entries for a Set or a Map of " +
      s"it, but only $kept are distinct as the Scala values they are converted to, as the Java decimals 1.0 and " +
      "1.00 are one Scala BigDecimal, so the collection would be smaller than the size that was asked for. Generate " +
      "entries that differ as Scala values, declare the Java type, such as Set[java.math.BigDecimal], or " +
      s"$overrideHint."

  def usingParameter(owner: Class[?], name: String, raw: Class[?]): String =
    s"Cannot generate ${parameter(owner, name)}: it is no field of the case class, so it belongs to a later " +
      s"parameter list, and its type ${raw.getName} is a trait or an abstract class, as a using parameter's " +
      s"usually is. This module generates a later parameter list like the first and never looks up a given instance, " +
      s"and core cannot generate a trait; $overrideHint."

  def excludedRequired(owner: Class[?], name: String): String =
    s"Excluded ${parameter(owner, name)} has no default value and is not an Option, so it still needs a value. " +
      "Remove the exclusion, or give the parameter a default."

  private val nullCauses = "Core gives null for a nested object past objectMaxDepth (5 levels by default), for " +
    "objectNullProbability above 0, where an override gives null, and to cut a cycle through a class that is not a " +
    "case class, such as a Java bean that holds the case class being built."

  def nullValue(owner: Class[?], name: String): String =
    s"The ${parameter(owner, name)} resolved to null, which only an Option takes (as None): this module passes no " +
      s"null to a case class. $nullCauses Raise objectMaxDepth for case classes nested deeper, lower " +
      "objectNullProbability, break such a cycle with a default or a field override, or declare the parameter as an " +
      "Option."

  def nullElement(owner: Class[?], name: String): String =
    s"An element of ${parameter(owner, name)} resolved to null, which a Scala collection of this module never " +
      s"holds. $nullCauses Raise objectMaxDepth, lower objectNullProbability, break such a cycle with a default or a " +
      "field override, or use a collection of Options."

  private val recursionLimit = "Recursive case classes, directly or through an Option, a collection or an array, " +
    "are not supported in this version: core would cut the cycle where the class comes round again, with null or " +
    "an empty collection, so the value would stop one level down."

  def recursive(owner: Class[?], name: String, declared: Type, cycle: List[Class[?]], path: String): String =
    s"Cannot generate ${parameter(owner, name)} (at $path.$name): its type ${declared.getTypeName} contains " +
      s"${cycle.head.getName}, which is being built, so the case class contains itself " +
      s"(${cycle.map(_.getSimpleName).mkString(" -> ")}). $recursionLimit Give the parameter a default, such as Nil " +
      "or None, which is kept, or a field override that returns a value of its declared type, " +
      "GeneratorConfig.builder().objectOverride(classOf[Owner], \"name\", generator)."

  def noNames(owner: Class[?]): String =
    s"Cannot build ${owner.getName}: its constructor was compiled without parameter names (MethodParameters), " +
      "which the Scala 3 compiler writes. This module supports case classes compiled by Scala 3."

  def constructors(owner: Class[?], count: Int): String =
    s"Cannot build ${owner.getName}: it has $count constructors, and this version builds a case class through its " +
      "only constructor."

  def sameName(owner: Class[?], name: String, declaring: List[Class[?]]): String =
    s"Cannot build ${owner.getName}: ${declaring.map(_.getName).mkString(" and ")} each declare a field '$name', " +
      "and they do not get the same treatment: one is its class's own state, which is left as the class set it, " +
      "and the other a property, which is filled; or both are private and one setter stands for both. Core tells " +
      "the fields of an object apart by their names only, so it would fill both or neither. Rename one of the fields."

  def innerClass(owner: Class[?]): String =
    s"Cannot build ${owner.getName}: it is an inner class, whose constructor needs an instance of the enclosing " +
      "class. Declare it at the top level or in an object."

  def overrideType(owner: Class[?], name: String, raw: Class[?], value: Object): String =
    s"The override for ${parameter(owner, name)} gave a ${value.getClass.getName}, but the parameter is a " +
      s"${raw.getName}: an override gives a value of the parameter's declared Scala type, such as Some(value) for an " +
      "Option or a List for a List."

  /** A root class that core's object generation does not build: a primitive, an array, or a JDK class. */
  def isScalarRoot(`type`: Class[?]): Boolean =
    `type`.isPrimitive || `type`.isArray || `type`.getName.startsWith("java.") || `type`.getName.startsWith("javax.")

  def scalarRoot(`type`: Class[?]): String =
    s"rdg[A] is core's object generation, which does not build ${`type`.getTypeName} as a root value without a type " +
      "override. For single values use core's generators with the session's configuration, such as " +
      "Generators.ofEmail(session.config), or generate a case class that holds the value."

  def rejected(owner: Class[?], cause: Throwable): String =
    s"The constructor of ${owner.getName} rejected the generated arguments: ${cause}. Constrain the parameter it " +
      "checks, with a constraint annotation or a field override."
}
