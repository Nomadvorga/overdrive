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
            brains();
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

    /**
     * The brains feature on the released game with every mod's changes applied: a villager, a piglin, an allay and a
     * warden are built in a client world and in a world that is not one. The worlds are empty shells with only the
     * two fields an entity's constructor reads. Names are the intermediary ones of 1.21.4.
     */
    private static void brains() throws Exception {
        ClassLoader loader = ProdCheck.class.getClassLoader();
        Class<?> worldClass = Class.forName("net.minecraft.class_1937", true, loader);
        Class<?> clientWorldClass = Class.forName("net.minecraft.class_638", false, loader);
        Class<?> entityType = Class.forName("net.minecraft.class_1299", true, loader);
        Class<?> difficulty = Class.forName("net.minecraft.class_1267", true, loader);
        Object properties = Class.forName("net.minecraft.class_638$class_5271", true, loader)
                .getConstructor(difficulty, boolean.class, boolean.class)
                .newInstance(difficulty.getField("field_5802").get(null), false, false);
        java.lang.reflect.Field theUnsafe = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
        theUnsafe.setAccessible(true);
        sun.misc.Unsafe unsafe = (sun.misc.Unsafe) theUnsafe.get(null);
        Object[] worlds = new Object[2];
        for (int i = 0; i < 2; i++) {
            worlds[i] = unsafe.allocateInstance(clientWorldClass);
            unsafe.putBoolean(worlds[i], unsafe.objectFieldOffset(worldClass.getDeclaredField("field_9236")), i == 0);
            unsafe.putObject(worlds[i], unsafe.objectFieldOffset(worldClass.getDeclaredField("field_9232")), properties);
        }
        Class<?> brainClass = Class.forName("net.minecraft.class_4095", true, loader);
        java.lang.reflect.Field tasks = brainClass.getDeclaredField("field_18324");
        tasks.setAccessible(true);
        java.lang.reflect.Field memories = brainClass.getDeclaredField("field_18322");
        memories.setAccessible(true);
        java.lang.reflect.Method getBrain = Class.forName("net.minecraft.class_1309", true, loader).getMethod("method_18868");
        String[][] entities = {
            {"villager", "net.minecraft.class_1646", "field_6077", "0"},
            {"piglin", "net.minecraft.class_4836", "field_22281", "0"},
            {"allay", "net.minecraft.class_7298", "field_38384", "0"},
            {"warden", "net.minecraft.class_7260", "field_38095", "some"},
        };
        for (String[] entity : entities) {
            java.lang.reflect.Constructor<?> create = Class.forName(entity[1], true, loader).getConstructor(entityType, worldClass);
            Object type = entityType.getField(entity[2]).get(null);
            Object inClient = getBrain.invoke(create.newInstance(type, worlds[0]));
            Object inOther = getBrain.invoke(create.newInstance(type, worlds[1]));
            int clientTasks = ((java.util.Map<?, ?>) tasks.get(inClient)).size();
            int otherTasks = ((java.util.Map<?, ?>) tasks.get(inOther)).size();
            boolean sameMemories = ((java.util.Map<?, ?>) memories.get(inClient)).keySet()
                    .equals(((java.util.Map<?, ?>) memories.get(inOther)).keySet());
            say(entity[0] + ": " + clientTasks + " task groups in a client world, " + otherTasks + " otherwise, "
                    + ((java.util.Map<?, ?>) memories.get(inClient)).size() + " memories, "
                    + (sameMemories ? "the same ones" : "DIFFERENT ones") + " (" + inClient.getClass().getName() + ")");
            if (otherTasks == 0 || !sameMemories || (clientTasks == 0) != entity[3].equals("0")) {
                throw new IllegalStateException("brains: unexpected result for the " + entity[0]);
            }
        }
        long start = System.nanoTime();
        java.lang.reflect.Constructor<?> villager = Class.forName("net.minecraft.class_1646", true, loader)
                .getConstructor(entityType, worldClass);
        Object villagerType = entityType.getField("field_6077").get(null);
        for (int i = 0; i < 100; i++) {
            villager.newInstance(villagerType, worlds[1]);
        }
        long withTasks = System.nanoTime() - start;
        start = System.nanoTime();
        for (int i = 0; i < 100; i++) {
            villager.newInstance(villagerType, worlds[0]);
        }
        say(String.format("100 villagers, code not warmed up: %.1f ms with tasks, then %.1f ms without",
                withTasks / 1e6, (System.nanoTime() - start) / 1e6));
    }

    /** Loads the classes named in {@code -Doverdrive.prodcheck.load=a.B,c.D}, so that their mixins apply. */
    private static void load() {
        String wanted = System.getProperty("overdrive.prodcheck.load", "");
        for (String name : wanted.split(",")) {
            if (name.isBlank()) {
                continue;
            }
            try {
                // Initialized, not only loaded: the JVM checks a class's code for soundness when it is first used,
                // and a patch that produced unsound code would crash the game there.
                Class.forName(name.trim(), true, ProdCheck.class.getClassLoader());
                say("loaded and verified " + name.trim());
            } catch (Throwable e) {
                say("could NOT load " + name.trim() + ": " + e);
                throw new IllegalStateException("a patched class does not load", e);
            }
        }
    }
}
