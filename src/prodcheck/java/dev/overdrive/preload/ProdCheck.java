package dev.overdrive.preload;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;

/**
 * A second mod, only for the {@code prodCheck} Gradle task: it runs parts of Overdrive inside a game started the way
 * a launcher starts it (released jars, intermediary names, mods as jars), prints what happened and ends the game.
 * The development machine has no desktop session, so the game itself never gets past creating its window; this
 * runs before that.
 */
public final class ProdCheck implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        Thread thread = new Thread(ProdCheck::run, "Overdrive prod check");
        thread.setDaemon(true);
        thread.start();
    }

    private static void run() {
        int code = 0;
        try {
            heap();
            preload();
            load();
        } catch (Throwable e) {
            say("FAILED: " + e);
            e.printStackTrace(System.out);
            code = 1;
        }
        say("done");
        System.out.flush();
        System.exit(code);
    }

    private static void say(String text) {
        System.out.println("[prodcheck] " + text);
    }

    /** Watches the heap while Overdrive's own thread grows it (the task starts the game with ZGC and a small heap). */
    private static void heap() throws Exception {
        Runtime runtime = Runtime.getRuntime();
        long mb = 1L << 20;
        long max = runtime.maxMemory();
        long start = System.nanoTime();
        long last = -1;
        while (System.nanoTime() - start < 60_000_000_000L) {
            long committed = runtime.totalMemory();
            if (committed / mb / 512 != last) {
                last = committed / mb / 512;
                say(String.format("heap after %.1f s: %d MB in use, %d MB fetched, %d MB at most",
                        (System.nanoTime() - start) / 1e9, (committed - runtime.freeMemory()) / mb, committed / mb, max / mb));
            }
            if (committed >= max - Math.max(1536 * mb, max / 5)) {
                break;
            }
            Thread.sleep(20);
        }
        Thread.sleep(3000);
        say(String.format("heap 3 s later: %d MB in use, %d MB fetched",
                (runtime.totalMemory() - runtime.freeMemory()) / mb, runtime.totalMemory() / mb));
        if (runtime.totalMemory() < max - Math.max(1536 * mb, max / 5)) {
            throw new IllegalStateException("the heap was not grown");
        }
    }

    /** The whole preload feature: index, loaded check, a record of real game and mod classes, the thread. */
    private static void preload() throws Exception {
        ClassLoader loader = ProdCheck.class.getClassLoader();
        say("class loader: " + loader.getClass().getName() + ", loader " + FabricLoader.getInstance()
                .getModContainer("fabricloader").map(mod -> mod.getMetadata().getVersion().getFriendlyString()).orElse("?"));
        long start = System.nanoTime();
        List<Path> roots = ClassIndex.roots();
        String[] names = ClassIndex.names(roots);
        say(names.length + " class names in " + roots.size() + " roots, " + (System.nanoTime() - start) / 1_000_000 + " ms");
        Predicate<String> isLoaded = LoadedClasses.of(loader);
        if (isLoaded == null) {
            throw new IllegalStateException("no way to ask which classes are loaded");
        }
        start = System.nanoTime();
        int loadedNow = 0;
        List<String> record = new ArrayList<>();
        int game = 0;
        for (String name : names) {
            if (isLoaded.test(name)) {
                loadedNow++;
            } else if (name.startsWith("net.minecraft.class_") && game < 4000) {
                game++;
                record.add(name);
            } else if (!name.startsWith("net.minecraft.") && !name.startsWith("dev.overdrive.")
                    && name.hashCode() % 7 == 0 && record.size() < 9000) {
                record.add(name);
            }
        }
        say(loadedNow + " of them loaded now, asked in " + (System.nanoTime() - start) / 1_000_000 + " ms; record of "
                + record.size() + " names (" + game + " game classes)");
        if (!isLoaded.test(ProdCheck.class.getName()) || isLoaded.test("no.such.Class")) {
            throw new IllegalStateException("the loaded check gives wrong answers");
        }

        Path file = FabricLoader.getInstance().getGameDir().resolve("overdrive-prodcheck").resolve("classes.txt");
        Preloader.write(file, record);
        List<String> notes = new CopyOnWriteArrayList<>();
        Preloader.start(file, () -> true, notes::add);
        long deadline = System.nanoTime() + 300_000_000_000L;
        int said = 0;
        while (System.nanoTime() < deadline && (notes.size() < 2 || Preloader.status() != null)) {
            Thread.sleep(200);
            for (; said < notes.size(); said++) {
                say("note: " + notes.get(said));
            }
        }
        for (; said < notes.size(); said++) {
            say("note: " + notes.get(said));
        }
        say("status at the end: " + Preloader.status());
        if (notes.size() < 2 || !notes.get(notes.size() - 1).contains("classes loaded ahead of use")) {
            throw new IllegalStateException("preload did not finish: " + notes);
        }
        say("record file now has " + Files.readAllLines(file).size() + " lines");
    }

    /** Loads the classes named in {@code -Doverdrive.prodcheck.load=a.B,c.D}, so that their mixins apply. */
    private static void load() {
        String wanted = System.getProperty("overdrive.prodcheck.load", "");
        for (String name : wanted.split(",")) {
            if (name.isBlank()) {
                continue;
            }
            try {
                Class.forName(name.trim(), false, ProdCheck.class.getClassLoader());
                say("loaded " + name.trim());
            } catch (Throwable e) {
                say("could NOT load " + name.trim() + ": " + e);
            }
        }
    }
}
