package dev.overdrive.profiler;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * A stretch of play in a few lines, for {@code logs/overdrive-summary.log}. The full log grows by about two
 * kilobytes a second in a busy scene, too much to pass on whole; this keeps what decides the next optimization:
 * frame rate, where an average frame goes, the longest frames and the hottest methods.
 */
final class Summary {
    private static final int LONGEST = 3;
    private static final int HOT_LINES = 12;
    private static final int PLACE_CHARS = 110;
    private static final Section[] SECTIONS = Section.values();

    private record LongFrame(String time, double ms, String sections, String place) {
    }

    private int windows;
    private double frames;
    private double seconds;
    private double lowestFps = Double.MAX_VALUE;
    private double worstP99Ms;
    private double longestMs;
    private double entityFrames;
    private double gcMs;
    private final double[] sectionMs = new double[SECTIONS.length];
    private String heap = "";
    private double allocMb;
    private int allocWindows;
    private int longFrames;
    private double longFramesMs;
    private final List<LongFrame> longest = new ArrayList<>();

    /**
     * One measuring window.
     *
     * @param windowSeconds its length
     * @param allocMb megabytes a second the render thread allocated in it, negative when unknown
     */
    void window(Snapshot snapshot, double windowSeconds, String heap, double allocMb) {
        if (allocMb >= 0) {
            this.allocMb += allocMb;
            allocWindows++;
        }
        double windowFrames = snapshot.fps() * windowSeconds;
        windows++;
        frames += windowFrames;
        seconds += windowSeconds;
        lowestFps = Math.min(lowestFps, snapshot.fps());
        worstP99Ms = Math.max(worstP99Ms, snapshot.p99Ms());
        longestMs = Math.max(longestMs, snapshot.maxMs());
        entityFrames += snapshot.entities() * windowFrames;
        gcMs += snapshot.gcMs();
        for (int i = 0; i < SECTIONS.length; i++) {
            sectionMs[i] += snapshot.sectionMs()[i] * windowFrames;
        }
        this.heap = heap;
    }

    /**
     * One frame of 15 ms or more.
     *
     * @param place the first line of its call tree, or null when it was not sampled
     */
    void spike(String time, double ms, double[] frameSectionMs, String place) {
        longFrames++;
        longFramesMs += ms;
        longest.add(new LongFrame(time, ms, Snapshot.sections(frameSectionMs, 2), place == null ? "" : place.strip()));
        longest.sort(Comparator.comparingDouble(LongFrame::ms).reversed());
        if (longest.size() > LONGEST) {
            longest.remove(LONGEST);
        }
    }

    /** The lines for everything since the last call, then starts over. Empty when no window was measured. */
    List<String> take(String time, SpikeSampler.Profile profile, String packets, String preload) {
        List<String> lines = new ArrayList<>();
        if (windows == 0 || frames <= 0) {
            clear();
            return lines;
        }
        double frameMs = seconds * 1000 / frames;
        lines.add(String.format(Locale.ROOT, "%s %.0f s: %.0f fps (lowest 2 s: %.0f), slowest 1%% of frames up to %.1f ms, longest frame"
                + " %.1f ms, %d frames of 15 ms or more (%.0f ms together), %.0f entities, gc %.0f ms, heap %s%s",
                time, seconds, frames / seconds, lowestFps, worstP99Ms, longestMs, longFrames, longFramesMs,
                entityFrames / frames, gcMs, heap, allocWindows == 0 ? ""
                        : String.format(Locale.ROOT, ", render thread allocates %.0f MB/s", allocMb / allocWindows)));

        List<Section> order = new ArrayList<>(List.of(SECTIONS));
        order.sort(Comparator.comparingDouble((Section section) -> sectionMs[section.ordinal()]).reversed());
        StringBuilder parts = new StringBuilder(String.format(Locale.ROOT, "  average frame %.2f ms:", frameMs));
        String gap = " ";
        for (Section section : order) {
            double ms = sectionMs[section.ordinal()] / frames;
            if (ms * 100 >= frameMs) {
                parts.append(gap).append(String.format(Locale.ROOT, "%s %.2f (%.0f%%)", section.label, ms, ms * 100 / frameMs));
                gap = ", ";
            }
        }
        lines.add(parts.toString());

        for (LongFrame frame : longest) {
            String place = frame.place().length() > PLACE_CHARS ? frame.place().substring(0, PLACE_CHARS) + "..." : frame.place();
            lines.add(String.format(Locale.ROOT, "  long frame %s %.1f ms (%s)%s", frame.time(), frame.ms(), frame.sections(),
                    place.isEmpty() ? "" : ": " + place));
        }
        if (packets != null) {
            lines.add("  " + packets);
        }
        if (preload != null) {
            lines.add("  " + preload);
        }
        if (profile.count() > 0) {
            lines.add("  hottest methods, " + profile.count() + " samples:");
            lines.addAll(profile.hottest(HOT_LINES));
        }
        clear();
        return lines;
    }

    private void clear() {
        windows = 0;
        frames = 0;
        seconds = 0;
        lowestFps = Double.MAX_VALUE;
        worstP99Ms = 0;
        longestMs = 0;
        entityFrames = 0;
        gcMs = 0;
        java.util.Arrays.fill(sectionMs, 0);
        longFrames = 0;
        longFramesMs = 0;
        allocMb = 0;
        allocWindows = 0;
        longest.clear();
    }
}
