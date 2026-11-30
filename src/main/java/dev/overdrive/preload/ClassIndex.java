package dev.overdrive.preload;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Enumeration;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;

/** The names of the classes the game could load: everything in the game, the mods and the libraries. */
final class ClassIndex {
    private ClassIndex() {
    }

    /** A folder with more files than this is not a folder of classes; the rest of it is not looked at. */
    private static final int MAX_FILES = 200_000;

    /** The game jar and every mod as Fabric Loader sees them, then what the launcher started Java with. */
    static List<Path> roots() {
        List<Path> roots = new ArrayList<>();
        for (ModContainer mod : FabricLoader.getInstance().getAllMods()) {
            // The entry for Java itself points at the Java installation.
            if (!mod.getMetadata().getId().equals("java")) {
                roots.addAll(mod.getRootPaths());
            }
        }
        for (String entry : System.getProperty("java.class.path", "").split(File.pathSeparator)) {
            if (!entry.isEmpty()) {
                try {
                    roots.add(Path.of(entry));
                } catch (RuntimeException e) {
                    // not a path this system understands: nothing to index
                }
            }
        }
        return roots;
    }

    /** Class names in these directories and jars, sorted; a root that cannot be read is skipped. */
    static String[] names(Collection<Path> roots) {
        Set<String> names = new TreeSet<>();
        for (Path root : roots) {
            try {
                if (Files.isDirectory(root)) {
                    directory(root, names);
                } else if (Files.isRegularFile(root)) {
                    jar(root, names);
                }
            } catch (IOException | RuntimeException e) {
                // a jar that vanished or is damaged only means its classes are not preloaded
            }
        }
        return names.toArray(new String[0]);
    }

    private static void directory(Path root, Set<String> into) throws IOException {
        try (Stream<Path> files = Files.walk(root)) {
            files.limit(MAX_FILES).forEach(file -> {
                Path inside = root.relativize(file);
                StringBuilder entry = new StringBuilder();
                for (Path part : inside) {
                    entry.append(entry.isEmpty() ? "" : "/").append(part);
                }
                add(entry.toString(), into);
            });
        }
    }

    private static void jar(Path file, Set<String> into) throws IOException {
        try (ZipFile zip = new ZipFile(file.toFile())) {
            for (Enumeration<? extends ZipEntry> entries = zip.entries(); entries.hasMoreElements();) {
                add(entries.nextElement().getName(), into);
            }
        }
    }

    private static void add(String entry, Set<String> into) {
        String name = className(entry);
        if (name != null) {
            into.add(name);
        }
    }

    /** "a/b/C.class" as "a.b.C"; null for anything that is not a class a class loader would load by that name. */
    static String className(String entry) {
        if (!entry.endsWith(".class") || entry.startsWith("META-INF/") || entry.endsWith("-info.class")) {
            return null;
        }
        return entry.substring(0, entry.length() - ".class".length()).replace('/', '.');
    }
}
