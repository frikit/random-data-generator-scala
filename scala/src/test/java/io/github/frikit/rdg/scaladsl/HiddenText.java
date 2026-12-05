/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */

package io.github.frikit.rdg.scaladsl;

/** A Java superclass with a private text of its own, named as a subclass may name a property. */
public class HiddenText {

    private String memo;

    public String hidden() {
        return memo;
    }
}
