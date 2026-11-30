package dev.overdrive.profiler;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Finds the code behind a long frame. A second thread looks at the render thread every
 * {@link #INTERVAL_MILLIS} and, once the current frame has run for {@link #ARM_NANOS}, notes the
 * section it is in and its call stack. Short frames are never sampled, so this costs them nothing.
 */
final class SpikeSampler {
    /** Frames at least this long, not counting the FPS limiter, are written to the log. */
    static final long REPORT_NANOS = 15_000_000L;
    private static final long ARM_NANOS = 8_000_000L;
    private static final long INTERVAL_MILLIS = 2;
    private static final int MAX_SAMPLES = 128;
    private static final int DEPTH = 10;
    private static final int MAX_STACKS = 4;

    record Sample(Section section, StackTraceElement[] stack) {
    }

    private static volatile Thread watched;
    /** {@code System.nanoTime()} at the start of the current frame; 0 while nothing is measured. */
    private static volatile long frameStart;
    private static volatile int frameId;
    private static volatile Section section = Section.OTHER;

    private static final Object LOCK = new Object();
    private static final List<Sample> samples = new ArrayList<>();
    private static int samplesFrame = -1;

    private SpikeSampler() {
    }

    static void watch(Thread renderThread) {
        boolean first = watched == null;
        watched = renderThread;
        if (first) {
            Thread thread = new Thread(SpikeSampler::run, "Overdrive spike sampler");
            thread.setDaemon(true);
            thread.start();
        }
    }

    /** Render thread, at every frame start. */
    static void frame(long now, boolean measured) {
        frameStart = measured ? now : 0;
        frameId++;
        section = Section.OTHER;
    }

    static int frameId() {
        return frameId;
    }

    /** Render thread, whenever the section it is in changes. */
    static void section(Section now) {
        section = now;
    }

    /** Render thread, after a long frame: what was seen during the frame with this id. */
    static List<Sample> take(int id) {
        synchronized (LOCK) {
            if (samplesFrame != id) {
                return List.of();
            }
            List<Sample> taken = List.copyOf(samples);
            samples.clear();
            return taken;
        }
    }

    private static void run() {
        while (true) {
            try {
                Thread.sleep(INTERVAL_MILLIS);
            } catch (InterruptedException e) {
                return;
            }
            long start = frameStart;
            int id = frameId;
            // The limiter only waits; a frame start that changed under us means the id may belong to another frame.
            if (start == 0 || frameStart != start || section == Section.FPS_LIMIT || System.nanoTime() - start < ARM_NANOS) {
                continue;
            }
            Section in = section;
            StackTraceElement[] stack = watched.getStackTrace();
            if (frameId != id || stack.length == 0) {
                continue;
            }
            synchronized (LOCK) {
                if (samplesFrame != id) {
                    samples.clear();
                    samplesFrame = id;
                }
                if (samples.size() < MAX_SAMPLES) {
                    samples.add(new Sample(in, stack));
                }
            }
        }
    }

    /**
     * The most common places the samples were taken in, most common first: the section, then the innermost
     * {@link #DEPTH} calls with the innermost on the left.
     */
    static List<String> describe(List<Sample> samples) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (Sample sample : samples) {
            StringBuilder key = new StringBuilder(sample.section().label).append(": ");
            for (int i = 0; i < Math.min(DEPTH, sample.stack().length); i++) {
                StackTraceElement call = sample.stack()[i];
                String owner = call.getClassName();
                key.append(i == 0 ? "" : " < ")
                        .append(owner.startsWith("net.minecraft.") ? owner.substring("net.minecraft.".length()) : owner)
                        .append('.').append(call.getMethodName());
            }
            counts.merge(key.toString(), 1, Integer::sum);
        }
        List<Map.Entry<String, Integer>> order = new ArrayList<>(counts.entrySet());
        order.sort((a, b) -> b.getValue() - a.getValue());

        List<String> lines = new ArrayList<>();
        int listed = 0;
        for (Map.Entry<String, Integer> entry : order.subList(0, Math.min(MAX_STACKS, order.size()))) {
            lines.add("  " + entry.getValue() + "x " + entry.getKey());
            listed += entry.getValue();
        }
        if (listed < samples.size()) {
            lines.add("  " + (samples.size() - listed) + "x elsewhere");
        }
        return lines;
    }
}
