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
 * It is serialized as itself, with its elements in order as a field, since a `VectorMap` is not serializable. No
 * other object stands in for it in the stream, so an element that refers to the set it is in is read back with
 * that reference. And it reads nothing itself: the index is built from the elements when the set is first used,
 * so no element is hashed while the objects around it are still being read, and the classes of the elements are
 * found as those of any field are, not through the class loader of this module.
 */
@SerialVersionUID(1L)
private[scaladsl] final class OrderedSet[A] private (@transient private var index: VectorMap[A, Unit])
    extends AbstractSet[A]
    with StrictOptimizedSetOps[A, OrderedSet, OrderedSet[A]]
    with IterableFactoryDefaults[A, OrderedSet]
    with Serializable {

  /** The elements in order, in a set that was read from a stream; null in any other. */
  private var elements: Array[AnyRef] = null

  /** The index; built again by each thread that finds none, which gives the same one. */
  private def entries: VectorMap[A, Unit] = {
    if (index == null) index = VectorMap.from(elements.iterator.map(element => element.asInstanceOf[A] -> (())))
    index
  }

  private def writeObject(out: java.io.ObjectOutputStream): Unit = {
    out.putFields().put("elements", entries.keysIterator.toArray[Any])
    out.writeFields()
  }

  override def iterableFactory: IterableFactory[OrderedSet] = OrderedSet
  override def iterator: Iterator[A] = entries.keysIterator
  override def contains(element: A): Boolean = entries.contains(element)
  override def size: Int = entries.size
  override def knownSize: Int = entries.size
  override def incl(element: A): OrderedSet[A] =
    if (entries.contains(element)) this else new OrderedSet(entries.updated(element, ()))
  override def excl(element: A): OrderedSet[A] =
    if (entries.contains(element)) new OrderedSet(entries.removed(element)) else this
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
}
