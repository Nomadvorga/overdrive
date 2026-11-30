package dev.overdrive.compat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import zako.opt.gl.ImmediateRing;

/** The patch at work in the stand-in for ZakoOpt's class, with the mixin applied by Fabric Loader. */
class RingSizesTest {
    private static final int MB = 1 << 20;

    private static Map<String, Integer> saved(Path file, Map<String, Integer> expected) throws Exception {
        // the record is written by short-lived threads, one per change
        long deadline = System.nanoTime() + 10_000_000_000L;
        while (!RingSizes.load(file).equals(expected) && System.nanoTime() < deadline) {
            Thread.sleep(20);
        }
        return RingSizes.load(file);
    }

    /** Two game starts: the first grows a buffer during play, the second starts it at that size. */
    @Test
    void aBufferStartsAtTheSizeItReachedLastTime(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("overdrive").resolve("ring-sizes.properties");
        List<String> notes = new CopyOnWriteArrayList<>();
        VertexFormat entities = VertexFormats.POSITION_COLOR_TEXTURE_OVERLAY_LIGHT_NORMAL;
        VertexFormat lines = VertexFormats.LINES;
        String entitiesName = entities.toString();

        RingSizes.start(file, notes::add);
        assertEquals(4 * MB, ImmediateRing.segmentSize(entities), "nothing is remembered yet");
        assertEquals(4 * MB, ImmediateRing.segmentSize(lines));
        ImmediateRing.endFrame(entities, 20 * MB);
        assertEquals(32 * MB, ImmediateRing.segmentSize(entities));
        assertTrue(RingSizes.used());
        assertEquals(1, notes.size(), notes.toString());
        assertTrue(notes.get(0).matches("ring: ZakoOpt's buffer for \\Q" + entitiesName + "\\E set up at 3x32 MB in"
                + " \\d+\\.\\d ms \\(grown during play from 3x4 MB\\)"), notes.get(0));
        Map<String, Integer> expected = Map.of(entitiesName, 32 * MB, lines.toString(), 4 * MB);
        assertEquals(expected, saved(file, expected));

        // the next game start: the stand-in forgets its buffers as a new process would
        java.lang.reflect.Field rings = ImmediateRing.class.getDeclaredField("RINGS");
        rings.setAccessible(true);
        ((Map<?, ?>) rings.get(null)).clear();
        notes.clear();
        RingSizes.start(file, notes::add);

        assertEquals(32 * MB, ImmediateRing.segmentSize(entities));
        assertEquals(4 * MB, ImmediateRing.segmentSize(lines));
        assertEquals(1, notes.size(), notes.toString());
        assertTrue(notes.get(0).endsWith("(at once, the size it reached last time)"), notes.get(0));
    }

    @Test
    void aRecordThatMakesNoSenseIsIgnored(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("ring-sizes.properties");
        Files.writeString(file, "huge=2000000000\nnegative=-5\nsmall=1024\nwords=many\nbig=" + 128 * MB + "\nfine=" + 16 * MB + "\n");

        RingSizes.start(file, text -> { });

        assertEquals(4 * MB, RingSizes.initial(4 * MB, "huge"));
        assertEquals(4 * MB, RingSizes.initial(4 * MB, "negative"));
        assertEquals(4 * MB, RingSizes.initial(4 * MB, "small"));
        assertEquals(4 * MB, RingSizes.initial(4 * MB, "words"));
        assertEquals(4 * MB, RingSizes.initial(4 * MB, "never seen"));
        assertEquals(16 * MB, RingSizes.initial(4 * MB, "fine"));
        assertEquals(RingSizes.MAX_START_BYTES, RingSizes.initial(4 * MB, "big"), "a start above the limit");
    }
}
