package com.bich.shenron.combat;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Tasks scheduled by a callback belong to a later batch, never the active one. */
public final class TickTaskQueue {
    private final ArrayDeque<Runnable> pending = new ArrayDeque<>();

    public synchronized void add(Runnable task) {
        pending.addLast(Objects.requireNonNull(task));
    }

    public synchronized List<Runnable> takeBatch() {
        List<Runnable> batch = new ArrayList<>(pending);
        pending.clear();
        return batch;
    }
}
