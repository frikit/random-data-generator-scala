/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */

package io.github.frikit.rdg.scaladsl;

/**
 * A scala.Product compiled by javac without -parameters, so its constructor has no parameter names, as a class
 * compiled by Scala 2 has none.
 */
public final class NamelessProduct implements scala.Product {

    private final String label;

    public NamelessProduct(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    @Override
    public int productArity() {
        return 1;
    }

    @Override
    public Object productElement(int n) {
        return label;
    }

    @Override
    public boolean canEqual(Object that) {
        return that instanceof NamelessProduct;
    }
}
