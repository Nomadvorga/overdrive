package dev.overdrive.profiler;

import java.util.ArrayList;
import java.util.EnumMap;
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
    private static final long ARM_NANOS = 5_000_000L;
    private static final long INTERVAL_MILLIS = 1;
    private static final int MAX_SAMPLES = 256;
    private static final int MAX_LINES = 8;
    private static final int MAX_DEPTH = 2;
    private static final int MAX_PARTS = 3;
    private static final int MIN_CALLS = 3;
    private static final int MAX_CALLS = 6;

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
     * Where the samples were taken, as a pruned call tree per section, biggest section first. Each line names the
     * deepest call that still holds most of its samples, innermost call on the left; indented lines split the
     * line above them.
     */
    static List<String> describe(List<Sample> samples) {
        Map<Section, Node> roots = new EnumMap<>(Section.class);
        for (Sample sample : samples) {
            Node node = roots.computeIfAbsent(sample.section(), section -> new Node(null, null));
            node.count++;
            StackTraceElement[] stack = sample.stack();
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
        List<Map.Entry<Section, Node>> order = new ArrayList<>(roots.entrySet());
        order.sort((a, b) -> b.getValue().count - a.getValue().count);

        List<String> lines = new ArrayList<>();
        int unlisted = 0;
        for (Map.Entry<Section, Node> entry : order) {
            Node root = entry.getValue();
            if (lines.size() >= MAX_LINES) {
                unlisted += root.count;
                continue;
            }
            list(root, root, entry.getKey().label + ": ", Math.max(2, (root.count + 4) / 5), 0, lines);
        }
        if (unlisted > 0) {
            lines.add("  " + unlisted + "x elsewhere");
        }
        return lines;
    }

    private static void list(Node from, Node above, String head, int floor, int depth, List<String> lines) {
        Node node = from;
        for (Node next = node.biggest(); next != null && next.count * 5 >= node.count * 4; next = node.biggest()) {
            node = next;
        }
        StringBuilder text = new StringBuilder("  ".repeat(depth + 1)).append(node.count).append("x ").append(head);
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
        if (depth == MAX_DEPTH) {
            return;
        }
        List<Node> parts = new ArrayList<>(node.children.values());
        parts.sort((a, b) -> b.count - a.count);
        for (Node part : parts.subList(0, Math.min(MAX_PARTS, parts.size()))) {
            if (part.count >= floor && lines.size() < MAX_LINES) {
                list(part, node, "", floor, depth + 1, lines);
            }
        }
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
