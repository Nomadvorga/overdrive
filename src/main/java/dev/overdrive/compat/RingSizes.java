package dev.overdrive.compat;

import dev.overdrive.Overdrive;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;
import java.util.function.Consumer;

/**
 * Sizes of ZakoOpt's "immediate ring" buffers, remembered from one game start to the next.
 *
 * <p>ZakoOpt draws entities and other immediate geometry from one buffer per vertex format that stays mapped into the
 * game's memory. Each starts at 3 x 4 MB; when a frame needs more, ZakoOpt throws the buffer away at the end of that
 * frame and makes a larger one, and setting up a buffer of tens of megabytes takes the graphics driver 50 to 60 ms:
 * one frozen frame a few seconds after joining a busy place, every game start. With the size it reached last time
 * as the starting size, the buffer is made that large when its format is first drawn (the first frames of a world,
 * behind the loading screen) and does not have to grow during play.
 */
public final class RingSizes {
    /** Largest starting size taken from the record; ZakoOpt itself stops at 128 MB. */
    static final int MAX_START_BYTES = 64 << 20;
    private static final int ZAKOOPT_MAX_BYTES = 128 << 20;
    private static final String HEADER = "Sizes ZakoOpt's immediate ring buffers reached, in bytes per frame. Overdrive"
            + " starts them at these sizes. Safe to delete.";

    private static Path file;
    private static Map<String, Integer> remembered;
    /** Formats whose buffer was set up in this game start. */
    private static final Map<String, Integer> session = new HashMap<>();
    private static Consumer<String> note = text -> { };
    private static long began;
    private static boolean used;

    private RingSizes() {
    }

    /** Where the record is kept and who gets a line about each buffer; before the first buffer is made. */
    public static synchronized void start(Path recordFile, Consumer<String> notes) {
        file = recordFile;
        note = notes;
        remembered = null;
        session.clear();
    }

    /**
     * The size ZakoOpt should start a format's buffer with.
     *
     * @param theirs the size ZakoOpt would start with
     * @return the size the buffer reached last time, when that is larger and sane; otherwise {@code theirs}
     */
    public static synchronized int initial(int theirs, String format) {
        used = true;
        Integer last = remembered().get(format);
        if (last == null || last <= theirs || last > ZAKOOPT_MAX_BYTES) {
            return theirs;
        }
        return Math.min(last, MAX_START_BYTES);
    }

    /** ZakoOpt starts setting up a buffer. */
    public static synchronized void allocating() {
        began = System.nanoTime();
    }

    /** ZakoOpt has set up a buffer of 3 x {@code segmentBytes} for {@code format}. */
    public static synchronized void allocated(String format, int segmentBytes) {
        double millis = (System.nanoTime() - began) / 1e6;
        Integer before = session.put(format, segmentBytes);
        Integer last = remembered().get(format);
        String how;
        if (before != null) {
            how = String.format(Locale.ROOT, "grown during play from 3x%d MB", before >> 20);
        } else if (last != null && segmentBytes > 4 << 20) {
            how = "at once, the size it reached last time";
        } else {
            how = "first use";
        }
        // The small first buffers are many and quick; a line for each would only be noise.
        if (before != null || segmentBytes > 4 << 20 || millis >= 5) {
            note.accept(String.format(Locale.ROOT, "ring: ZakoOpt's buffer for %s set up at 3x%d MB in %.1f ms (%s)",
                    format, segmentBytes >> 20, millis, how));
        }
        if (last == null || last < segmentBytes) {
            remembered.put(format, segmentBytes);
            // Not on the render thread: a slow disk must not add to the frame the buffer already cost.
            Thread writer = new Thread(RingSizes::saveLatest, "Overdrive ring sizes");
            writer.setDaemon(true);
            writer.start();
        }
    }

    /** True once ZakoOpt has asked for a starting size, i.e. the patch is in its code; for the log. */
    public static synchronized boolean used() {
        return used;
    }

    private static Map<String, Integer> remembered() {
        if (remembered == null) {
            remembered = load(file);
        }
        return remembered;
    }

    static Map<String, Integer> load(Path file) {
        Map<String, Integer> sizes = new HashMap<>();
        if (file == null || !Files.isRegularFile(file)) {
            return sizes;
        }
        Properties props = new Properties();
        try (Reader reader = Files.newBufferedReader(file)) {
            props.load(reader);
        } catch (IOException | IllegalArgumentException e) {
            return sizes;
        }
        for (String format : props.stringPropertyNames()) {
            try {
                sizes.put(format, Integer.parseInt(props.getProperty(format).trim()));
            } catch (NumberFormatException e) {
                // a damaged line: that format starts at ZakoOpt's own size
            }
        }
        return sizes;
    }

    private static final Object WRITING = new Object();

    /**
     * Writes the record as it is now. Writers take turns and each reads the record when its turn comes, so the one
     * that runs last never writes an older state than one before it.
     */
    private static void saveLatest() {
        synchronized (WRITING) {
            Map<String, Integer> copy;
            Path target;
            synchronized (RingSizes.class) {
                if (remembered == null) {
                    return;
                }
                copy = new TreeMap<>(remembered);
                target = file;
            }
            save(target, copy);
        }
    }

    static void save(Path file, Map<String, Integer> sizes) {
        if (file == null) {
            return;
        }
        Properties props = new Properties();
        sizes.forEach((format, bytes) -> props.setProperty(format, Integer.toString(bytes)));
        try {
            Files.createDirectories(file.getParent());
            Path fresh = file.resolveSibling(file.getFileName() + ".new");
            try (Writer writer = Files.newBufferedWriter(fresh)) {
                props.store(writer, HEADER);
            }
            Files.move(fresh, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException | RuntimeException e) {
            Overdrive.LOG.warn("cannot write {}: {}", file, e.toString());
        }
    }
}
