package io.github.frikit.rdg.examples

final case class Address(street: String, city: String, postalCode: String)

final case class Customer(
    firstName: String,
    lastName: String,
    email: String,
    address: Option[Address],
    tags: List[String],
    country: String = "Utopia"
)

sealed trait Payment
case object Cash extends Payment
