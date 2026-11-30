package dev.overdrive.preload;

import dev.overdrive.Overdrive;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Loads classes ahead of their first use. The game loads a class the first time it is needed, in the middle of a
 * frame: reading it from its jar and passing it through every mod's changes takes that frame 20 to 70 ms the first
 * time a hand, a villager or a menu is drawn. So this remembers which classes a session loaded after the game had
 * started, and at the next start loads them on a background thread as soon as the title screen is up.
 *
 * <p>Classes are loaded but not initialized: their static setup still runs at first use, on the thread the game
 * uses them on, exactly as without this.
 */
public final class Preloader {
    private static final String HEADER = "# Classes the game loaded after it had started. Overdrive loads them in the"
            + " background at the next start. Safe to delete.";
    private static final int MAX_NAMES = 60_000;
    private static final long READY_POLL_MILLIS = 500;
    private static final long RECORD_MILLIS = 30_000;
    /** Longest wait for the game's start; a start with a hundred mods takes about a minute. */
    private static final long START_TIMEOUT_MILLIS = 180_000;

    /** @param nanos how long loading took */
    record Result(int loaded, int alreadyLoaded, int failed, long nanos) {
        String describe() {
            return String.format(Locale.ROOT, "preload: %d classes loaded ahead of use in %.1f s (%d were loaded already, %d could"
                    + " not be loaded)", loaded, nanos / 1e9, alreadyLoaded, failed);
        }
    }

    private final Path file;
    private final ClassLoader loader;
    private final Predicate<String> isLoaded;
    private String[] index = new String[0];
    private BitSet startup = new BitSet();
    private final Set<String> kept = new HashSet<>();
    private int written = -1;

    Preloader(Path file, ClassLoader loader, Predicate<String> isLoaded) {
        this.file = file;
        this.loader = loader;
        this.isLoaded = isLoaded;
    }

    /**
     * Starts the background thread.
     *
     * @param gameStarted becomes true once the game has finished loading and shows its first screen
     * @param note receives one line about what was preloaded
     */
    public static void start(Path file, BooleanSupplier gameStarted, Consumer<String> note) {
        ClassLoader loader = Preloader.class.getClassLoader();
        Predicate<String> isLoaded = LoadedClasses.of(loader);
        if (isLoaded == null) {
            Overdrive.LOG.warn("preload is off: this Fabric Loader does not tell which classes are loaded");
            note.accept("preload: off, this Fabric Loader does not tell which classes are loaded");
            return;
        }
        Preloader preloader = new Preloader(file, loader, isLoaded);
        // Normal priority on purpose: a class is transformed under a lock the render thread may need next, and a
        // low-priority thread that loses its core while holding it would stall the game.
        Thread thread = new Thread(() -> preloader.run(gameStarted, note), "Overdrive preload");
        thread.setDaemon(true);
        thread.start();
    }

    private void run(BooleanSupplier gameStarted, Consumer<String> note) {
        try {
            stage("waiting for the game to finish loading");
            if (!awaitStart(gameStarted, START_TIMEOUT_MILLIS)) {
                note.accept(String.format(Locale.ROOT, "preload: the game did not report its start within %d s, going"
                        + " ahead anyway", START_TIMEOUT_MILLIS / 1000));
            }
            stage("listing the classes of the game and the mods");
            long start = System.nanoTime();
            String[] names = new String[0];
            try {
                List<Path> roots = ClassIndex.roots();
                names = ClassIndex.names(roots);
                note.accept(String.format(Locale.ROOT, "preload: %d class names found in %d jars and folders in %.1f s",
                        names.length, roots.size(), (System.nanoTime() - start) / 1e9));
            } catch (RuntimeException | LinkageError e) {
                // Without the list nothing new can be recorded, but what the last session recorded still loads.
                Overdrive.LOG.warn("preload cannot list the classes", e);
                note.accept("preload: cannot list the classes, this session records nothing: " + e);
            }
            stage("loading the classes of the last session");
            Result result = preload(names);
            Overdrive.LOG.info(result.describe());
            note.accept(result.describe());
            stage(null);
            Runtime.getRuntime().addShutdownHook(new Thread(this::record, "Overdrive preload record"));
            while (true) {
                Thread.sleep(RECORD_MILLIS);
                record();
            }
        } catch (InterruptedException e) {
            // the game is closing
        } catch (Throwable e) {
            Overdrive.LOG.warn("preload stopped", e);
            StackTraceElement[] trace = e.getStackTrace();
            note.accept("preload stopped while " + stage + ": " + e + (trace.length == 0 ? "" : " at " + trace[0]));
            stage(null);
        }
    }

    /**
     * Waits until the game says it has started, but never longer than {@code timeoutMillis}: the answer comes from
     * the game's own fields, read from another thread, and a mod that keeps a loading screen up or a failing read
     * must not keep preloading waiting for the whole session.
     *
     * @return false when the time ran out
     */
    static boolean awaitStart(BooleanSupplier gameStarted, long timeoutMillis) throws InterruptedException {
        long deadline = System.nanoTime() + timeoutMillis * 1_000_000;
        while (System.nanoTime() < deadline) {
            try {
                if (gameStarted.getAsBoolean()) {
                    return true;
                }
            } catch (RuntimeException | LinkageError e) {
                // asked again at the next poll
            }
            Thread.sleep(Math.min(READY_POLL_MILLIS, Math.max(1, timeoutMillis)));
        }
        return false;
    }

    private static volatile String stage;
    private static volatile long stageStart;

    private static void stage(String now) {
        stageStart = System.nanoTime();
        stage = now;
    }

    /** What the preload thread is busy with and for how long, or null when it has finished or is off. */
    public static String status() {
        String now = stage;
        return now == null ? null
                : String.format(Locale.ROOT, "preload: %s, for %.0f s now", now, (System.nanoTime() - stageStart) / 1e9);
    }

    /**
     * Notes which of the classes in {@code index} the start-up loaded, then loads what the last session recorded.
     * Call once, when the game has started.
     */
    synchronized Result preload(String[] index) {
        this.index = index;
        startup = loadedNow();
        long start = System.nanoTime();
        int loaded = 0;
        int already = 0;
        int failed = 0;
        for (String name : read(file)) {
            if (isLoaded.test(name)) {
                already++;
                continue;
            }
            try {
                Class.forName(name, false, loader);
                kept.add(name);
                loaded++;
            } catch (VirtualMachineError e) {
                throw e;
            } catch (Throwable e) {
                // removed or changed by a mod update: it drops out of the record
                failed++;
            }
        }
        return new Result(loaded, already, failed, System.nanoTime() - start);
    }

    /** Writes the classes loaded since the start-up, by the game or by {@link #preload}, when that set has grown. */
    synchronized void record() {
        Set<String> names = new TreeSet<>(kept);
        BitSet now = loadedNow();
        now.andNot(startup);
        for (int i = now.nextSetBit(0); i >= 0 && names.size() < MAX_NAMES; i = now.nextSetBit(i + 1)) {
            names.add(index[i]);
        }
        if (names.size() == written) {
            return;
        }
        try {
            write(file, names);
            written = names.size();
        } catch (IOException | RuntimeException e) {
            Overdrive.LOG.warn("cannot write {}: {}", file, e.toString());
        }
    }

    private BitSet loadedNow() {
        BitSet loaded = new BitSet(index.length);
        for (int i = 0; i < index.length; i++) {
            if (isLoaded.test(index[i])) {
                loaded.set(i);
            }
        }
        return loaded;
    }

    static List<String> read(Path file) {
        List<String> names = new ArrayList<>();
        if (!Files.isRegularFile(file)) {
            return names;
        }
        try {
            for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                String name = line.trim();
                if (!name.isEmpty() && !name.startsWith("#") && names.size() < MAX_NAMES) {
                    names.add(name);
                }
            }
        } catch (IOException | RuntimeException e) {
            names.clear();
        }
        return names;
    }

    static void write(Path file, Collection<String> names) throws IOException {
        Files.createDirectories(file.getParent());
        List<String> lines = new ArrayList<>(names.size() + 1);
        lines.add(HEADER);
        lines.addAll(names);
        // Written beside the file and moved over it, so a game killed half-way leaves the old record whole.
        Path fresh = file.resolveSibling(file.getFileName() + ".new");
        Files.write(fresh, lines, StandardCharsets.UTF_8);
        Files.move(fresh, file, StandardCopyOption.REPLACE_EXISTING);
    }
}
