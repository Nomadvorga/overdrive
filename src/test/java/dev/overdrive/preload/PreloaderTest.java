package dev.overdrive.preload;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Predicate;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PreloaderTest {
    private static final String NEVER_USED = "dev.overdrive.preload.unloaded.NeverUsed";
    private static final String USED_LATER = "dev.overdrive.preload.unloaded.UsedLater";

    @Test
    void turnsJarEntriesIntoClassNames() {
        assertEquals("a.b.C$D", ClassIndex.className("a/b/C$D.class"));
        assertNull(ClassIndex.className("a/b/C.txt"));
        assertNull(ClassIndex.className("module-info.class"));
        assertNull(ClassIndex.className("a/package-info.class"));
        assertNull(ClassIndex.className("META-INF/versions/21/a/C.class"));
    }

    @Test
    void indexesDirectoriesAndJars(@TempDir Path dir) throws Exception {
        Path classes = Files.createDirectories(dir.resolve("classes"));
        Files.createDirectories(classes.resolve("x/y"));
        Files.write(classes.resolve("x/y/InDir.class"), new byte[0]);
        Files.write(classes.resolve("x/readme.txt"), new byte[0]);
        Path jar = dir.resolve("lib.jar");
        try (OutputStream file = Files.newOutputStream(jar); ZipOutputStream zip = new ZipOutputStream(file)) {
            zip.putNextEntry(new ZipEntry("p/InJar.class"));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("p/InJar$1.class"));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("META-INF/MANIFEST.MF"));
            zip.closeEntry();
        }

        assertArrayEquals(new String[] {"p.InJar", "p.InJar$1", "x.y.InDir"},
                ClassIndex.names(List.of(classes, jar, dir.resolve("missing.jar"))));
    }

    @Test
    void findsTheGameAndThisModInTheRealIndex() {
        List<String> names = List.of(ClassIndex.names(ClassIndex.roots()));

        assertTrue(names.contains("net.minecraft.client.MinecraftClient"), "the game is not in the index");
        assertTrue(names.contains("dev.overdrive.Overdrive"), "this mod is not in the index");
    }

    /** One run through a session: start-up, preload of the last session's record, play, record for the next one. */
    @Test
    void loadsWhatTheLastSessionRecordedAndRecordsWhatThisOneLoads(@TempDir Path dir) throws Exception {
        ClassLoader loader = getClass().getClassLoader();
        Predicate<String> isLoaded = LoadedClasses.of(loader);
        assertNotNull(isLoaded, "this Fabric Loader does not tell which classes are loaded");
        assertTrue(isLoaded.test(getClass().getName()));
        assertFalse(isLoaded.test(NEVER_USED));

        Path file = dir.resolve("overdrive").resolve("classes.txt");
        Preloader.write(file, List.of(NEVER_USED, "no.such.Class", getClass().getName()));
        Preloader preloader = new Preloader(file, loader, isLoaded);
        String[] index = {"dev.overdrive.preload.PreloaderTest", NEVER_USED, USED_LATER, "no.such.Class"};

        Preloader.Result result = preloader.preload(index);

        assertEquals(1, result.loaded());
        assertEquals(1, result.alreadyLoaded());
        assertEquals(1, result.failed());
        assertTrue(isLoaded.test(NEVER_USED));
        assertNull(System.getProperty("overdrive.test.NeverUsed.initialized"), "preloading ran the class's static setup");

        Class.forName(USED_LATER, false, loader);
        preloader.record();

        // not the test class (loaded before the "start-up" ended) and not the class that no longer exists
        assertEquals(List.of(NEVER_USED, USED_LATER), Preloader.read(file));
    }

    @Test
    void aMissingOrEmptyRecordPreloadsNothing(@TempDir Path dir) {
        assertEquals(List.of(), Preloader.read(dir.resolve("none.txt")));
    }
}
