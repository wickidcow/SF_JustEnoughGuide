package com.balugaq.jeg.api;

import java.util.Objects;

/** Generation fencing for a detached search index; never runs addon callbacks under its monitor. */
final class SearchIndexLifecycle<T> {
    static final class Token {
        private Token() {}
    }

    private final T empty;
    private volatile T published;
    private boolean active;
    private Token pending;

    SearchIndexLifecycle(T empty) {
        this.empty = Objects.requireNonNull(empty);
        this.published = empty;
    }

    synchronized void open() {
        pending = null;
        published = empty;
        active = true;
    }

    synchronized void retire() {
        active = false;
        pending = null;
        published = empty;
    }

    synchronized Token request() {
        if (!active) return null;
        pending = new Token();
        return pending;
    }

    synchronized boolean isCurrent(Token token) {
        return active && token != null && pending == token;
    }

    synchronized boolean publish(Token token, T value) {
        if (!isCurrent(token)) return false;
        published = Objects.requireNonNull(value);
        pending = null;
        return true;
    }

    /** Edit only the currently visible generation, without cancelling an in-flight rebuild. */
    synchronized boolean replaceSnapshot(T expected, T replacement) {
        if (!active || published != expected) return false;
        published = Objects.requireNonNull(replacement);
        return true;
    }

    synchronized void abandon(Token token) {
        if (isCurrent(token)) pending = null;
    }

    T snapshot() {
        return published;
    }
}
