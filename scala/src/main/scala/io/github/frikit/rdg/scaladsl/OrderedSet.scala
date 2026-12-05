/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */

package io.github.frikit.rdg.scaladsl

import scala.collection.immutable.{AbstractSet, StrictOptimizedSetOps, VectorMap}
import scala.collection.mutable.{Builder, ImmutableBuilder}
import scala.collection.{IterableFactory, IterableFactoryDefaults}

/**
 * An immutable `Set` that iterates in insertion order and finds an element by its hash code: the keys of a
 * `VectorMap`. A generated `Set` is one. The standard library's `ListSet` keeps the order as well, but compares a
 * new element with every element it holds, so building one of n elements takes n²/2 comparisons; and the `keySet`
 * of a `VectorMap` gives a hash-ordered set as soon as an element is added or it is serialized. What is derived
 * from this set (`+`, `-`, `filter`, `map` and the like) is such a set again, and it prints as `Set(...)`.
 *
 * It is serialized as its elements in order, since a `VectorMap` is not serializable, and through a class of its
 * own: the standard library's proxy for a collection reads the collection's factory with the class loader of the
 * Scala library, which does not see this module where the two are loaded apart, as in the tests of an sbt build.
 */
private[scaladsl] final class OrderedSet[A] private (entries: VectorMap[A, Unit])
    extends AbstractSet[A]
    with StrictOptimizedSetOps[A, OrderedSet, OrderedSet[A]]
    with IterableFactoryDefaults[A, OrderedSet]
    with Serializable {

  override def iterableFactory: IterableFactory[OrderedSet] = OrderedSet
  override def iterator: Iterator[A] = entries.keysIterator
  override def contains(element: A): Boolean = entries.contains(element)
  override def size: Int = entries.size
  override def knownSize: Int = entries.size
  override def incl(element: A): OrderedSet[A] =
    if (entries.contains(element)) this else new OrderedSet(entries.updated(element, ()))
  override def excl(element: A): OrderedSet[A] =
    if (entries.contains(element)) new OrderedSet(entries.removed(element)) else this

  private def writeReplace(): AnyRef = new OrderedSet.Serialized(entries.keysIterator.toArray[Any])
}

private[scaladsl] object OrderedSet extends IterableFactory[OrderedSet] {

  override def empty[A]: OrderedSet[A] = new OrderedSet(VectorMap.empty)

  override def from[A](source: IterableOnce[A]): OrderedSet[A] =
    new OrderedSet(VectorMap.from(source.iterator.map(element => element -> (()))))

  override def newBuilder[A]: Builder[A, OrderedSet[A]] = new ImmutableBuilder[A, OrderedSet[A]](empty) {
    override def addOne(element: A): this.type = {
      elems = elems.incl(element)
      this
    }
  }

  /** The serialized form of an [[OrderedSet]]: its elements, in order. */
  @SerialVersionUID(1L)
  private final class Serialized(elements: Array[Any]) extends Serializable {
    private def readResolve(): AnyRef = OrderedSet.from(elements)
  }
}
