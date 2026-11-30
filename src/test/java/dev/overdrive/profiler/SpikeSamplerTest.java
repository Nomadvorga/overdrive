package dev.overdrive.profiler;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class SpikeSamplerTest {
    private static SpikeSampler.Sample sample(Section section, String... calls) {
        StackTraceElement[] stack = new StackTraceElement[calls.length];
        for (int i = 0; i < calls.length; i++) {
            int dot = calls[i].lastIndexOf('.');
            stack[i] = new StackTraceElement(calls[i].substring(0, dot), calls[i].substring(dot + 1), null, -1);
        }
        return new SpikeSampler.Sample(section, stack);
    }

    @Test
    void namesTheDeepestCallThatHoldsMostSamplesAndSplitsItBelow() {
        String tick = "net.minecraft.class_310.method_1574";
        String display = "net.minecraft.class_638.method_2943";
        String biome = "zako.opt.AmbientBiomes.biome";
        List<SpikeSampler.Sample> samples = new ArrayList<>();
        samples.add(sample(Section.HUD, "a.Hud.draw", "net.minecraft.class_310.method_1523"));
        for (int i = 0; i < 3; i++) {
            samples.add(sample(Section.TICK, "net.minecraft.class_4543.method_22393",
                    "net.minecraft.class_638.mixinextras$bridge$method_23753$154", biome, display, tick));
        }
        samples.add(sample(Section.TICK, "zako.opt.AmbientBiomes.remember", biome, display, tick));
        samples.add(sample(Section.TICK, "zako.opt.AmbientBiomes.remember", biome, display, tick));
        samples.add(sample(Section.TICK, "it.unimi.dsi.fastutil.longs.Long2BooleanOpenHashMap.containsKey", biome, display, tick));
        samples.add(sample(Section.TICK, "net.minecraft.class_703.method_3086", "net.minecraft.class_702.method_3057", tick));
        samples.add(sample(Section.TICK, "net.minecraft.class_703.method_3086", "net.minecraft.class_702.method_3057", tick));

        assertEquals(List.of(
                "  8x tick: class_310.method_1574",
                "    6x zako.opt.AmbientBiomes.biome < class_638.method_2943",
                "      3x class_4543.method_22393",
                "      2x zako.opt.AmbientBiomes.remember",
                "    2x class_703.method_3086 < class_702.method_3057",
                "  1x hud: a.Hud.draw < class_310.method_1523"), SpikeSampler.describe(samples));
    }

    @Test
    void namesWhoMadeAClassLoadOrALambdaLink() {
        assertEquals(List.of(
                "  1x terrainSetup: [class loading] < Sorter.addSection < class_761.method_3273",
                "  1x entities: [lambda linking] < ParallelModels$Flat.<init> < Map.computeIfAbsent"),
                SpikeSampler.describe(List.of(
                        sample(Section.TERRAIN_SETUP, "java.lang.ClassLoader.defineClass1", "java.lang.ClassLoader.defineClass",
                                "net.fabricmc.loader.impl.launch.knot.KnotClassDelegate.tryLoadClass",
                                "net.fabricmc.loader.impl.launch.knot.KnotClassLoader.loadClass", "java.lang.ClassLoader.loadClass",
                                "some.mod.Sorter.addSection", "net.minecraft.class_761.method_3273",
                                "net.fabricmc.loader.impl.launch.knot.Knot.launch"),
                        sample(Section.ENTITIES, "java.lang.invoke.CallSite.makeSite",
                                "java.lang.invoke.MethodHandleNatives.linkCallSite", "zako.opt.entity.ParallelModels$Flat.<init>",
                                "java.util.Map.computeIfAbsent", "zako.opt.entity.ParallelModels.begin"))));
    }

    @Test
    void goesOutwardFromLibraryCodeUntilItNamesTheCaller() {
        assertEquals(List.of("  1x other: java.lang.Thread.sleep0 < Thread.sleepNanos < Thread.sleep < LockSupport.park < Mod.await"),
                SpikeSampler.describe(List.of(sample(Section.OTHER, "java.lang.Thread.sleep0", "java.lang.Thread.sleepNanos",
                        "java.lang.Thread.sleep", "java.util.concurrent.locks.LockSupport.park", "a.Mod.await", "a.Mod.run"))));
    }

    @Test
    void stopsAfterEightLinesAndCountsTheRest() {
        List<SpikeSampler.Sample> samples = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            samples.add(sample(Section.values()[i], "a.B.m" + i));
        }

        List<String> lines = SpikeSampler.describe(samples);
        assertEquals(9, lines.size());
        assertEquals("  2x elsewhere", lines.getLast());
    }
}
