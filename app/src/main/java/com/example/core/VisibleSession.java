package com.example.core;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

/** Tracks visible windows, including paused windows under a permission dialog. */
public final class VisibleSession {
    private final Set<Object> owners = Collections.newSetFromMap(new IdentityHashMap<>());
    public synchronized void start(Object owner) { owners.add(owner); }
    public synchronized void stop(Object owner) { owners.remove(owner); }
    public synchronized boolean isVisible() { return !owners.isEmpty(); }
}
