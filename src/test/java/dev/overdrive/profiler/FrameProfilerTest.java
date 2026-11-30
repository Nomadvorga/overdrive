package dev.overdrive.profiler;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;
import org.junit.jupiter.api.Test;

class FrameProfilerTest {
    /** Plays frames for a little over one measuring window, with one long frame that draws a slow entity. */
    @Test
    void publishesTheLongestFrameWithItsSlowestEntity() throws Exception {
        FrameProfiler.frameStart(false);
        FrameProfiler.frameStart(true);
        long end = System.nanoTime() + 2_200_000_000L;
        for (int frame = 0; System.nanoTime() < end; frame++) {
            FrameProfiler.begin(Section.ENTITIES);
            FrameProfiler.entityBegin();
            Thread.sleep(frame == 3 ? 40 : 1);
            FrameProfiler.entityEnd(frame == 3 ? "entity.minecraft.player" : "entity.minecraft.pig");
            FrameProfiler.end(Section.ENTITIES);
            FrameProfiler.begin(Section.SWAP);
            FrameProfiler.begin(Section.EVENTS);
            FrameProfiler.end(Section.EVENTS);
            FrameProfiler.end(Section.SWAP);
            FrameProfiler.frameStart(true);
        }

        Snapshot snapshot = FrameProfiler.latest();
        assertNotNull(snapshot);
        assertEquals("entity.minecraft.player", snapshot.worstEntity());
        assertTrue(snapshot.worstEntityMs() >= 40, "slowest entity ms: " + snapshot.worstEntityMs());
        assertTrue(snapshot.worstSectionMs()[Section.ENTITIES.ordinal()] >= 40);
        assertTrue(snapshot.maxMs() >= 40 && snapshot.maxMs() < 200, "max ms: " + snapshot.maxMs());
        assertTrue(snapshot.sectionMs()[Section.ENTITIES.ordinal()] > snapshot.sectionMs()[Section.OTHER.ordinal()]);

        Path log = FabricLoader.getInstance().getGameDir().resolve("logs").resolve("overdrive-profile.log");
        List<String> lines = List.of();
        for (int tries = 0; tries < 50 && (lines.isEmpty() || !lines.getLast().contains("fps=")); tries++) {
            Thread.sleep(20);
            lines = Files.readAllLines(log);
        }
        assertTrue(lines.get(0).contains(" gc=["), lines.get(0));
        assertTrue(lines.get(1).startsWith("jvmArgs="), lines.get(1));
        assertTrue(lines.getLast().contains("slowest entity player"), lines.getLast());

        int spike = 0;
        while (!lines.get(spike).matches(".* spike \\d+\\.\\dms \\(entities \\d+\\.\\d\\), \\d+ samples:")) {
            spike++;
        }
        assertTrue(lines.get(spike + 1).matches("  \\d+x entities: java\\.lang\\.Thread\\.sleep.*"
                + " < dev\\.overdrive\\.profiler\\.FrameProfilerTest\\.publishesTheLongestFrameWithItsSlowestEntity.*"),
                lines.get(spike + 1));
    }

    /** The frame in which a world is entered starts on a menu, where nothing is measured, and is often the longest. */
    @Test
    void samplesTheFrameThatEntersAWorld() throws Exception {
        FrameProfiler.frameStart(false);
        FrameProfiler.frameStart(false);
        FrameProfiler.begin(Section.PACKETS);
        Thread.sleep(60);
        FrameProfiler.end(Section.PACKETS);
        FrameProfiler.frameStart(true);

        Path log = FabricLoader.getInstance().getGameDir().resolve("logs").resolve("overdrive-profile.log");
        String found = null;
        for (int tries = 0; tries < 50 && found == null; tries++) {
            Thread.sleep(20);
            List<String> lines = Files.readAllLines(log);
            for (int i = 0; i + 1 < lines.size(); i++) {
                if (lines.get(i).matches(".* spike \\d+\\.\\dms \\(packets \\d+\\.\\d.*")) {
                    found = lines.get(i + 1);
                }
            }
        }
        assertNotNull(found, "no spike block for the frame that entered the world");
        assertTrue(found.matches("  \\d+x packets: java\\.lang\\.Thread\\.sleep.*"), found);
    }
}
