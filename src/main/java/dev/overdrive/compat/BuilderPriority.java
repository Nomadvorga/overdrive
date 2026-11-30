package dev.overdrive.compat;

/**
 * Priority of Sodium's chunk building threads.
 *
 * <p>Sodium starts them below normal priority, which Windows takes literally: while as many normal threads want to
 * run as the CPU has threads (the seconds after joining a world: loading, lighting, networking, the JIT), a chunk
 * builder gets no time at all. If it was stopped in the middle of something that takes a lock, e.g. fetching memory
 * for a mesh, every thread that needs the same lock waits until the builder runs again, and the render thread is one
 * of them: frames of 10 to 30 ms. At normal priority a stopped builder is back in turn after a moment. The render
 * thread keeps its own, highest, priority, so builders still never take time from it. Linux ignores Java thread
 * priorities, so there the builders have always run this way.
 */
public final class BuilderPriority {
    /** Below this many CPU threads the builders would crowd out the game's own threads; Sodium's choice stays. */
    static final int MIN_CPU_THREADS = 8;

    private static volatile boolean used;

    private BuilderPriority() {
    }

    /** The priority to start a builder thread with, in place of Sodium's. */
    public static int of(int theirs) {
        used = true;
        return of(theirs, Runtime.getRuntime().availableProcessors());
    }

    static int of(int theirs, int cpuThreads) {
        return cpuThreads >= MIN_CPU_THREADS ? Math.max(theirs, Thread.NORM_PRIORITY) : theirs;
    }

    /** True once Sodium has started builder threads through the patch; for the log. */
    public static boolean used() {
        return used;
    }
}
