package dev.overdrive.profiler;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Finds the code behind a long frame. A second thread looks at the render thread every
 * {@link #INTERVAL_MILLIS} and, once the current frame has run for {@link #ARM_NANOS}, notes the
 * section it is in and its call stack. Short frames are never sampled, so this costs them nothing.
 */
final class SpikeSampler {
    /** Frames at least this long, not counting the FPS limiter, are written to the log. */
    static final long REPORT_NANOS = 15_000_000L;
    private static final long ARM_NANOS = 5_000_000L;
    private static final long INTERVAL_MILLIS = 1;
    /** A wait for the render thread's stack, or a late wake-up of the sampler, is reported from this length on. */
    private static final long STALL_NANOS = 3_000_000L;
    private static final int MAX_BUSY = 5;
    /** One look in this many goes into the steady profile whatever the frame's length: about 200 a second. */
    private static final int STEADY_EVERY = 5;
    private static final int MAX_SAMPLES = 256;
    private static final int MAX_LINES = 8;
    private static final int MAX_DEPTH = 2;
    private static final int MAX_PARTS = 3;
    private static final int MIN_CALLS = 3;
    private static final int MAX_CALLS = 6;

    record Sample(Section section, StackTraceElement[] stack) {
    }

    /**
     * What was seen during one frame. {@code waitedNanos} is the longest the render thread took to hand over its
     * stack: it only does that while it runs Java code, so a long wait means it was not running at all or was busy
     * inside the JVM. {@code lateNanos} is the longest the sampler itself overslept, which happens when every thread
     * is held up. {@code busy} lists the other threads that were runnable meanwhile.
     */
    record Spike(List<Sample> samples, long waitedNanos, long lateNanos, String busy) {
        static final Spike NONE = new Spike(List.of(), 0, 0, "");

        /** The line about a stall, or null when the render thread could be sampled all along. */
        String stall() {
            if (waitedNanos < STALL_NANOS && lateNanos < STALL_NANOS) {
                return null;
            }
            return String.format(Locale.ROOT, "  stalled: no stack from the render thread for %.1f ms, sampler woke %.1f ms late;"
                    + " other runnable threads: %s", waitedNanos / 1e6, lateNanos / 1e6, busy.isEmpty() ? "none" : busy);
        }
    }

    private static volatile Thread watched;
    /** {@code System.nanoTime()} at the start of the current frame; 0 while nothing is measured. */
    private static volatile long frameStart;
    private static volatile int frameId;
    private static volatile Section section = Section.OTHER;
    /** True while frames of a world are running: only those go into the steady profile. */
    private static volatile boolean steadyOn;

    private static final Object LOCK = new Object();
    private static final List<Sample> samples = new ArrayList<>();
    private static final Map<String, Integer> busy = new HashMap<>();
    private static long waitedNanos;
    private static long lateNanos;
    private static int samplesFrame = -1;
    private static Profile steady = new Profile();

    private SpikeSampler() {
    }

    static void watch(Thread renderThread) {
        boolean first = watched == null;
        watched = renderThread;
        if (first) {
            Thread thread = new Thread(SpikeSampler::run, "Overdrive spike sampler");
            thread.setDaemon(true);
            // It sleeps nearly all the time; with normal priority it gets no turn exactly when the game is starved of cores.
            thread.setPriority(Thread.MAX_PRIORITY);
            thread.start();
        }
    }

    /** Render thread, at every frame start. */
    static void frame(long now, boolean measured, boolean inWorld) {
        steadyOn = inWorld;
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
    static Spike take(int id) {
        synchronized (LOCK) {
            if (samplesFrame != id) {
                return Spike.NONE;
            }
            Spike taken = new Spike(List.copyOf(samples), waitedNanos, lateNanos, busiest(busy));
            forget();
            return taken;
        }
    }

    /** Render thread: the profile of all frames since the last call, long or short. */
    static Profile takeSteady() {
        synchronized (LOCK) {
            Profile taken = steady;
            steady = new Profile();
            return taken;
        }
    }

    private static void forget() {
        samples.clear();
        busy.clear();
        waitedNanos = 0;
        lateNanos = 0;
    }

    private static void run() {
        Map<String, Integer> runnable = new HashMap<>();
        int tick = 0;
        while (true) {
            long slept = System.nanoTime();
            try {
                Thread.sleep(INTERVAL_MILLIS);
            } catch (InterruptedException e) {
                return;
            }
            long now = System.nanoTime();
            long late = now - slept - INTERVAL_MILLIS * 1_000_000L;
            long start = frameStart;
            int id = frameId;
            // The limiter only waits; a frame start that changed under us means the id may belong to another frame.
            boolean longFrame = now - start >= ARM_NANOS;
            boolean steadyDue = steadyOn && ++tick % STEADY_EVERY == 0;
            if (start == 0 || frameStart != start || section == Section.FPS_LIMIT || !longFrame && !steadyDue) {
                continue;
            }
            Section in = section;
            if (longFrame) {
                countRunnable(runnable);
            }
            long asked = System.nanoTime();
            StackTraceElement[] stack = watched.getStackTrace();
            long waited = System.nanoTime() - asked;
            boolean sameFrame = frameId == id;
            synchronized (LOCK) {
                if (steadyDue && sameFrame && stack.length > 0) {
                    steady.add(in, stack);
                }
                if (!longFrame) {
                    continue;
                }
                if (samplesFrame != id) {
                    forget();
                    samplesFrame = id;
                }
                waitedNanos = Math.max(waitedNanos, waited);
                lateNanos = Math.max(lateNanos, late);
                runnable.forEach((name, count) -> busy.merge(name, count, Math::max));
                if (sameFrame && stack.length > 0 && samples.size() < MAX_SAMPLES) {
                    samples.add(new Sample(in, stack));
                }
            }
        }
    }

    private static Thread[] threads = new Thread[256];

    /** Counts the other runnable threads by name without its number, e.g. "Worker-Main" for "Worker-Main-12". */
    static void countRunnable(Map<String, Integer> into) {
        into.clear();
        ThreadGroup root = Thread.currentThread().getThreadGroup();
        while (root.getParent() != null) {
            root = root.getParent();
        }
        int found = root.enumerate(threads, true);
        if (found == threads.length) {
            threads = new Thread[threads.length * 2];
        }
        for (int i = 0; i < found; i++) {
            Thread thread = threads[i];
            threads[i] = null;
            if (thread != watched && thread != Thread.currentThread() && thread.getState() == Thread.State.RUNNABLE) {
                into.merge(family(thread.getName()), 1, Integer::sum);
            }
        }
    }

    static String family(String name) {
        int end = name.length();
        while (end > 0 && "0123456789-_#/ ".indexOf(name.charAt(end - 1)) >= 0) {
            end--;
        }
        return end == 0 ? name : name.substring(0, end);
    }

    /** The biggest thread families, e.g. "8 zakoopt-worker, 2 Netty Client IO". */
    static String busiest(Map<String, Integer> counts) {
        List<Map.Entry<String, Integer>> order = new ArrayList<>(counts.entrySet());
        order.sort((a, b) -> b.getValue() != a.getValue().intValue() ? b.getValue() - a.getValue() : a.getKey().compareTo(b.getKey()));
        StringBuilder text = new StringBuilder();
        for (Map.Entry<String, Integer> entry : order.subList(0, Math.min(MAX_BUSY, order.size()))) {
            text.append(text.isEmpty() ? "" : ", ").append(entry.getValue()).append(' ').append(entry.getKey());
        }
        return text.toString();
    }

    /**
     * Where the samples were taken, as a pruned call tree per section, biggest section first. Each line names the
     * deepest call that still holds at least 80% of the samples it started with, innermost call on the left; indented
     * lines split the line above them.
     */
    static List<String> describe(List<Sample> samples) {
        Profile profile = new Profile();
        for (Sample sample : samples) {
            profile.add(sample.section(), sample.stack());
        }
        return profile.counts();
    }

    /** Call stacks gathered into one tree per section, so thousands of samples take no more room than a few. */
    static final class Profile {
        private final Map<Section, Node> roots = new EnumMap<>(Section.class);
        private final Map<String, Hot> hot = new HashMap<>();
        private int count;

        void add(Section section, StackTraceElement[] stack) {
            count++;
            int inner = innermost(stack);
            Hot method = hot.computeIfAbsent(section.label + ": " + innerName(stack, inner), key -> new Hot());
            method.count++;
            method.callers.merge(callers(stack, inner), 1, Integer::sum);
            Node node = roots.computeIfAbsent(section, key -> new Node(null, null));
            node.count++;
            for (int i = stack.length - 1; i >= 0; i--) {
                String machinery = machinery(stack[i]);
                node = node.child(machinery != null ? machinery : stack[i].getClassName() + "." + stack[i].getMethodName());
                node.count++;
                // What the class loader does inside is the same every time; who made it load is what matters.
                if (machinery != null) {
                    break;
                }
            }
        }

        int count() {
            return count;
        }

        /** For one long frame: sample counts, parts from 20% of their section. */
        List<String> counts() {
            return lines(false, MAX_LINES, MAX_DEPTH, MAX_PARTS);
        }

        /** For many frames: shares of all samples, parts from 2.5%, every section gets lines in proportion to its share. */
        List<String> shares(int maxLines) {
            return lines(true, maxLines, MAX_DEPTH + 1, MAX_PARTS + 1);
        }

        /**
         * The methods the samples were taken in, most samples first, from 1% of all samples: a flat list, which
         * names small costs spread over many callers that the tree above cuts off. Each comes with the callers it
         * was most often reached from, and their part of its samples when there were others.
         */
        List<String> hottest(int maxLines) {
            List<Map.Entry<String, Hot>> order = new ArrayList<>(hot.entrySet());
            order.sort((a, b) -> b.getValue().count != a.getValue().count ? b.getValue().count - a.getValue().count
                    : a.getKey().compareTo(b.getKey()));
            List<String> lines = new ArrayList<>();
            for (Map.Entry<String, Hot> entry : order) {
                Hot method = entry.getValue();
                if (lines.size() == maxLines || method.count * 100 < count) {
                    break;
                }
                StringBuilder line = new StringBuilder("    ").append(Math.round(method.count * 100.0 / count)).append("% ")
                        .append(entry.getKey());
                String callers = "";
                int most = 0;
                for (Map.Entry<String, Integer> from : method.callers.entrySet()) {
                    if (from.getValue() > most || from.getValue() == most && from.getKey().compareTo(callers) < 0) {
                        callers = from.getKey();
                        most = from.getValue();
                    }
                }
                if (!callers.isEmpty()) {
                    line.append(" < ").append(callers);
                    if (most < method.count) {
                        line.append(" (").append(Math.round(most * 100.0 / method.count)).append("% via these)");
                    }
                }
                lines.add(line.toString());
            }
            return lines;
        }

        private List<String> lines(boolean shares, int maxLines, int maxDepth, int maxParts) {
            List<Map.Entry<Section, Node>> order = new ArrayList<>(roots.entrySet());
            order.sort((a, b) -> b.getValue().count - a.getValue().count);

            Printer printer = new Printer(shares ? count : 0, maxDepth, maxParts);
            int unlisted = 0;
            for (Map.Entry<Section, Node> entry : order) {
                Node root = entry.getValue();
                if (printer.lines.size() >= maxLines || shares && root.count * 100 < count) {
                    unlisted += root.count;
                    continue;
                }
                printer.limit = shares ? printer.lines.size() + Math.max(1, maxLines * root.count / count) : maxLines;
                int floor = Math.max(2, shares ? count / 40 : (root.count + 4) / 5);
                printer.list(root, root, entry.getKey().label + ": ", floor, 0);
            }
            if (unlisted > 0) {
                printer.lines.add("  " + printer.amount(unlisted) + "elsewhere");
            }
            return printer.lines;
        }
    }

    private static final class Printer {
        final List<String> lines = new ArrayList<>();
        /** All samples when amounts are printed as shares, 0 when they are printed as counts. */
        final int total;
        final int maxDepth;
        final int maxParts;
        int limit;

        Printer(int total, int maxDepth, int maxParts) {
            this.total = total;
            this.maxDepth = maxDepth;
            this.maxParts = maxParts;
        }

        String amount(int count) {
            if (total == 0) {
                return count + "x ";
            }
            long percent = Math.round(count * 100.0 / total);
            return percent == 0 ? "<1% " : percent + "% ";
        }

        void list(Node from, Node above, String head, int floor, int depth) {
            Node node = from;
            for (Node next = node.biggest(); next != null && next.count * 5 >= from.count * 4; next = node.biggest()) {
                node = next;
            }
            StringBuilder text = new StringBuilder("  ".repeat(depth + 1)).append(amount(node.count)).append(head);
            int named = 0;
            boolean ownCode = false;
            for (Node call = node; call != above && call.frame != null && named < MAX_CALLS && (named < MIN_CALLS || !ownCode);
                    call = call.parent) {
                if (call.frame.contains("mixinextras$")) {
                    continue;
                }
                text.append(named == 0 ? "" : " < ").append(named == 0 ? shortPackage(call.frame) : simple(call.frame));
                ownCode |= !library(call.frame);
                named++;
            }
            lines.add(text.toString());
            if (depth == maxDepth) {
                return;
            }
            List<Node> parts = new ArrayList<>(node.children.values());
            parts.sort((a, b) -> b.count - a.count);
            for (Node part : parts.subList(0, Math.min(maxParts, parts.size()))) {
                if (part.count >= floor && lines.size() < limit) {
                    list(part, node, "", floor, depth + 1);
                }
            }
        }
    }

    /** One method of the flat list: its samples, and how many came through each chain of callers. */
    private static final class Hot {
        int count;
        final Map<String, Integer> callers = new HashMap<>();
    }

    private static final int HOT_CALLERS = 2;

    /**
     * The index of the call a sample is billed to in the flat list: the innermost one, except that everything
     * inside class loading or lambda linking counts as that, and the bare native-call stubs of LWJGL are skipped,
     * because the GL function above them says more.
     */
    static int innermost(StackTraceElement[] stack) {
        for (int i = stack.length - 1; i >= 0; i--) {
            if (machinery(stack[i]) != null) {
                return i;
            }
        }
        int inner = 0;
        while (inner < stack.length - 1 && stack[inner].getClassName().equals("org.lwjgl.system.JNI")) {
            inner++;
        }
        return inner;
    }

    static String innerName(StackTraceElement[] stack, int inner) {
        if (stack.length == 0) {
            return "?";
        }
        String machinery = machinery(stack[inner]);
        return machinery != null ? machinery : simple(frame(stack[inner]));
    }

    /**
     * The nearest callers that say what the call was for: game or mod code, leaving out libraries, the game's thin
     * wrappers around OpenGL, and repeats of the same method (recursion).
     */
    static String callers(StackTraceElement[] stack, int inner) {
        StringBuilder callers = new StringBuilder();
        String last = stack.length == 0 ? "" : frame(stack[inner]);
        int named = 0;
        for (int i = inner + 1; i < stack.length && named < HOT_CALLERS; i++) {
            String frame = frame(stack[i]);
            if (library(frame) || wrapper(stack[i]) || machinery(stack[i]) != null || frame.contains("mixinextras$")
                    || frame.equals(last)) {
                continue;
            }
            callers.append(named++ == 0 ? "" : " < ").append(simple(frame));
            last = frame;
        }
        return callers.toString();
    }

    private static boolean wrapper(StackTraceElement call) {
        String owner = call.getClassName();
        return owner.equals("com.mojang.blaze3d.platform.GlStateManager") || owner.equals("com.mojang.blaze3d.systems.RenderSystem");
    }

    private static String frame(StackTraceElement call) {
        return call.getClassName() + "." + call.getMethodName();
    }

    private static String machinery(StackTraceElement call) {
        String owner = call.getClassName();
        if (owner.equals("java.lang.ClassLoader") || owner.startsWith("net.fabricmc.loader.impl.launch.knot.KnotClass")) {
            return "[class loading]";
        }
        if (owner.equals("java.lang.invoke.MethodHandleNatives") && call.getMethodName().startsWith("link")) {
            return "[lambda linking]";
        }
        return null;
    }

    private static boolean library(String frame) {
        return frame.startsWith("[") || frame.startsWith("java.") || frame.startsWith("jdk.") || frame.startsWith("sun.")
                || frame.startsWith("org.lwjgl.") || frame.startsWith("org.joml.") || frame.startsWith("it.unimi.dsi.")
                || frame.startsWith("com.google.common.") || frame.startsWith("org.objectweb.asm.");
    }

    private static String shortPackage(String frame) {
        return frame.startsWith("net.minecraft.") ? frame.substring("net.minecraft.".length()) : frame;
    }

    /** {@code a.b.Outer$Inner.method} as {@code Outer$Inner.method}. */
    private static String simple(String frame) {
        int method = frame.lastIndexOf('.');
        return frame.substring(frame.lastIndexOf('.', method - 1) + 1);
    }

    private static final class Node {
        final String frame;
        final Node parent;
        final Map<String, Node> children = new LinkedHashMap<>();
        int count;

        Node(String frame, Node parent) {
            this.frame = frame;
            this.parent = parent;
        }

        Node child(String frame) {
            return children.computeIfAbsent(frame, name -> new Node(name, this));
        }

        Node biggest() {
            Node biggest = null;
            for (Node child : children.values()) {
                if (biggest == null || child.count > biggest.count) {
                    biggest = child;
                }
            }
            return biggest;
        }
    }
}
