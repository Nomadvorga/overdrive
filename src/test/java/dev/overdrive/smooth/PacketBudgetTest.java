package dev.overdrive.smooth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.util.thread.ThreadExecutor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class PacketBudgetTest {
    private static final long MS = 1_000_000L;

    @BeforeEach
    void startOver() {
        PacketBudget.reset();
    }

    @Test
    void theFirstFrameRunsEverything() {
        assertFalse(PacketBudget.begin(-5 * MS));
    }

    @Test
    void aFrameGetsAsLongAsTheRestOfTheGameTookButAtLeastTheMinimum() {
        PacketBudget.begin(0);
        PacketBudget.end(0, false);

        // 1 ms since the last time: the minimum applies
        assertTrue(PacketBudget.begin(1 * MS));
        assertFalse(PacketBudget.spent(1 * MS + PacketBudget.MIN_SLICE_NANOS - 1));
        assertTrue(PacketBudget.spent(1 * MS + PacketBudget.MIN_SLICE_NANOS));
        PacketBudget.end(3 * MS, false);

        // a 30 FPS frame: 33 ms since the last time, so 33 ms of queued work may run
        assertTrue(PacketBudget.begin(36 * MS));
        assertFalse(PacketBudget.spent(68 * MS));
        assertTrue(PacketBudget.spent(69 * MS));
    }

    @Test
    void workThatWaitedTooLongIsRunInOneGo() {
        PacketBudget.begin(0);
        PacketBudget.end(0, false);
        long now = 0;
        int budgeted = 0;
        while (true) {
            now += MS;
            if (!PacketBudget.begin(now)) {
                break;
            }
            budgeted++;
            now += 2 * MS;
            PacketBudget.end(now, true);
        }

        // first left over at 3 ms, so the wait reaches 50 ms at the frame that starts at 55 ms
        assertEquals(18, budgeted);
        assertEquals(55 * MS, now);
    }

    @Test
    void theWorkClockStandsStillWhileWorkWaits() {
        PacketBudget.begin(0);
        PacketBudget.end(0, false);
        assertEquals(700, PacketBudget.workClock(700));

        PacketBudget.begin(1 * MS);
        PacketBudget.end(3 * MS, true);
        // the frame is drawn for 1.5 ms while work waits
        PacketBudget.begin(4 * MS + MS / 2);
        assertEquals(3 * MS, PacketBudget.workClock(4 * MS + MS / 2));
        PacketBudget.end(6 * MS, false);
        // nothing waited during this gap, so it counts
        PacketBudget.begin(9 * MS);
        assertEquals(9 * MS - (MS + MS / 2), PacketBudget.workClock(9 * MS));
    }

    @Test
    void reportsHowOftenWorkWasLeftOver() {
        assertNull(PacketBudget.takeStats());
        PacketBudget.begin(0);
        PacketBudget.end(0, false);
        PacketBudget.begin(1 * MS);
        PacketBudget.end(3 * MS, true);
        PacketBudget.begin(4 * MS);
        PacketBudget.end(6 * MS, true);
        PacketBudget.begin(7 * MS);
        PacketBudget.end(8 * MS, false);

        assertEquals("packets: 2 frames left queued work for the next frame, longest wait 4.0 ms", PacketBudget.takeStats());
        assertNull(PacketBudget.takeStats());
    }

    /** The loop of the mixin on a real task executor of the game: every task runs once, in order, over several frames. */
    @Test
    void aBurstRunsInOrderOverSeveralFrames() {
        Executor executor = new Executor();
        List<Integer> ran = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            int task = i;
            executor.send(() -> {
                ran.add(task);
                busyFor(MS / 2);
            });
        }

        PacketBudget.begin(System.nanoTime());
        PacketBudget.end(System.nanoTime(), false);
        int frames = 0;
        int mostInAFrame = 0;
        while (executor.getTaskCount() > 0) {
            busyFor(MS / 2);
            int before = ran.size();
            if (PacketBudget.begin(System.nanoTime())) {
                while (executor.runTask()) {
                    if (PacketBudget.spent(System.nanoTime())) {
                        break;
                    }
                }
            } else {
                while (executor.runTask()) {
                    // the game's own loop
                }
            }
            PacketBudget.end(System.nanoTime(), executor.getTaskCount() > 0);
            frames++;
            mostInAFrame = Math.max(mostInAFrame, ran.size() - before);
        }

        List<Integer> inOrder = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            inOrder.add(i);
        }
        assertEquals(inOrder, ran);
        // 20 ms of work in 2 ms shares: about 10 frames; one frame only if the budget did nothing
        assertTrue(frames >= 4, "the burst ran in " + frames + " frames");
        assertTrue(mostInAFrame <= 20, mostInAFrame + " tasks ran in one frame");
    }

    private static void busyFor(long nanos) {
        long end = System.nanoTime() + nanos;
        while (System.nanoTime() < end) {
            Thread.onSpinWait();
        }
    }

    private static final class Executor extends ThreadExecutor<Runnable> {
        private final Thread thread = Thread.currentThread();

        Executor() {
            super("test");
        }

        @Override
        public Runnable createTask(Runnable runnable) {
            return runnable;
        }

        @Override
        protected boolean canExecute(Runnable task) {
            return true;
        }

        @Override
        protected Thread getThread() {
            return thread;
        }
    }
}
