/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */

package io.github.frikit.rdg.scaladsl;

/** A Java superclass whose private fields have their setters elsewhere: in an interface, and with a wrapper type. */
public class TitledBase implements Titled {

    private String title;
    private int size;

    @Override
    public void title(String title) {
        this.title = title;
    }

    public String getTitle() {
        return title;
    }

    public void setSize(Integer size) {
        this.size = size;
    }

    public int getSize() {
        return size;
    }
}
