package io.github.frikit.rdg.examples

final case class Line(sku: String, quantity: Int)

final case class Order(
    email: String,
    lines: Vector[Line],
    total: BigDecimal,
    notes: Option[String],
    channel: String = "web"
)
