package dev.overdrive.profiler;

import dev.overdrive.brains.ClientBrains;
import dev.overdrive.compat.BuilderPriority;
import dev.overdrive.compat.HelperIdle;
import dev.overdrive.compat.RingSizes;
import dev.overdrive.preload.Preloader;
import dev.overdrive.smooth.PacketBudget;
import java.io.BufferedWriter;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;

/** Writes {@code logs/overdrive-profile.log} off the render thread; the file starts fresh every launch. */
final class ProfileLog {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final ExecutorService WRITER = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "Overdrive profile log");
        thread.setDaemon(true);
        return thread;
    });

    private static final int PROFILE_LINES = 24;
    private static final int HOT_LINES = 14;

    private static BufferedWriter out;
    /** The short log; see {@link Summary}. */
    private static BufferedWriter summaryOut;
    private static final Summary summary = new Summary();
    private static boolean helpersNoted;
    private static boolean brainsNoted;
    private static boolean buildersNoted;
    private static boolean ringNoted;
    /** False until the header is written; notes that come earlier wait in {@link #early}. */
    private static boolean open;
    private static final List<String> early = new ArrayList<>();

    private static final com.sun.management.ThreadMXBean ALLOCATIONS =
            ManagementFactory.getThreadMXBean() instanceof com.sun.management.ThreadMXBean bean ? bean : null;
    private static long allocatedBytes = -1;
    private static long allocatedAtNanos;

    private ProfileLog() {
    }

    static void start() {
        WRITER.execute(() -> {
            try {
                Path file = FabricLoader.getInstance().getGameDir().resolve("logs").resolve("overdrive-profile.log");
                Files.createDirectories(file.getParent());
                out = Files.newBufferedWriter(file);
                Runtime runtime = Runtime.getRuntime();
                String machine = "java=" + System.getProperty("java.version")
                        + " cpuThreads=" + runtime.availableProcessors()
                        + " maxHeapMb=" + runtime.maxMemory() / (1024 * 1024)
                        + " os=" + System.getProperty("os.name")
                        + " gc=[" + GcClock.collectors() + "]";
                String jvmArgs = "jvmArgs=" + ManagementFactory.getRuntimeMXBean().getInputArguments().stream()
                        .filter(arg -> arg.startsWith("-X"))
                        .collect(Collectors.joining(" "));
                line(machine);
                line(jvmArgs);
                startSummary(file.resolveSibling("overdrive-summary.log"), machine, jvmArgs);
                if (GcClock.stopsTheGame()) {
                    line("this garbage collector stops the game while it works; the JVM argument -XX:+UseZGC avoids that");
                }
                line("mods=" + FabricLoader.getInstance().getAllMods().stream()
                        .map(ModContainer::getMetadata)
                        .filter(mod -> !mod.getId().startsWith("fabric-") && !mod.getType().equals("builtin"))
                        .map(mod -> mod.getId() + " " + mod.getVersion().getFriendlyString())
                        .sorted()
                        .collect(Collectors.joining(", ")));
                line("times are average ms per frame, exclusive; one line per 2 s while in a world");
                line("a 'spike' line follows every frame of 15 ms or more: its sections, then the code it was seen in"
                        + " (samples, section, innermost call first; indented lines split the line above)");
                line("a 'profile' block follows every 30 s in a world: the same, for all frames together, as shares of the time");
                line("each profile block ends with the methods the samples were taken in (innermost call, then the callers it"
                        + " was reached from most often, and their part of its samples when there were others)");
                line("heap= is used/committed memory, alloc= is what the render thread alone allocates");
                line("a 'stalled' line means the render thread could not be looked at for that long: it was not running,"
                        + " or was busy inside the JVM");
            } catch (IOException | RuntimeException e) {
                System.err.println("[Overdrive] profile log disabled: " + e);
                out = null;
            }
            open = true;
            for (String note : early) {
                try {
                    line(note);
                } catch (IOException e) {
                    out = null;
                }
                summaryLine(note);
            }
            early.clear();
        });
    }

    private static void startSummary(Path file, String machine, String jvmArgs) {
        try {
            summaryOut = Files.newBufferedWriter(file);
            summaryLine("overdrive=" + FabricLoader.getInstance().getModContainer("overdrive")
                    .map(mod -> mod.getMetadata().getVersion().getFriendlyString()).orElse("?") + " " + machine);
            summaryLine(jvmArgs);
            summaryLine("the short log: every 30 s in a world, the frame rate, where an average frame went (ms and share),"
                    + " the three longest frames with the code they were seen in, and the methods the render thread was"
                    + " sampled in most (innermost call, then the callers it was reached from most often, and their part"
                    + " of its samples when there were others)");
        } catch (IOException | RuntimeException e) {
            summaryOut = null;
        }
    }

    /** One line from another part of the mod, e.g. what was preloaded; written to both logs. */
    static void note(String text) {
        String time = LocalTime.now().format(TIME);
        WRITER.execute(() -> {
            if (!open) {
                early.add(time + " " + text);
                return;
            }
            try {
                line(time + " " + text);
                summaryLine(time + " " + text);
            } catch (IOException e) {
                out = null;
            }
        });
    }

    /** Megabytes a second the calling thread has allocated since the last call, or -1 when that cannot be told. */
    private static double allocationRate() {
        if (ALLOCATIONS == null) {
            return -1;
        }
        long now = System.nanoTime();
        long bytes;
        try {
            bytes = ALLOCATIONS.getCurrentThreadAllocatedBytes();
        } catch (RuntimeException | LinkageError e) {
            return -1;
        }
        long before = allocatedBytes;
        long elapsed = now - allocatedAtNanos;
        allocatedBytes = bytes;
        allocatedAtNanos = now;
        // Menus are not measured, so after one the last reading is old and covers more than this window.
        return before < 0 || bytes < 0 || elapsed > 3_000_000_000L ? -1 : (bytes - before) / 1048576.0 / (elapsed / 1e9);
    }

    /** @param windowSeconds how long the snapshot's window was */
    static void write(Snapshot snapshot, double windowSeconds) {
        String time = LocalTime.now().format(TIME);
        Runtime runtime = Runtime.getRuntime();
        long committedMb = runtime.totalMemory() >> 20;
        long usedMb = committedMb - (runtime.freeMemory() >> 20);
        double allocMb = allocationRate();
        WRITER.execute(() -> {
            try {
                if (!helpersNoted && HelperIdle.used()) {
                    helpersNoted = true;
                    String note = time + " helpers: ZakoOpt's helper threads are patched, they leave their core when idle";
                    line(note);
                    summaryLine(note);
                }
                if (!buildersNoted && BuilderPriority.used()) {
                    buildersNoted = true;
                    String note = time + " builders: Sodium's chunk threads are patched, they run at normal priority";
                    line(note);
                    summaryLine(note);
                }
                if (!ringNoted && RingSizes.used()) {
                    ringNoted = true;
                    String note = time + " ring: ZakoOpt's draw buffers are patched, they start at the size they reached"
                            + " last time";
                    line(note);
                    summaryLine(note);
                }
                if (!brainsNoted && ClientBrains.used()) {
                    brainsNoted = true;
                    String note = time + " brains: villagers and other entities with an AI get it without tasks in this world";
                    line(note);
                    summaryLine(note);
                }
                String heap = usedMb + "/" + committedMb + "MB";
                line(time + " " + snapshot.logLine() + " | heap=" + heap
                        + (allocMb < 0 ? "" : String.format(Locale.ROOT, " alloc=%.0fMB/s", allocMb)));
                summary.window(snapshot, windowSeconds, heap, allocMb);
            } catch (IOException e) {
                out = null;
            }
        });
    }

    /** One long frame: its length without the FPS limiter, its sections, and where the sampler saw it. */
    static void spike(double ms, double[] sectionMs, SpikeSampler.Spike spike) {
        String time = LocalTime.now().format(TIME);
        WRITER.execute(() -> {
            try {
                line(String.format(Locale.ROOT, "%s spike %.1fms (%s), %d samples:",
                        time, ms, Snapshot.sections(sectionMs, Integer.MAX_VALUE), spike.samples().size()));
                if (spike.stall() != null) {
                    line(spike.stall());
                }
                List<String> places = SpikeSampler.describe(spike.samples());
                for (String place : places) {
                    line(place);
                }
                summary.spike(time, ms, sectionMs, places.isEmpty() ? null : places.get(0));
            } catch (IOException e) {
                out = null;
            }
        });
    }

    /** Where the render thread's time went in all frames of the last stretch of play. */
    static void profile(SpikeSampler.Profile profile, long seconds) {
        String time = LocalTime.now().format(TIME);
        String packets = PacketBudget.takeStats();
        String preload = Preloader.status();
        WRITER.execute(() -> {
            try {
                if (packets != null) {
                    line(time + " " + packets);
                }
                if (preload != null) {
                    line(time + " " + preload);
                }
                line(String.format(Locale.ROOT, "%s profile of %d s in a world, %d samples (shares of the render thread's time):",
                        time, seconds, profile.count()));
                for (String place : profile.shares(PROFILE_LINES)) {
                    line(place);
                }
                line("  hottest methods:");
                for (String place : profile.hottest(HOT_LINES)) {
                    line(place);
                }
                for (String text : summary.take(time, profile, packets, preload)) {
                    summaryLine(text);
                }
            } catch (IOException e) {
                out = null;
            }
        });
    }

    private static void summaryLine(String text) {
        if (summaryOut != null) {
            try {
                summaryOut.write(text);
                summaryOut.newLine();
                summaryOut.flush();
            } catch (IOException e) {
                summaryOut = null;
            }
        }
    }

    private static void line(String text) throws IOException {
        if (out != null) {
            out.write(text);
            out.newLine();
            out.flush();
        }
    }
}
