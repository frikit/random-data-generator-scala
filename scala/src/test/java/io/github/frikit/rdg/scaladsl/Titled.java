/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */

package io.github.frikit.rdg.scaladsl;

/** A property whose setter the interface gives, written through a method of the class. */
public interface Titled {

    void title(String title);

    default void setTitle(String title) {
        title(title);
    }
}
