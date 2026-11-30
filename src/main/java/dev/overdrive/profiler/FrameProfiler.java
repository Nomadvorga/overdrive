package dev.overdrive.profiler;

import java.util.Arrays;

/**
 * Splits render-thread time into {@link Section}s and publishes a {@link Snapshot}
 * every {@link #WINDOW_NANOS}. Calls from any other thread are ignored.
 */
public final class FrameProfiler {
    private static final long WINDOW_NANOS = 2_000_000_000L;
    private static final Section[] SECTIONS = Section.values();
    private static final int OTHER = Section.OTHER.ordinal();
    private static final int FPS_LIMIT = Section.FPS_LIMIT.ordinal();
    private static final int MAX_FRAMES = 1 << 15;
    private static final int PROFILE_WINDOWS = 15;

    private static Thread renderThread;
    private static final int[] stack = new int[64];
    private static int depth;
    private static long lastMark;
    private static long frameStart;
    private static boolean tickedThisFrame;
    private static int entitiesThisFrame;

    private static long windowStart;
    private static final long[] sectionNanos = new long[SECTIONS.length];
    private static final long[] frameNanos = new long[MAX_FRAMES];
    private static int frames;
    private static int windowsSinceProfile;
    private static int ticks;
    private static int tickFrames;
    private static long tickFrameNanos;
    private static long entities;

    private static final long[] frameBase = new long[SECTIONS.length];
    private static final long[] worstSectionNanos = new long[SECTIONS.length];
    private static long worstNanos;
    private static long worstGcMillis;
    private static long gcAtFrameStart;
    private static long gcAtWindowStart;
    private static final boolean PAUSING_GC = GcClock.stopsTheGame();

    private static long entityStart;
    private static long slowestEntityNanos;
    private static Object slowestEntityKind;
    private static long worstEntityNanos;
    private static Object worstEntityKind;

    private static volatile Snapshot latest;

    private FrameProfiler() {
    }

    /** Adds a line to the profile log, from any thread. */
    public static void note(String text) {
        ProfileLog.note(text);
    }

    public static Snapshot latest() {
        return latest;
    }

    /** Called at the start of every frame; {@code inWorld} is false on menus, which are not measured. */
    public static void frameStart(boolean inWorld) {
        long now = System.nanoTime();
        Thread current = Thread.currentThread();
        if (renderThread != current) {
            renderThread = current;
            reset(now, GcClock.pauseMillis());
            ProfileLog.start();
            SpikeSampler.watch(current);
            SpikeSampler.frame(now, false, false);
            return;
        }
        if (!inWorld) {
            reset(now, GcClock.pauseMillis());
            latest = null;
            // Sampled although menus are not measured: the frame that enters a world starts on a menu.
            SpikeSampler.frame(now, true, false);
            return;
        }

        sectionNanos[current()] += now - lastMark;
        long frame = now - frameStart;
        if (frames < MAX_FRAMES) {
            frameNanos[frames] = frame;
        }
        frames++;
        if (tickedThisFrame) {
            tickFrames++;
            tickFrameNanos += frame;
        }
        entities += entitiesThisFrame;
        long busy = frame - (sectionNanos[FPS_LIMIT] - frameBase[FPS_LIMIT]);
        if (busy >= SpikeSampler.REPORT_NANOS) {
            reportSpike(busy);
        }
        SpikeSampler.frame(now, true, true);
        long gcNow = GcClock.pauseMillis();
        if (frame > worstNanos) {
            worstNanos = frame;
            for (int i = 0; i < SECTIONS.length; i++) {
                worstSectionNanos[i] = sectionNanos[i] - frameBase[i];
            }
            worstGcMillis = gcNow - gcAtFrameStart;
            worstEntityNanos = slowestEntityNanos;
            worstEntityKind = slowestEntityKind;
        }

        if (now - windowStart >= WINDOW_NANOS) {
            publish(now, gcNow);
            reset(now, gcNow);
        } else {
            beginFrame(now, gcNow);
        }
    }

    public static void begin(Section section) {
        if (Thread.currentThread() != renderThread) {
            return;
        }
        long now = System.nanoTime();
        sectionNanos[current()] += now - lastMark;
        lastMark = now;
        if (depth < stack.length) {
            stack[depth++] = section.ordinal();
        }
        SpikeSampler.section(section);
        if (section == Section.TICK) {
            tickedThisFrame = true;
            ticks++;
        }
    }

    public static void end(Section section) {
        if (Thread.currentThread() != renderThread) {
            return;
        }
        int id = section.ordinal();
        int at = depth - 1;
        while (at >= 0 && stack[at] != id) {
            at--;
        }
        if (at < 0) {
            return;
        }
        long now = System.nanoTime();
        sectionNanos[current()] += now - lastMark;
        lastMark = now;
        // Also drops inner sections whose end was skipped, e.g. cancelled by another mod.
        depth = at;
        SpikeSampler.section(SECTIONS[current()]);
    }

    public static void entitiesRendered(int count) {
        if (Thread.currentThread() == renderThread) {
            entitiesThisFrame += count;
        }
    }

    public static void entityBegin() {
        if (Thread.currentThread() == renderThread) {
            entityStart = System.nanoTime();
        }
    }

    /** @param kind what was drawn; its {@code toString()} is only used if this turns out to be the slowest one */
    public static void entityEnd(Object kind) {
        if (Thread.currentThread() != renderThread) {
            return;
        }
        long nanos = System.nanoTime() - entityStart;
        if (nanos > slowestEntityNanos) {
            slowestEntityNanos = nanos;
            slowestEntityKind = kind;
        }
    }

    private static void reportSpike(long busyNanos) {
        SpikeSampler.Spike spike = SpikeSampler.take(SpikeSampler.frameId());
        double[] sectionMs = new double[SECTIONS.length];
        for (int i = 0; i < SECTIONS.length; i++) {
            sectionMs[i] = (sectionNanos[i] - frameBase[i]) / 1e6;
        }
        sectionMs[FPS_LIMIT] = 0;
        ProfileLog.spike(busyNanos / 1e6, sectionMs, spike);
    }

    private static int current() {
        return depth == 0 ? OTHER : stack[depth - 1];
    }

    private static void beginFrame(long now, long gcNow) {
        System.arraycopy(sectionNanos, 0, frameBase, 0, SECTIONS.length);
        gcAtFrameStart = gcNow;
        depth = 0;
        lastMark = now;
        frameStart = now;
        tickedThisFrame = false;
        entitiesThisFrame = 0;
        slowestEntityNanos = 0;
        slowestEntityKind = null;
    }

    private static void reset(long now, long gcNow) {
        Arrays.fill(sectionNanos, 0);
        beginFrame(now, gcNow);
        windowStart = now;
        gcAtWindowStart = gcNow;
        worstNanos = 0;
        frames = 0;
        ticks = 0;
        tickFrames = 0;
        tickFrameNanos = 0;
        entities = 0;
    }

    private static void publish(long now, long gcNow) {
        int kept = Math.min(frames, MAX_FRAMES);
        long[] sorted = Arrays.copyOf(frameNanos, kept);
        Arrays.sort(sorted);
        long total = now - windowStart;

        double[] sectionMs = new double[SECTIONS.length];
        for (int i = 0; i < SECTIONS.length; i++) {
            sectionMs[i] = sectionNanos[i] / 1e6 / frames;
        }
        double[] worstSectionMs = new double[SECTIONS.length];
        for (int i = 0; i < SECTIONS.length; i++) {
            worstSectionMs[i] = worstSectionNanos[i] / 1e6;
        }
        int plainFrames = frames - tickFrames;
        Snapshot snapshot = new Snapshot(
                frames * 1e9 / total,
                total / 1e6 / frames,
                sorted[(int) Math.min(kept - 1L, kept * 99L / 100)] / 1e6,
                sorted[kept - 1] / 1e6,
                sectionMs,
                ticks,
                tickFrames == 0 ? 0 : tickFrameNanos / 1e6 / tickFrames,
                plainFrames == 0 ? 0 : (total - tickFrameNanos) / 1e6 / plainFrames,
                (double) entities / frames,
                worstSectionMs,
                worstGcMillis,
                gcNow - gcAtWindowStart,
                PAUSING_GC,
                worstEntityKind == null ? "" : worstEntityKind.toString(),
                worstEntityNanos / 1e6);
        latest = snapshot;
        ProfileLog.write(snapshot, total / 1e9);
        if (++windowsSinceProfile == PROFILE_WINDOWS) {
            windowsSinceProfile = 0;
            ProfileLog.profile(SpikeSampler.takeSteady(), PROFILE_WINDOWS * WINDOW_NANOS / 1_000_000_000L);
        }
    }
}
