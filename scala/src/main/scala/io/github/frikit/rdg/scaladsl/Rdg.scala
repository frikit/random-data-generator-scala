/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */

package io.github.frikit.rdg.scaladsl

import io.github.frikit.rdg.generator.GeneratorConfig
import io.github.frikit.rdg.generator.`object`.ObjectGenerator

import java.util.Objects
import scala.collection.mutable

/**
 * A generation session: a core `GeneratorConfig` and one core `ObjectGenerator` per class, created on first use.
 *
 * Every [[rdg]], [[rdgList]] and [[rdgGenerator]] call that takes this session draws from the same generator for its
 * class, so repeated calls continue one stream: with a seeded session, the second `rdg[User]` is another user, and
 * the whole sequence repeats with the same seed. The first value a session gives for a class is the first value of
 * `new ObjectGenerator(classOf[A], config)`.
 *
 * Make a session the given one to seed every call in scope:
 * {{{
 * given Rdg = Rdg.seeded(42L)
 * val user = rdg[User]
 * }}}
 *
 * A session is not thread-safe: use one per thread, as the test integrations do with one per test.
 */
final class Rdg private (configuration: GeneratorConfig) {

  private val generators = mutable.HashMap.empty[Class[?], ObjectGenerator[?]]

  /** The core configuration of this session; pass it to core's generators to draw from the same settings. */
  def config: GeneratorConfig = configuration

  /** The session's generator for `type`, created on first use; fails for a type that `rdg[A]` cannot describe. */
  private[scaladsl] def objectGenerator[A](`type`: Class[A]): ObjectGenerator[A] = {
    ScalaLimits.rootProblem(`type`).foreach(problem => throw new IllegalArgumentException(problem))
    generators
      .getOrElseUpdate(`type`, new ObjectGenerator(`type`, configuration))
      .asInstanceOf[ObjectGenerator[A]]
  }

  override def toString: String = {
    val seed = configuration.getSeed
    if (seed.isPresent) s"Rdg(seed ${seed.getAsLong})" else "Rdg(unseeded)"
  }
}

/** Builds sessions. */
object Rdg {

  /** A session over `config`, which keeps every setting of it, its seed included. */
  def apply(config: GeneratorConfig): Rdg = new Rdg(Objects.requireNonNull(config, "config must not be null"))

  /** A session seeded with `seed` and core's default settings. */
  def seeded(seed: Long): Rdg = Rdg(GeneratorConfig.builder().seed(seed).build())

  /** A session seeded with core's text seed `seed` (`GeneratorConfig.Builder.seed(String)`), and default settings. */
  def seeded(seed: String): Rdg = Rdg(GeneratorConfig.builder().seed(seed).build())

  /** An unseeded session with core's default settings: every run gives other values. */
  def unseeded(): Rdg = Rdg(GeneratorConfig.defaults())
}
