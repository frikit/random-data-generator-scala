/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */

package io.github.frikit.rdg.munitsupport

/** The seed contract of RdgSuite: the precedence, the report, the quoting and the Mill module. */
class RdgTestSeedsTest extends munit.FunSuite {

  test("the first replay setting found wins, then the pin, then a random seed") {
    val settings = List("first" -> None, "second" -> Some(" 12 "), "third" -> Some("13"))
    assertEquals(RdgTestSeeds.resolve(settings, Some(1L)), RdgTestSeeds.Seed(12L, pinned = true, "second"))
    assertEquals(RdgTestSeeds.resolve(List("first" -> None), Some(1L)), RdgTestSeeds.Seed(1L, pinned = true, "rdgSeed"))
    val random = RdgTestSeeds.resolve(Nil, None)
    assert(!random.pinned && random.source == "random")
    assertNotEquals(RdgTestSeeds.resolve(Nil, None).value, random.value)
    val invalid = intercept[IllegalArgumentException](RdgTestSeeds.resolve(List("the setting" -> Some("4.2")), None))
    assert(invalid.getMessage.contains("the setting is '4.2', which is not a numeric seed"), invalid.getMessage)
  }

  test("the report names the test, the seed and each replay command") {
    val report = RdgTestSeeds.failureReport(
      "demo.Suite",
      "adds",
      RdgTestSeeds.Seed(5L, pinned = false, "random"),
      List("sbt" -> "sbt test", "Mill" -> "mill test")
    )
    assertEquals(
      report.split(System.lineSeparator).toList,
      List(
        "random-data-generator: test 'adds' of demo.Suite failed with seed 5. Override rdgSeed with Some(5L) in the suite to pin it in source.",
        "Replay with sbt: sbt test",
        "Replay with Mill: mill test"
      )
    )
  }

  test("the first line starts the same way however the seed was set") {
    def firstLine(seed: RdgTestSeeds.Seed): String =
      RdgTestSeeds.failureReport("demo.Suite", "adds", seed, Nil)
    val start = "random-data-generator: test 'adds' of demo.Suite failed with seed 5"
    assert(firstLine(RdgTestSeeds.Seed(5L, pinned = false, "random")).startsWith(s"$start. "))
    assertEquals(firstLine(RdgTestSeeds.Seed(5L, pinned = true, "rdgSeed")), s"$start, pinned by rdgSeed.")
    assertEquals(
      firstLine(RdgTestSeeds.Seed(5L, pinned = true, "system property rdg.munit.seed")),
      s"$start, set by system property rdg.munit.seed."
    )
  }

  test("only names that the quotes keep are quoted") {
    assertEquals(RdgTestSeeds.quoted("adds two numbers"), Some("\"adds two numbers\""))
    for (name <- List("", "it's", "a \"b\"", "a\\b", "$HOME", "a`b`", "two\nlines"))
      assertEquals(RdgTestSeeds.quoted(name), None)
  }

  test("the Mill test module is named from the sandbox Mill runs the tests in") {
    def module(root: Option[String], directory: String) = RdgTestSeeds.millTestModule(
      Map("MILL_WORKSPACE_ROOT" -> root).collect { case (k, Some(v)) => k -> v }.get,
      directory
    )
    assertEquals(module(Some("/w"), "/w/out/app/test/testForked.dest/sandbox"), "app.test")
    assertEquals(module(Some("/w"), "/w/out/foo/integration/testOnly.dest/sandbox"), "foo.integration")
    assertEquals(module(Some("/w"), "/w/out/foo/3.3.8/test/testForked.dest/sandbox"), "<module>.test")
    assertEquals(module(Some("/w"), "/elsewhere"), "<module>.test")
    assertEquals(module(Some("/w"), "/w/out/testForked.dest"), "<module>.test")
    assertEquals(module(None, "/w/out/app/test/testForked.dest/sandbox"), "<module>.test")
  }
}
