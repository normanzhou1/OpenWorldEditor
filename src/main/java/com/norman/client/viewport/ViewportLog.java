package com.norman.client.viewport;

import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

/**
 * Viewport diagnostics.
 *
 * <ul>
 *     <li>{@link #summary}: one line per second with target size, frame time and camera pose.</li>
 *     <li>{@link #verbose}: per-frame detail (resource creation, per-step timings); only the first
 *     few hundred lines are printed so a long session cannot flood the log.</li>
 * </ul>
 *
 * <p>Grep for {@code [OWE viewport]} in {@code run/logs/latest.log}.
 */
public final class ViewportLog {

    private static final Logger LOGGER = LogUtils.getLogger();

    /** How many verbose lines may be printed (reset when the viewport is opened). */
    private static int verboseBudget = 400;
    private static long lastSummaryNanos;

    private ViewportLog() {
    }

    public static void resetBudget() {
        verboseBudget = 400;
    }

    /** Rate limited (once per second) frame summary. */
    public static void summary(String message, Object... args) {
        long now = System.nanoTime();
        if (now - lastSummaryNanos < 1_000_000_000L) {
            return;
        }
        lastSummaryNanos = now;
        LOGGER.info("[OWE viewport] " + message, args);
    }

    /**
     * Unthrottled line for state changes (editor opened / closed, pose saved / restored): these are
     * rare and must never be dropped by {@link #summary}'s once-a-second budget.
     */
    public static void event(String message, Object... args) {
        LOGGER.info("[OWE viewport] " + message, args);
    }

    /** Per-frame detail, budget limited. */
    public static void verbose(String message, Object... args) {
        if (verboseBudget <= 0) {
            return;
        }
        verboseBudget--;
        LOGGER.info("[OWE viewport] " + message, args);
    }

    /** Formats a position for the log. */
    public static String pos(double x, double y, double z) {
        return String.format("(%.2f, %.2f, %.2f)", x, y, z);
    }
}
