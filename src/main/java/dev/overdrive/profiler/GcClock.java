package dev.overdrive.profiler;

import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.util.List;

/** Total time the game has been stopped by the garbage collector. */
final class GcClock {
    // ZGC and Shenandoah also list their concurrent "Cycles", which do not stop the game.
    private static final List<GarbageCollectorMXBean> PAUSING = ManagementFactory.getGarbageCollectorMXBeans().stream()
            .filter(bean -> !bean.getName().contains("Cycles"))
            .toList();

    private GcClock() {
    }

    static long pauseMillis() {
        long total = 0;
        for (GarbageCollectorMXBean bean : PAUSING) {
            total += Math.max(0, bean.getCollectionTime());
        }
        return total;
    }
}
