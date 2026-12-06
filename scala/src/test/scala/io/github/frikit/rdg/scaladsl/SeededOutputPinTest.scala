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
    assertEquals(rdg[User], User("NwBWpDyI", "kyle.reynolds@example.com", 87, true))
    assertEquals(rdg[User], User("CUqkoKiAg", "hscott@example.net", 34, false))
    assertEquals(rdg[Address], Address("6662 Woodland Loop", "Downey"))
    assertEquals(rdg[WithDefaults], WithDefaults("ZAmxWMqt", "Utopia", 3, 0))
  }

  test("seed 7 gives this customer, through Option, the collections and the Scala numbers") {
    val customer = rdg[Customer](using Rdg.seeded(7L))
    assertEquals(customer.firstName, "Ian")
    assertEquals(customer.nickname, Some("zyyqDZoOJudo"))
    assertEquals(customer.address, Some(Address("183 Washington Way", "Henderson")))
    assertEquals(customer.tags.take(2), List("acYKIiAlqo", "Yxbikx"))
    assertEquals(customer.visits.take(2), Vector[java.lang.Integer](-106847129, -662781413))
    assertEquals(customer.history.head, Address("5486 Chestnut Ln", "Omaha"))
    assertEquals(customer.scores("Aiiue"), java.lang.Long.valueOf(69674906119430411L))
    assertEquals(customer.roles.size, 1)
  }
}
