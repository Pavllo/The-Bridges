package com.mineplexbridges.game;

import java.util.Set;

/** A second-based countdown that can be shortened, cancelled and restarted. */
public final class Countdown {

    private final Set<Integer> announceAt;
    private int remaining;
    private int total;
    private boolean running;

    public Countdown(Set<Integer> announceAt) {
        this.announceAt = Set.copyOf(announceAt);
    }

    public void start(int seconds) {
        this.total = Math.max(0, seconds);
        this.remaining = total;
        this.running = true;
    }

    public void cancel() {
        running = false;
        remaining = 0;
    }

    /** Never lengthens a running countdown. */
    public void shorten(int seconds) {
        if (running) {
            remaining = Math.min(remaining, Math.max(0, seconds));
        }
    }

    public void set(int seconds) {
        remaining = Math.max(0, seconds);
        total = Math.max(total, remaining);
    }

    /** Advances one second and reports whether the countdown has just finished. */
    public boolean tick() {
        if (!running) {
            return false;
        }
        if (remaining > 0) {
            remaining--;
        }
        if (remaining == 0) {
            running = false;
            return true;
        }
        return false;
    }

    public boolean shouldAnnounce() {
        return running && announceAt.contains(remaining);
    }

    public int remaining() {
        return remaining;
    }

    public boolean isRunning() {
        return running;
    }

    public double progress() {
        return total == 0 ? 0 : Math.max(0, Math.min(1, remaining / (double) total));
    }
}
