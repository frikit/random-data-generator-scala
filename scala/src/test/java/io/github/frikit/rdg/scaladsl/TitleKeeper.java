/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */

package io.github.frikit.rdg.scaladsl;

/** A Java superclass that writes its private field in a method that is not named as a setter. */
public class TitleKeeper {

    private String title;

    public void title(String title) {
        this.title = title;
    }

    public String getTitle() {
        return title;
    }
}
