package dev.overdrive.compat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.caffeinemc.mods.sodium.client.render.chunk.compile.executor.ChunkBuilder;
import org.junit.jupiter.api.Test;

class BuilderPriorityTest {
    @Test
    void buildersRunAtNormalPriorityOnACpuWithRoomForThem() {
        assertEquals(Thread.NORM_PRIORITY, BuilderPriority.of(3, 12));
        assertEquals(Thread.NORM_PRIORITY, BuilderPriority.of(3, 8));
        assertEquals(3, BuilderPriority.of(3, 6), "on a small CPU Sodium's choice stays");
        assertEquals(7, BuilderPriority.of(7, 12), "a priority above normal is not lowered");
    }

    /** The patch in the stand-in for Sodium's class, with the mixin applied by Fabric Loader. */
    @Test
    void thePatchedBuilderStartsItsThreadsThatWay() {
        int expected = BuilderPriority.of(3, Runtime.getRuntime().availableProcessors());

        ChunkBuilder builder = new ChunkBuilder(3);

        assertEquals(3, builder.threads.size());
        for (Thread thread : builder.threads) {
            assertEquals(expected, thread.getPriority(), thread.getName());
        }
        assertTrue(BuilderPriority.used());
    }
}
