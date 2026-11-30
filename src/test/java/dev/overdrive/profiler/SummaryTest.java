package dev.overdrive.profiler;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class SummaryTest {
    private static Snapshot window(double fps, double p99Ms, double maxMs, double otherMs, double swapMs, double entities) {
        double[] average = new double[Section.values().length];
        average[Section.OTHER.ordinal()] = otherMs;
        average[Section.SWAP.ordinal()] = swapMs;
        average[Section.HAND.ordinal()] = 0.001;
        return new Snapshot(fps, 1000 / fps, p99Ms, maxMs, average, 40, 0, 0, entities, new double[Section.values().length],
                0, 0, false, "", 0);
    }

    private static double[] frame(Section first, double firstMs, Section second, double secondMs) {
        double[] ms = new double[Section.values().length];
        ms[first.ordinal()] = firstMs;
        ms[second.ordinal()] = secondMs;
        return ms;
    }

    @Test
    void sumsUpAStretchOfPlayInAFewLines() {
        Summary summary = new Summary();
        // 2000 frames at 1 ms and 1000 frames at 2 ms: 3000 frames in 4 s
        summary.window(window(1000, 2.5, 6, 0.6, 0.4, 10), 2, "900/1024MB", 100);
        summary.window(window(500, 4.5, 80, 1.2, 0.8, 40), 2, "950/1024MB", 140);
        summary.spike("18:00:01", 20, frame(Section.PACKETS, 12, Section.OTHER, 5), "  9x packets: a.Net.read < b.Loop.run");
        summary.spike("18:00:02", 80, frame(Section.EVENTS, 77.2, Section.OTHER, 0.5), null);
        summary.spike("18:00:03", 16, frame(Section.TICK, 9, Section.OTHER, 4), "  3x tick: a.World.tick");
        summary.spike("18:00:03", 30, frame(Section.HAND, 28, Section.OTHER, 1), "  12x hand: " + "x".repeat(200));
        SpikeSampler.Profile profile = new SpikeSampler.Profile();
        for (int i = 0; i < 4; i++) {
            profile.add(Section.SWAP, new StackTraceElement[] {new StackTraceElement("a.Gl", i < 3 ? "swap" : "clear", null, -1)});
        }

        assertEquals(List.of(
                "18:00:04 4 s: 750 fps (lowest 2 s: 500), slowest 1% of frames up to 4.5 ms, longest frame 80.0 ms,"
                        + " 4 frames of 15 ms or more (146 ms together), 20 entities, gc 0 ms, heap 950/1024MB,"
                        + " render thread allocates 120 MB/s",
                "  average frame 1.33 ms: other 0.80 (60%), swap 0.53 (40%)",
                "  long frame 18:00:02 80.0 ms (events 77.2, other 0.5)",
                "  long frame 18:00:03 30.0 ms (hand 28.0, other 1.0): 12x hand: " + "x".repeat(100) + "...",
                "  long frame 18:00:01 20.0 ms (packets 12.0, other 5.0): 9x packets: a.Net.read < b.Loop.run",
                "  packets: 2 frames left queued work for the next frame, longest wait 4.0 ms",
                "  preload: listing the classes of the game and the mods, for 95 s now",
                "  hottest methods, 4 samples:",
                "    75% swap: Gl.swap",
                "    25% swap: Gl.clear"),
                summary.take("18:00:04", profile, "packets: 2 frames left queued work for the next frame, longest wait 4.0 ms",
                        "preload: listing the classes of the game and the mods, for 95 s now"));
        assertEquals(List.of(), summary.take("18:00:34", new SpikeSampler.Profile(), null, null));
    }
}
