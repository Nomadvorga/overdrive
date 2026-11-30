package dev.overdrive.compat;

import java.util.concurrent.locks.LockSupport;

/**
 * How a helper thread of another mod waits when it has nothing to do. Such helpers busy-wait, which keeps a core
 * each. When the render thread then needs a lock held by a thread that lost its core, that thread finds no free
 * core to finish on, and the frame stalls until Windows ends a time slice (up to about 30 ms). So a helper only
 * spins for a moment, then offers its core to waiting threads, and after that sleeps in short naps.
 */
public final class HelperIdle {
    static final long SPIN_NANOS = 20_000L;
    static final long YIELD_NANOS = 200_000L;
    private static final long NAP_NANOS = 500_000L;

    enum Wait {
        SPIN, YIELD, NAP
    }

    /** The time this thread last had work, per thread. */
    private static final ThreadLocal<long[]> IDLE_SINCE = ThreadLocal.withInitial(() -> new long[] {System.nanoTime()});

    private static volatile boolean used;

    private HelperIdle() {
    }

    /** True once a helper thread of another mod has run through here, i.e. the patch is in place and in use. */
    public static boolean used() {
        return used;
    }

    /** The helper starts looking for work, or just found some. */
    public static void busy() {
        used = true;
        IDLE_SINCE.get()[0] = System.nanoTime();
    }

    /** The helper found nothing to do; called in place of {@code Thread.onSpinWait()}. */
    public static void idle() {
        switch (waitAfter(System.nanoTime() - IDLE_SINCE.get()[0])) {
            case SPIN -> Thread.onSpinWait();
            case YIELD -> Thread.yield();
            case NAP -> LockSupport.parkNanos(NAP_NANOS);
        }
    }

    static Wait waitAfter(long idleNanos) {
        return idleNanos < SPIN_NANOS ? Wait.SPIN : idleNanos < YIELD_NANOS ? Wait.YIELD : Wait.NAP;
    }
}
