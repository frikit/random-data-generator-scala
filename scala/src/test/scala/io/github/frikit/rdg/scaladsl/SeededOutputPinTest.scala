/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */

package io.github.frikit.rdg.scaladsl

/**
 * Pins the values that two seeds give, against the pinned core (coreRevision in rdg.properties). A change of these
 * values is a change of seeded output: a finding, never a test to update (docs/development/determinism-and-compatibility.md).
 */
class SeededOutputPinTest extends munit.FunSuite {

  test("seed 42 gives these users, in this order, and keeps the defaults") {
    given Rdg = Rdg.seeded(42L)
    assertEquals(rdg[User], User("XZiWINdauQu", "jacob_robinson@example.org", 87, true))
    assertEquals(rdg[User], User("XWjQNJnknrmUJfzsuIB", "bell.stella@example.org", 19, true))
    assertEquals(rdg[Address], Address("2734 Jefferson Cres", "Clearwater"))
    assertEquals(rdg[WithDefaults], WithDefaults("eTxPsuepKQFRbutNpp", "Utopia", 3, 0))
  }

  test("seed 7 gives this customer, through Option, the collections and the Scala numbers") {
    val customer = rdg[Customer](using Rdg.seeded(7L))
    assertEquals(customer.firstName, "Ariana")
    assertEquals(customer.nickname, Some("cidZjAJAFTfvTE"))
    assertEquals(customer.address, Some(Address("7207 Oak Grv", "Oxnard")))
    assertEquals(customer.tags.take(2), List("sRYcKVZKwRYdo", "QqhkxbaR"))
    assertEquals(customer.visits.take(2), Vector[java.lang.Integer](1054342482, -1837880046))
    assertEquals(customer.history.head, Address("3628 Cherry Ests", "Scottsdale"))
    assertEquals(customer.scores("izvNYFuapnopijKCE"), java.lang.Long.valueOf(7367192680874065678L))
    assertEquals(customer.roles.size, 7)
  }
}
