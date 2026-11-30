package dev.overdrive.smooth;

/**
 * Spreads a burst of queued work over several frames. Once per frame the game runs everything that other threads
 * queued for the render thread, which is mostly packets from the server. When a server sends a batch of chunks,
 * all of it runs in one frame and that frame takes 10 to 50 ms. With a budget, a frame runs queued work only for as
 * long as the game spent on everything else since the last time, and at least {@link #MIN_SLICE_NANOS}; what is
 * left runs in the next frames, in the same order. So queued work gets at least half of the render thread whatever
 * the frame rate, and at 30 FPS the budget is as long as a frame and changes nothing.
 *
 * <p>All methods except {@link #workClock} are for the render thread.
 */
public final class PacketBudget {
    static final long MIN_SLICE_NANOS = 2_000_000L;
    /** Work that has waited this long is run in one go, as the game does on its own. */
    static final long MAX_WAIT_NANOS = 50_000_000L;

    private static boolean started;
    private static long sliceEnd;
    private static long deadline;
    private static boolean leftOver;
    private static long waitingSince;
    private static volatile long deferredNanos;

    private static int deferrals;
    private static long longestWaitNanos;

    private PacketBudget() {
    }

    /**
     * A frame is about to run queued work.
     *
     * @return false when it has to run all of it: on the first frame, or when work has waited too long
     */
    public static boolean begin(long now) {
        if (!started) {
            started = true;
            return false;
        }
        long sinceLast = now - sliceEnd;
        if (leftOver) {
            deferredNanos += sinceLast;
            long waited = now - waitingSince;
            longestWaitNanos = Math.max(longestWaitNanos, waited);
            if (waited >= MAX_WAIT_NANOS) {
                return false;
            }
        }
        deadline = now + Math.max(MIN_SLICE_NANOS, sinceLast);
        return true;
    }

    /** True when this frame's share is used up; asked after each piece of work. */
    public static boolean spent(long now) {
        return now - deadline >= 0;
    }

    /** @param pending true when queued work is left for the next frame */
    public static void end(long now, boolean pending) {
        if (pending) {
            deferrals++;
            if (!leftOver) {
                waitingSince = now;
            }
        }
        leftOver = pending;
        sliceEnd = now;
    }

    /**
     * A clock that stands still while queued work waits for its next turn. The game times how long a batch of
     * chunks takes to tell the server how many to send per tick; on this clock the frames drawn in between do not
     * count, so the server keeps sending as fast as before.
     */
    public static long workClock(long now) {
        return now - deferredNanos;
    }

    /** How often work was left for a later frame since the last call, and the longest it waited; then starts over. */
    public static String takeStats() {
        if (deferrals == 0) {
            return null;
        }
        String stats = String.format(java.util.Locale.ROOT,
                "packets: %d frames left queued work for the next frame, longest wait %.1f ms", deferrals, longestWaitNanos / 1e6);
        deferrals = 0;
        longestWaitNanos = 0;
        return stats;
    }

    static void reset() {
        started = false;
        leftOver = false;
        deferredNanos = 0;
        deferrals = 0;
        longestWaitNanos = 0;
    }
}
