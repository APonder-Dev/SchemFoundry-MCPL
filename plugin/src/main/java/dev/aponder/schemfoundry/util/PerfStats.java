package dev.aponder.schemfoundry.util;

import java.util.Locale;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Lightweight counters for SchemFoundry's own main-thread cost (shown by /sf admin perf). Updated on the main
 * thread; read from anywhere.
 */
public final class PerfStats {
    private static final AtomicLong ticks = new AtomicLong();
    private static final AtomicLong tickNanos = new AtomicLong();
    private static final AtomicLong tickMaxNanos = new AtomicLong();
    private static final AtomicLong validations = new AtomicLong();
    private static final AtomicLong ghostUpdates = new AtomicLong();
    private static final AtomicLong particles = new AtomicLong();
    private static volatile long since = System.currentTimeMillis();
    private static volatile long validationMainBase;

    private PerfStats() {
    }

    public static void sessionTick(long nanos) {
        ticks.incrementAndGet();
        tickNanos.addAndGet(nanos);
        tickMaxNanos.accumulateAndGet(nanos, Math::max);
    }

    public static void validation() {
        validations.incrementAndGet();
    }

    public static void ghostUpdates(int n) {
        ghostUpdates.addAndGet(n);
    }

    public static void particles(int n) {
        particles.addAndGet(n);
    }

    /** Human-readable summary since the last reset. */
    public static String report(long validationMainNanos, int sessions) {
        long t = Math.max(1, ticks.get());
        double secs = Math.max(0.001, (System.currentTimeMillis() - since) / 1000.0);
        return String.format(Locale.ROOT,
                "%d sessions; preview loop %.2f ms/tick avg, %.2f ms worst over %d ticks; validations %.1f/s using "
                        + "%.2f ms main-thread each; ghost block updates %.0f/s; particles %.0f/s",
                sessions, tickNanos.get() / 1e6 / t, tickMaxNanos.get() / 1e6, ticks.get(), validations.get() / secs,
                validations.get() == 0 ? 0.0 : (validationMainNanos - validationMainBase) / 1e6 / validations.get(),
                ghostUpdates.get() / secs, particles.get() / secs);
    }

    public static void reset(long validationMainNanos) {
        ticks.set(0);
        tickNanos.set(0);
        tickMaxNanos.set(0);
        validations.set(0);
        ghostUpdates.set(0);
        particles.set(0);
        validationMainBase = validationMainNanos;
        since = System.currentTimeMillis();
    }
}
