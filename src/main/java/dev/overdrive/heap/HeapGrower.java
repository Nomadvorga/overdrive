package dev.overdrive.heap;

import dev.overdrive.Overdrive;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Brings the Java heap to most of its full size at start-up, on a background thread. A launcher usually starts the
 * game with a small heap that the JVM enlarges when it runs out, and with ZGC the thread that runs out is the one that
 * fetches the new memory from the system: the render thread, in the middle of a frame, right after joining a busy
 * server. Filling the heap once ahead of time makes the JVM fetch that memory here instead.
 *
 * <p>The JVM hands memory it has not used for five minutes back to the system, so the size is checked once a minute
 * and, in a quiet moment, brought back up slowly.
 */
public final class HeapGrower {
    private static final long MB = 1L << 20;
    /**
     * Above ZGC's limit for a "large" object (4 MB): each array gets memory of its own, which the collector never
     * copies while the filler holds it and takes back whole afterwards, to hand out again for objects of any size.
     */
    private static final int CHUNK_BYTES = (int) (8 * MB);
    private static final long CHECK_MILLIS = 60_000;
    /**
     * Fill rate when growing again during play. While the filler runs, the game's own allocations fetch new memory
     * too, so it has to be several times faster than the game (about 250 MB a second in a crowd); faster than this
     * only takes memory bandwidth from the game.
     */
    private static final long REGROW_BYTES_PER_SECOND = 1024 * MB;

    /** What the grower needs to know about memory; the real one is {@link #JVM}. */
    interface Memory {
        long max();

        long committed();

        long used();

        /** Physical memory of the machine that a program can still get, or -1 when unknown. */
        long freeRam();
    }

    static final Memory JVM = new Memory() {
        // Only Windows counts memory it can free at once (file cache) as free; elsewhere the figure is near zero on
        // a healthy machine and says nothing.
        private final com.sun.management.OperatingSystemMXBean os =
                System.getProperty("os.name", "").startsWith("Windows")
                        && ManagementFactory.getOperatingSystemMXBean() instanceof com.sun.management.OperatingSystemMXBean bean
                        ? bean : null;

        @Override
        public long max() {
            return Runtime.getRuntime().maxMemory();
        }

        @Override
        public long committed() {
            return Runtime.getRuntime().totalMemory();
        }

        @Override
        public long used() {
            Runtime runtime = Runtime.getRuntime();
            return runtime.totalMemory() - runtime.freeMemory();
        }

        @Override
        public long freeRam() {
            try {
                // The second figure is what Windows still lets programs reserve (memory plus page file). If the
                // JVM asks for more than that, ZGC lowers its largest heap for the rest of the session.
                return os == null ? -1 : Math.min(os.getFreeMemorySize(), os.getFreeSwapSpaceSize());
            } catch (RuntimeException | LinkageError e) {
                return -1;
            }
        }
    };

    enum End {
        /** The heap has the wanted size. */
        REACHED,
        /** The machine is running out of free memory. */
        RAM_LOW,
        /** The JVM refused an allocation. */
        REFUSED
    }

    record Result(End end, long fromBytes, long toBytes, long nanos) {
        String describe(boolean again) {
            String size = String.format(Locale.ROOT, "from %d to %d MB in %.1f s", fromBytes / MB, toBytes / MB, nanos / 1e9);
            String start = again ? "heap: the JVM had given memory back, grown again " : "heap: grown ";
            return switch (end) {
                case REACHED -> start + size;
                case RAM_LOW -> start + size + ", stopped there: the computer is low on free memory";
                case REFUSED -> start + size + ", stopped there: the JVM refused more";
            };
        }
    }

    /** The sizes the grower works with, all from the largest heap the JVM may use. */
    record Plan(long target, long reserve, long ramFloor) {
        /** @return null when the heap is too small to fill part of it safely */
        static Plan of(long max) {
            if (max == Long.MAX_VALUE || max < 3072 * MB) {
                return null;
            }
            // What stays free for the game while the filler holds its memory.
            long reserve = Math.max(1536 * MB, max / 5);
            return new Plan(max - reserve, reserve, 1536 * MB);
        }
    }

    private HeapGrower() {
    }

    /**
     * Starts the background thread, when the collector is ZGC and the heap is large enough.
     *
     * @param note receives one line per growth
     */
    public static void start(Consumer<String> note) {
        if (!zgc()) {
            Overdrive.LOG.info("heap: nothing to do, the garbage collector is not ZGC");
            return;
        }
        Plan plan = Plan.of(JVM.max());
        if (plan == null) {
            Overdrive.LOG.info("heap: nothing to do, the largest heap is below 3 GB");
            return;
        }
        long ram = totalRam();
        if (ram > 0 && plan.target() > ram / 4 * 3) {
            // A heap limit near or above the machine's memory: filling it would push other programs to disk.
            Overdrive.LOG.info("heap: nothing to do, the largest heap is too close to the computer's memory");
            return;
        }
        // Normal priority: a thread that loses its core inside the JVM's memory code can hold up the render thread.
        Thread thread = new Thread(() -> run(plan, note), "Overdrive heap");
        thread.setDaemon(true);
        thread.start();
    }

    /** Physical memory of the machine, or -1 when unknown. */
    private static long totalRam() {
        try {
            return ManagementFactory.getOperatingSystemMXBean() instanceof com.sun.management.OperatingSystemMXBean os
                    ? os.getTotalMemorySize() : -1;
        } catch (RuntimeException | LinkageError e) {
            return -1;
        }
    }

    static boolean zgc() {
        for (GarbageCollectorMXBean bean : ManagementFactory.getGarbageCollectorMXBeans()) {
            if (bean.getName().startsWith("ZGC")) {
                return true;
            }
        }
        return false;
    }

    private static void run(Plan plan, Consumer<String> note) {
        try {
            if (JVM.committed() >= plan.target()) {
                say(note, String.format(Locale.ROOT, "heap: already at %d MB, nothing to grow", JVM.committed() / MB));
            } else {
                say(note, grow(JVM, plan, 0).describe(false));
                // The filler's memory is garbage now; collecting it at once gives the game the whole heap back.
                System.gc();
            }
            while (true) {
                Thread.sleep(CHECK_MILLIS);
                // Only after the JVM has returned a good part, and only while the game uses little: then the filler
                // can hold its memory without the game coming near the end of the heap.
                if (JVM.committed() < plan.target() - plan.target() / 4 && JVM.used() < plan.target() / 2) {
                    Result result = grow(JVM, plan, REGROW_BYTES_PER_SECOND);
                    if (result.toBytes() > result.fromBytes()) {
                        say(note, result.describe(true));
                    }
                }
            }
        } catch (InterruptedException e) {
            // the game is closing
        } catch (Throwable e) {
            Overdrive.LOG.warn("heap growing stopped", e);
            note.accept("heap: stopped: " + e);
        }
    }

    private static void say(Consumer<String> note, String text) {
        Overdrive.LOG.info(text);
        note.accept(text);
    }

    /**
     * Fills the heap with arrays until the JVM has fetched {@code plan.target()} bytes of memory for it, then lets
     * go of them. The target lies {@code plan.reserve()} below the largest heap, and the heap in use never exceeds
     * what the JVM has fetched, so the game keeps at least the reserve the whole time. Stops early rather than leave
     * the machine less than {@code plan.ramFloor()} of free memory.
     *
     * @param bytesPerSecond fill rate, or 0 for as fast as possible
     */
    static Result grow(Memory memory, Plan plan, long bytesPerSecond) throws InterruptedException {
        long start = System.nanoTime();
        long from = memory.committed();
        List<byte[]> held = new ArrayList<>();
        End end;
        try {
            while (true) {
                if (memory.committed() >= plan.target()) {
                    end = End.REACHED;
                    break;
                }
                long freeRam = memory.freeRam();
                if (freeRam >= 0 && freeRam < plan.ramFloor()) {
                    end = End.RAM_LOW;
                    break;
                }
                held.add(new byte[CHUNK_BYTES]);
                if (bytesPerSecond > 0) {
                    long due = start + (long) (held.size() * (double) CHUNK_BYTES / bytesPerSecond * 1e9);
                    long wait = due - System.nanoTime();
                    if (wait > 1_000_000) {
                        Thread.sleep(wait / 1_000_000);
                    }
                }
            }
        } catch (OutOfMemoryError e) {
            end = End.REFUSED;
        } finally {
            held.clear();
        }
        return new Result(end, from, memory.committed(), System.nanoTime() - start);
    }
}
