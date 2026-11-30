package dev.overdrive.compat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.management.ManagementFactory;
import org.junit.jupiter.api.Test;
import zako.opt.particle.Workers;

class HelperIdleTest {
    @Test
    void spinsBrieflyThenGivesWayThenNaps() {
        assertEquals(HelperIdle.Wait.SPIN, HelperIdle.waitAfter(0));
        assertEquals(HelperIdle.Wait.SPIN, HelperIdle.waitAfter(HelperIdle.SPIN_NANOS - 1));
        assertEquals(HelperIdle.Wait.YIELD, HelperIdle.waitAfter(HelperIdle.SPIN_NANOS));
        assertEquals(HelperIdle.Wait.NAP, HelperIdle.waitAfter(HelperIdle.YIELD_NANOS));
    }

    /** The real loop of the helper, patched by the mixin: with nothing to do it must stop using its core. */
    @Test
    void anIdleHelperLeavesItsCoreAndStillTakesWorkLater() throws Exception {
        Workers.Stream stream = new Workers.Stream(item -> { });
        Thread helper = new Thread(stream::work, "test-helper");
        helper.setDaemon(true);
        helper.start();

        Thread.sleep(300);
        long cpuNanos = ManagementFactory.getThreadMXBean().getThreadCpuTime(helper.threadId());
        stream.publish(3);
        long deadline = System.nanoTime() + 2_000_000_000L;
        while (stream.completed.get() < 3 && System.nanoTime() < deadline) {
            Thread.sleep(1);
        }
        stream.close(3);
        helper.join(2000);

        assertTrue(cpuNanos < 150_000_000L, "an idle helper used " + cpuNanos / 1_000_000 + " ms of CPU in 300 ms");
        assertEquals(3, stream.completed.get());
        assertTrue(!helper.isAlive(), "the helper did not finish");
    }
}
