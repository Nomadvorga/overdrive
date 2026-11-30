package dev.overdrive.profiler;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Averages over one measuring window.
 *
 * @param p99Ms       frame time that 99% of frames beat (the "1% low")
 * @param sectionMs   average milliseconds per frame, indexed by {@link Section#ordinal()}
 * @param tickFrameMs average length of frames that ran a client tick
 * @param plainFrameMs average length of frames that did not
 * @param worstSectionMs where the longest frame of the window spent its time, indexed like {@code sectionMs}
 * @param worstGcMs   garbage-collector pause inside that longest frame (already counted in its sections)
 * @param gcMs        garbage-collector pauses in the whole window
 * @param pausingGc   true when the JVM runs a collector that stops the game while it works
 * @param worstEntity the entity that took longest to draw in the longest frame, e.g. "entity.minecraft.player"
 * @param worstEntityMs how long that one entity took
 */
public record Snapshot(
        double fps,
        double avgMs,
        double p99Ms,
        double maxMs,
        double[] sectionMs,
        int ticks,
        double tickFrameMs,
        double plainFrameMs,
        double entities,
        double[] worstSectionMs,
        double worstGcMs,
        double gcMs,
        boolean pausingGc,
        String worstEntity,
        double worstEntityMs) {
    /** Shortest GC pause total per window worth a warning on screen. */
    private static final double GC_WARN_MS = 10;

    /** One line for the log file. */
    public String logLine() {
        StringBuilder out = new StringBuilder(256);
        out.append(String.format(Locale.ROOT, "fps=%.0f avg=%.2fms p99=%.2fms max=%.2fms |", fps, avgMs, p99Ms, maxMs));
        for (Section section : Section.values()) {
            double ms = sectionMs[section.ordinal()];
            out.append(String.format(Locale.ROOT, " %s=%.2f(%.0f%%)", section.label, ms, share(ms)));
        }
        out.append(String.format(Locale.ROOT, " | ticks=%d tickFrame=%.2fms plainFrame=%.2fms entities=%.0f",
                ticks, tickFrameMs, plainFrameMs, entities));
        out.append(String.format(Locale.ROOT, " | gc=%.0fms | worst frame: %s", gcMs, worstFrame(Integer.MAX_VALUE)));
        return out.toString();
    }

    /** Lines for the on-screen overlay, biggest section first. */
    public List<String> overlayLines() {
        List<String> lines = new ArrayList<>();
        lines.add(String.format(Locale.ROOT, "Overdrive: %.0f fps, 1%% low %.0f fps, worst %.1f ms",
                fps, 1000 / p99Ms, maxMs));
        lines.add(String.format(Locale.ROOT, "tick frame %.1f ms, other frames %.1f ms, %.0f entities",
                tickFrameMs, plainFrameMs, entities));
        lines.add("worst frame: " + worstFrame(3));
        if (pausingGc && gcMs >= GC_WARN_MS) {
            lines.add(String.format(Locale.ROOT, "GC froze the game for %.0f ms. Fix: JVM argument -XX:+UseZGC", gcMs));
        }
        for (Section section : byTime(sectionMs)) {
            double ms = sectionMs[section.ordinal()];
            if (share(ms) >= 0.5) {
                lines.add(String.format(Locale.ROOT, "%2.0f%% %s %.2f ms", share(ms), section.label, ms));
            }
        }
        return lines;
    }

    /** The biggest parts of the longest frame, e.g. "tick 31.2, entities 4.0, gc pause 12". */
    private String worstFrame(int limit) {
        StringBuilder out = new StringBuilder(sections(worstSectionMs, limit));
        if (worstGcMs > 0) {
            out.append(String.format(Locale.ROOT, ", gc pause %.0f", worstGcMs));
        }
        if (worstEntityMs >= 1) {
            String kind = worstEntity.substring(worstEntity.lastIndexOf('.') + 1);
            out.append(String.format(Locale.ROOT, ", slowest entity %s %.1f", kind, worstEntityMs));
        }
        return out.toString();
    }

    /** The sections of one frame in ms, biggest first, e.g. "tick 31.2, entities 4.0". */
    static String sections(double[] frameMs, int limit) {
        StringBuilder out = new StringBuilder();
        int listed = 0;
        for (Section section : byTime(frameMs)) {
            double ms = frameMs[section.ordinal()];
            if (listed == limit || ms < 0.1) {
                break;
            }
            out.append(listed++ == 0 ? "" : ", ").append(String.format(Locale.ROOT, "%s %.1f", section.label, ms));
        }
        return out.toString();
    }

    private static List<Section> byTime(double[] ms) {
        List<Section> order = new ArrayList<>(List.of(Section.values()));
        order.sort(Comparator.comparingDouble((Section section) -> ms[section.ordinal()]).reversed());
        return order;
    }

    private double share(double ms) {
        return ms * 100 / avgMs;
    }
}
