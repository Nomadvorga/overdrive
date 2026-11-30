package dev.overdrive.profiler;

import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.util.List;
import java.util.stream.Collectors;

/** Total time the game has been stopped by the garbage collector. */
final class GcClock {
    // ZGC and Shenandoah also list their concurrent "Cycles", which do not stop the game.
    private static final List<GarbageCollectorMXBean> PAUSING = ManagementFactory.getGarbageCollectorMXBeans().stream()
            .filter(bean -> !bean.getName().contains("Cycles"))
            .toList();

    private GcClock() {
    }

    static String collectors() {
        return ManagementFactory.getGarbageCollectorMXBeans().stream()
                .map(GarbageCollectorMXBean::getName)
                .collect(Collectors.joining(", "));
    }

    /** False for ZGC and Shenandoah, which do their work beside the game and report "Pauses" separately. */
    static boolean stopsTheGame() {
        return ManagementFactory.getGarbageCollectorMXBeans().stream()
                .noneMatch(bean -> bean.getName().contains("Pauses"));
    }

    static long pauseMillis() {
        long total = 0;
        for (GarbageCollectorMXBean bean : PAUSING) {
            total += Math.max(0, bean.getCollectionTime());
        }
        return total;
    }
}
