/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */

package io.github.frikit.rdg.scaladsl

import io.github.frikit.rdg.generator.{Generator, GeneratorConfig}

import java.util.IdentityHashMap
import scala.concurrent.duration.*
import scala.concurrent.{Await, ExecutionContext, Future}
import scala.util.{Failure, Success, Try}

/**
 * A case class that contains itself is refused before core is asked. The pinned core would cut the cycle where the
 * class comes round again, so the value would stop one level down; an earlier core reused instances it had already
 * built, which gave towers of shared instances: up to 54 million nodes for a Tree, and rdg[Forest] did not finish
 * for some seeds. The surveys below require the recursion message for every seed, so neither kind of value passes.
 */
class RecursionTest extends munit.FunSuite {

  private def messages(failure: Throwable): String =
    Iterator.iterate(failure)(_.getCause).takeWhile(_ != null).map(_.getMessage).mkString(" <- ")

  /** Nodes as a tree, with a memo per instance, so a tower of shared instances is counted without walking it. */
  private def nodes[A <: AnyRef](root: A)(children: A => Iterable[A]): BigInt = {
    val memo = new IdentityHashMap[A, BigInt]()
    def size(node: A): BigInt = Option(memo.get(node)).getOrElse {
      val computed = children(node).foldLeft(BigInt(1))((sum, child) => sum + size(child))
      memo.put(node, computed)
      computed
    }
    size(root)
  }

  /**
   * For seeds 1 to 300, within a time limit: each call fails with the recursion message, or builds a value under
   * 10,000 nodes as a tree. Returns how many calls failed.
   */
  private def survey[A <: AnyRef](generate: Long => A)(children: A => Iterable[A]): Int = {
    val run = Future {
      (1L to 300L).map { seed =>
        Try(generate(seed)) match {
          case Failure(failure) =>
            assert(messages(failure).contains("so the case class contains itself"), s"seed $seed: ${messages(failure)}")
            1
          case Success(value) =>
            val size = nodes(value)(children)
            assert(size <= 10000, s"seed $seed: $size nodes as a tree")
            0
        }
      }.sum
    }(ExecutionContext.global)
    Await.result(run, 60.seconds)
  }

  test("Tree, Forest and Org fail fast with the recursion message for seeds 1 to 300") {
    assertEquals(survey(seed => rdg[Tree](using Rdg.seeded(seed)))(_.children), 300)
    val forest = survey(seed => rdg[Forest](using Rdg.seeded(seed)): AnyRef) {
      case forest: Forest => forest.trees ++ forest.kinds
      case tree: Tree => tree.children
      case _ => Nil
    }
    assertEquals(forest, 300)
    assertEquals(survey(seed => rdg[Org](using Rdg.seeded(seed)))(org => org.parent.toList ++ org.units.values), 300)
  }

  test("the message names the case class, the parameter, the path and the cycle") {
    val tree = messages(intercept[Exception](rdg[Forest](using Rdg.seeded(1L))))
    assert(tree.contains("parameter 'children' of io.github.frikit.rdg.scaladsl.Tree"), tree)
    assert(tree.contains("contains io.github.frikit.rdg.scaladsl.Tree, which is being built"), tree)
    assert(tree.contains("(Tree -> Tree)"), tree)
    assert(tree.contains("(at Forest."), tree)
    assert(tree.contains("field override"), tree)
    val mutual = messages(intercept[Exception](rdg[Department](using Rdg.seeded(1L))))
    assert(mutual.contains("parameter 'department' of io.github.frikit.rdg.scaladsl.Employee"), mutual)
    assert(mutual.contains("(Department -> Employee -> Department)"), mutual)
  }

  test("a case class that contains itself through an Option, or directly, fails the same way") {
    // Through an Option, core cut the cycle of rdg[Chain] at the second link for every seed.
    assertEquals(survey(seed => rdg[Chain](using Rdg.seeded(seed)))(_.next), 300)
    assert(messages(intercept[Exception](rdg[Loop](using Rdg.seeded(1L)))).contains("(Loop -> Loop)"))
  }

  test("a case class that contains itself through an array fails the same way") {
    // An earlier core built these as towers of up to 47 million nodes from at most 11 instances, with a null cell.
    assertEquals(survey(seed => rdg[Grid](using Rdg.seeded(seed)))(_.cells.toList.filter(_ != null)), 300)
    assertEquals(survey(seed => rdg[Shelf](using Rdg.seeded(seed)))(_.rows.toList.flatten.filter(_ != null)), 300)
    val grid = messages(intercept[Exception](rdg[Grid](using Rdg.seeded(1L))))
    assert(grid.contains("parameter 'cells' of io.github.frikit.rdg.scaladsl.Grid"), grid)
    assert(grid.contains("(Grid -> Grid)"), grid)
  }

  test("a cycle through a class that is not a case class is cut by core, and a null it gives a parameter is named") {
    // Core leaves a member whose type is being built null, and a collection of it empty, the root included.
    val keepers = rdgList[Keeper](5)(using Rdg.seeded(1L))
    assert(keepers.forall(keeper => keeper.bean != null && keeper.bean.keepers.isEmpty), keepers.toString)
    val tenants = rdgList[Tenant](5)(using Rdg.seeded(1L))
    assert(tenants.forall(tenant => tenant.lodge != null && tenant.lodge.tenant == null), tenants.toString)
    // Where the cycle comes back to the bean's type at a parameter of a case class, the null message names the cause.
    val lodger = messages(intercept[Exception](rdg[Lodger](using Rdg.seeded(1L))))
    assert(lodger.contains("parameter 'lodge' of io.github.frikit.rdg.scaladsl.Tenant resolved to null"), lodger)
    assert(lodger.contains("to cut a cycle through a class that is not a case class"), lodger)
  }

  test("a field override that generates a bean holding a case class that is being built is not refused") {
    // The override's rdg is a generation of its own, also when its root is a class that core builds itself.
    val other = Rdg.seeded(7L)
    val fromBean: Generator[String] = () => rdg[HomeBean](using other).home.city
    val homes = GeneratorConfig.builder().seed(3L).objectOverride(classOf[Address], "city", fromBean).build()
    assert(rdgList[Address](3)(using Rdg(homes)).forall(_.city.nonEmpty))
    // There Resident.home names Address, which the outer value is building: the parameter check must not see it, through
    // each way the module starts a generation, and through core's ObjectGenerator for a case class root (depth 0).
    val residentConfig = GeneratorConfig.builder().seed(7L).build()
    val inner: List[(String, () => String)] = List(
      "rdg" -> (() => rdg[ResidentBean](using other).resident.name),
      "rdgList" -> (() => rdgList[ResidentBean](2)(using other).head.resident.name),
      "sample" -> (() => rdgGenerator[ResidentBean](using other).sample.resident.name),
      "take" -> (() => rdgGenerator[ResidentBean](using other).take(2).head.resident.name),
      "lazyList" -> (() => rdgGenerator[ResidentBean](using other).lazyList.head.resident.name),
      "ObjectGenerator" ->
        (() =>
          new io.github.frikit.rdg.generator.`object`.ObjectGenerator(classOf[Resident], residentConfig).generate().name
        )
    )
    inner.foreach { case (way, name) =>
      val fromResident: Generator[String] = () => name()
      val residents = GeneratorConfig.builder().seed(3L).objectOverride(classOf[Address], "city", fromResident).build()
      assert(Try(rdg[Address](using Rdg(residents))).map(_.city.nonEmpty) == Success(true), way)
    }
    assertEquals(ScalaCaseClassAdapter.building.get, Nil)
  }

  test("a default or a field override for the recursive parameter is the way out") {
    val categories = rdgList[Category](20)(using Rdg.seeded(3L))
    assert(categories.forall(_.children == Nil))
    val leaves: Generator[List[Tree]] = () => Nil
    val config = GeneratorConfig.builder().seed(3L).objectOverride(classOf[Tree], "children", leaves).build()
    assert(rdgList[Tree](5)(using Rdg(config)).forall(_.children == Nil))
  }

  test("a field override that generates the same case class with another session is not refused") {
    // The override runs while the outer Tree is being built; its rdgList is a generation of its own.
    val noChildren: Generator[List[Tree]] = () => Nil
    val leafConfig = GeneratorConfig.builder().seed(5L).objectOverride(classOf[Tree], "children", noChildren).build()
    val leaves: Generator[List[Tree]] = () => rdgList[Tree](2)(using Rdg(leafConfig))
    val config = GeneratorConfig.builder().seed(3L).objectOverride(classOf[Tree], "children", leaves).build()
    val trees = rdgList[Tree](3)(using Rdg(config))
    assert(trees.forall(tree => tree.children.size == 2 && tree.children.forall(_.children == Nil)), trees)
    // The same for a case class whose parameter names the class that the outer generation is building.
    val forests: Generator[List[Tree]] = () => rdg[Forest](using Rdg(leafConfig)).trees.toList
    val nested = GeneratorConfig.builder().seed(3L).objectOverride(classOf[Tree], "children", forests).build()
    assert(rdg[Tree](using Rdg(nested)).children.forall(_.children == Nil))
    assertEquals(ScalaCaseClassAdapter.building.get, Nil)
  }

  test("after a refusal the next call starts with nothing being built") {
    intercept[Exception](rdg[Tree](using Rdg.seeded(1L)))
    assertEquals(ScalaCaseClassAdapter.building.get, Nil)
    assert(rdg[User](using Rdg.seeded(1L)).email.contains("@"))
  }
}
