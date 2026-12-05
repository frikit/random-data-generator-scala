/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */

package io.github.frikit.rdg.scaladsl;

/** A Java superclass with a private number of its own, named as a subclass may name a property. */
public class HiddenNumber {

    private int memo;

    public int hidden() {
        return memo;
    }
}
