/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */

package io.github.frikit.rdg.scaladsl;

/** A Java superclass of a case class: a bean property, a field that subclasses see, and a field of its own. */
public class BeanBase {

    private String title;
    protected String open;
    private String secret;

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String open() {
        return open;
    }

    public String secret() {
        return secret;
    }
}
