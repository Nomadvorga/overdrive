package dev.overdrive.profiler;

import dev.overdrive.compat.HelperIdle;
import java.io.BufferedWriter;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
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

    private static BufferedWriter out;
    private static boolean helpersNoted;

    private ProfileLog() {
    }

    static void start() {
        WRITER.execute(() -> {
            try {
                Path file = FabricLoader.getInstance().getGameDir().resolve("logs").resolve("overdrive-profile.log");
                Files.createDirectories(file.getParent());
                out = Files.newBufferedWriter(file);
                Runtime runtime = Runtime.getRuntime();
                line("java=" + System.getProperty("java.version")
                        + " cpuThreads=" + runtime.availableProcessors()
                        + " maxHeapMb=" + runtime.maxMemory() / (1024 * 1024)
                        + " os=" + System.getProperty("os.name")
                        + " gc=[" + GcClock.collectors() + "]");
                line("jvmArgs=" + ManagementFactory.getRuntimeMXBean().getInputArguments().stream()
                        .filter(arg -> arg.startsWith("-X"))
                        .collect(Collectors.joining(" ")));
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
                line("a 'stalled' line means the render thread could not be looked at for that long: it was not running,"
                        + " or was busy inside the JVM");
            } catch (IOException | RuntimeException e) {
                System.err.println("[Overdrive] profile log disabled: " + e);
                out = null;
            }
        });
    }

    static void write(Snapshot snapshot) {
        String time = LocalTime.now().format(TIME);
        WRITER.execute(() -> {
            try {
                if (!helpersNoted && HelperIdle.used()) {
                    helpersNoted = true;
                    line(time + " helpers: ZakoOpt's helper threads are patched, they leave their core when idle");
                }
                line(time + " " + snapshot.logLine());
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
                for (String place : SpikeSampler.describe(spike.samples())) {
                    line(place);
                }
            } catch (IOException e) {
                out = null;
            }
        });
    }

    /** Where the render thread's time went in all frames of the last stretch of play. */
    static void profile(SpikeSampler.Profile profile, long seconds) {
        String time = LocalTime.now().format(TIME);
        WRITER.execute(() -> {
            try {
                line(String.format(Locale.ROOT, "%s profile of %d s in a world, %d samples (shares of the render thread's time):",
                        time, seconds, profile.count()));
                for (String place : profile.shares(PROFILE_LINES)) {
                    line(place);
                }
            } catch (IOException e) {
                out = null;
            }
        });
    }

    private static void line(String text) throws IOException {
        if (out != null) {
            out.write(text);
            out.newLine();
            out.flush();
        }
    }
}
