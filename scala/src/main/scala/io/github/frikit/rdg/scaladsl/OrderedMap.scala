/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */

package io.github.frikit.rdg.scaladsl

import scala.collection.immutable.{AbstractMap, StrictOptimizedMapOps, VectorMap}
import scala.collection.mutable.Builder
import scala.collection.{MapFactory, MapFactoryDefaults}

/**
 * An immutable `Map` that iterates in insertion order and finds a key by its hash code. A generated `Map` is one.
 * It is a `VectorMap` that can be serialized, which the standard library's is not: a case class that holds a
 * generated `Map` stays serializable. What is derived from this map (`updated`, `removed`, `filter`, `map` and the
 * like) is such a map again, and it prints as `Map(...)`.
 *
 * It is serialized as itself, with its keys and its values in order as fields, and its index is built from them
 * when a map that was read back is first used, as [[OrderedSet]] does and for its reasons.
 */
@SerialVersionUID(1L)
private[scaladsl] final class OrderedMap[K, +V] private (@transient private var index: VectorMap[K, V])
    extends AbstractMap[K, V]
    with StrictOptimizedMapOps[K, V, OrderedMap, OrderedMap[K, V]]
    with MapFactoryDefaults[K, V, OrderedMap, Iterable]
    with Serializable {

  /** The keys and the values in order, in a map that was read from a stream; null in any other. */
  private var keysRead: Array[AnyRef] = null
  private var valuesRead: Array[AnyRef] = null

  /** The index; built again by each thread that finds none, which gives the same one. */
  private def entries: VectorMap[K, V] = {
    if (index == null)
      index = VectorMap.from(keysRead.iterator.zip(valuesRead.iterator)).asInstanceOf[VectorMap[K, V]]
    index
  }

  private def writeObject(out: java.io.ObjectOutputStream): Unit = {
    val fields = out.putFields()
    fields.put("keysRead", entries.keysIterator.toArray[Any])
    fields.put("valuesRead", entries.valuesIterator.toArray[Any])
    out.writeFields()
  }

  override def mapFactory: MapFactory[OrderedMap] = OrderedMap
  override def iterator: Iterator[(K, V)] = entries.iterator
  override def get(key: K): Option[V] = entries.get(key)
  override def size: Int = entries.size
  override def knownSize: Int = entries.size
  override def updated[V1 >: V](key: K, value: V1): OrderedMap[K, V1] = new OrderedMap(entries.updated(key, value))
  override def removed(key: K): OrderedMap[K, V] =
    if (entries.contains(key)) new OrderedMap(entries.removed(key)) else this
}

private[scaladsl] object OrderedMap extends MapFactory[OrderedMap] {

  override def empty[K, V]: OrderedMap[K, V] = new OrderedMap(VectorMap.empty)

  override def from[K, V](source: IterableOnce[(K, V)]): OrderedMap[K, V] = new OrderedMap(VectorMap.from(source))

  override def newBuilder[K, V]: Builder[(K, V), OrderedMap[K, V]] =
    VectorMap.newBuilder[K, V].mapResult(entries => new OrderedMap(entries))
}
