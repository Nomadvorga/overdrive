package dev.overdrive.heap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class HeapGrowerTest {
    private static final long MB = 1L << 20;

    /** A heap that grows by what is allocated, as the JVM's does, without being one. */
    private static final class FakeMemory implements HeapGrower.Memory {
        long max = 8128 * MB;
        long committed = 512 * MB;
        long gameUses = 300 * MB;
        long freeRam = 9000 * MB;
        long ramPerCheck;
        int checks;

        @Override
        public long max() {
            return max;
        }

        @Override
        public long committed() {
            // each look stands for one more array of 8 MB held by the filler
            checks++;
            long used = gameUses + (checks - 1) * 8 * MB;
            committed = Math.max(committed, used);
            return committed;
        }

        @Override
        public long used() {
            return gameUses + checks * 8 * MB;
        }

        @Override
        public long freeRam() {
            freeRam -= ramPerCheck;
            return freeRam;
        }
    }

    @Test
    void plansFromTheLargestHeap() {
        HeapGrower.Plan plan = HeapGrower.Plan.of(8128 * MB);
        assertNotNull(plan);
        assertEquals(8128 * MB / 5, plan.reserve());
        assertEquals(8128 * MB - plan.reserve(), plan.target());

        assertEquals(1536 * MB, HeapGrower.Plan.of(4096 * MB).reserve());
        assertNull(HeapGrower.Plan.of(2048 * MB), "a 2 GB heap has no room to fill safely");
        assertNull(HeapGrower.Plan.of(Long.MAX_VALUE), "no limit means nothing to aim for");
    }

    @Test
    void stopsWhenTheMachineRunsLowOnMemory() throws Exception {
        FakeMemory memory = new FakeMemory();
        memory.max = 64 * MB;
        memory.committed = 8 * MB;
        memory.gameUses = 4 * MB;
        memory.freeRam = 2000 * MB;
        memory.ramPerCheck = 300 * MB;
        HeapGrower.Plan plan = new HeapGrower.Plan(48 * MB, 16 * MB, 1536 * MB);

        HeapGrower.Result result = HeapGrower.grow(memory, plan, 0);

        assertEquals(HeapGrower.End.RAM_LOW, result.end());
        assertTrue(result.toBytes() < plan.target(), "it went on to " + result.toBytes() / MB + " MB");
        assertTrue(result.describe(false).matches("heap: grown from 8 to \\d+ MB in \\d+\\.\\d s, stopped there: the computer"
                + " is low on free memory"), result.describe(false));
    }

    /** The real thing, on the real collector: the test JVM starts with a small heap that may grow to 4 GB. */
    @Test
    void growsTheRealHeapAndKeepsItAfterACollection() throws Exception {
        assertTrue(HeapGrower.zgc(), "the tests must run on ZGC, see build.gradle");
        HeapGrower.Memory jvm = HeapGrower.JVM;
        long before = jvm.committed();
        long usedBefore = jvm.used();
        // One more gigabyte than the tests before this one have made the heap, whatever that is.
        HeapGrower.Plan plan = new HeapGrower.Plan(before + 1024 * MB, 1024 * MB, 0);
        assertTrue(plan.target() <= jvm.max() - plan.reserve(), "the heap is already at " + before / MB + " MB");

        HeapGrower.Result result = HeapGrower.grow(jvm, plan, 0);

        assertEquals(HeapGrower.End.REACHED, result.end());
        assertTrue(jvm.committed() >= plan.target(), "only " + jvm.committed() / MB + " MB");
        assertTrue(jvm.committed() <= plan.target() + 64 * MB,
                "went " + (jvm.committed() - plan.target()) / MB + " MB past the target, into the reserve");

        // What the filler held is garbage now: after a collection the heap is free again and still as large.
        System.gc();
        assertTrue(jvm.used() < usedBefore + 512 * MB, jvm.used() / MB + " MB still in use");
        assertTrue(jvm.committed() >= plan.target(), "the JVM gave the memory back at once");
    }

    @Test
    void growsSlowlyWhenAskedTo() throws Exception {
        FakeMemory memory = new FakeMemory();
        memory.max = 64 * MB;
        memory.committed = 8 * MB;
        memory.gameUses = 4 * MB;
        HeapGrower.Plan plan = new HeapGrower.Plan(48 * MB, 16 * MB, 1536 * MB);

        long start = System.nanoTime();
        HeapGrower.Result result = HeapGrower.grow(memory, plan, 100 * MB);
        double seconds = (System.nanoTime() - start) / 1e9;

        assertEquals(HeapGrower.End.REACHED, result.end());
        // about 44 MB at 100 MB a second
        assertTrue(seconds > 0.3 && seconds < 3, "took " + seconds + " s");
    }
}
