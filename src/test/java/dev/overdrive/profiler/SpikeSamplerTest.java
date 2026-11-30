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
    void stopsGoingDeeperOnceACallHoldsLessThanMostOfTheSection() {
        List<SpikeSampler.Sample> samples = new ArrayList<>();
        for (int i = 0; i < 14; i++) {
            samples.add(sample(Section.OTHER, "a.Init.build", "a.Init.load", "a.Game.render"));
        }
        for (int i = 0; i < 3; i++) {
            samples.add(sample(Section.OTHER, "a.Sky.draw", "a.Init.load", "a.Game.render"));
            samples.add(sample(Section.OTHER, "a.Fog.draw", "a.Game.render"));
        }

        // build has 82% of load's samples but only 70% of the section's, so load is the headline and build a part of it
        assertEquals(List.of(
                "  17x other: a.Init.load < Game.render",
                "    14x a.Init.build"), SpikeSampler.describe(samples));
    }

    @Test
    void listsTheHottestMethodsWithTheCodeThatCalledThem() {
        SpikeSampler.Profile profile = new SpikeSampler.Profile();
        for (int i = 0; i < 60; i++) {
            profile.add(Section.SWAP, sample(Section.SWAP, "org.lwjgl.system.JNI.invokePV", "org.lwjgl.glfw.GLFW.glfwSwapBuffers",
                    "com.mojang.blaze3d.systems.RenderSystem.flipFrame", "net.minecraft.class_1041.method_15998").stack());
        }
        for (int i = 0; i < 30; i++) {
            // the same method reached from two callers is one entry: that is what the call tree cannot show
            profile.add(Section.OTHER, sample(Section.OTHER, "net.minecraft.class_4588.method_22912",
                    i < 15 ? "a.Sky.draw" : "a.Fog.draw", "a.Game.render").stack());
        }
        for (int i = 0; i < 9; i++) {
            profile.add(Section.ENTITIES, sample(Section.ENTITIES, "java.lang.ClassLoader.defineClass1",
                    "net.fabricmc.loader.impl.launch.knot.KnotClassLoader.loadClass", "java.util.Optional.flatMap",
                    "net.minecraft.class_3885.method_43211").stack());
        }
        profile.add(Section.HUD, sample(Section.HUD, "a.Hud.rare", "a.Game.render").stack());

        assertEquals(List.of(
                "    60% swap: GLFW.glfwSwapBuffers < class_1041.method_15998",
                "    30% other: class_4588.method_22912 < Fog.draw < Game.render (50% via these)",
                "    9% entities: [class loading] < class_3885.method_43211",
                "    1% hud: Hud.rare < Game.render"), profile.hottest(10));
        assertEquals(2, profile.hottest(2).size());
    }

    @Test
    void namesTheCallersOfAGlCallNotTheWrappersAroundIt() {
        StackTraceElement[] stack = sample(Section.OTHER, "org.lwjgl.system.JNI.invokeV", "org.lwjgl.opengl.GL30C.glBindFramebuffer",
                "org.lwjgl.opengl.GL30.glBindFramebuffer", "com.mojang.blaze3d.platform.GlStateManager._glBindFramebuffer",
                "net.minecraft.class_276.method_1235", "net.minecraft.class_4668.method_62270",
                "net.minecraft.class_1921$class_4687.method_60895").stack();
        int inner = SpikeSampler.innermost(stack);

        assertEquals("GL30C.glBindFramebuffer", SpikeSampler.innerName(stack, inner));
        assertEquals("class_276.method_1235 < class_4668.method_62270", SpikeSampler.callers(stack, inner));
    }

    @Test
    void aMethodThatCallsItselfIsNotItsOwnCaller() {
        StackTraceElement[] stack = sample(Section.OTHER, "a.MergeSort.mergeSort", "a.MergeSort.mergeSort", "a.MergeSort.mergeSort",
                "a.Buffer.sortQuads", "a.Game.render").stack();

        assertEquals("Buffer.sortQuads < Game.render", SpikeSampler.callers(stack, SpikeSampler.innermost(stack)));
    }

    @Test
    void reportsAStallOnlyWhenTheRenderThreadWasOutOfReach() {
        assertEquals(null, new SpikeSampler.Spike(List.of(), 2_000_000, 1_000_000, "8 w").stall());
        assertEquals("  stalled: no stack from the render thread for 29.4 ms, sampler woke 0.3 ms late;"
                + " other runnable threads: 8 zakoopt-worker, 2 Netty Client IO",
                new SpikeSampler.Spike(List.of(), 29_400_000, 300_000, "8 zakoopt-worker, 2 Netty Client IO").stall());
    }

    @Test
    void countsThreadsByNameWithoutTheirNumber() {
        assertEquals("zakoopt-worker", SpikeSampler.family("zakoopt-worker-7"));
        assertEquals("Netty Client IO", SpikeSampler.family("Netty Client IO #3"));
        assertEquals("42", SpikeSampler.family("42"));
        assertEquals("3 b, 2 a, 2 c", SpikeSampler.busiest(java.util.Map.of("a", 2, "b", 3, "c", 2)));
    }

    @Test
    void findsTheThreadsThatAreBusy() throws Exception {
        boolean[] stop = {false};
        Thread[] spinners = new Thread[2];
        for (int i = 0; i < spinners.length; i++) {
            spinners[i] = new Thread(() -> {
                while (!stop[0]) {
                    Thread.onSpinWait();
                }
            }, "test-spinner-" + (i + 1));
            spinners[i].setDaemon(true);
            spinners[i].start();
        }
        Thread sleeper = new Thread(() -> {
            try {
                Thread.sleep(60_000);
            } catch (InterruptedException e) {
                // the test is over
            }
        }, "test-sleeper-1");
        sleeper.setDaemon(true);
        sleeper.start();
        Thread.sleep(50);

        java.util.Map<String, Integer> counts = new java.util.HashMap<>();
        SpikeSampler.countRunnable(counts);
        stop[0] = true;
        sleeper.interrupt();

        assertEquals(2, counts.get("test-spinner"));
        assertEquals(null, counts.get("test-sleeper"));
    }

    @Test
    void printsAProfileOfManyFramesAsShares() {
        SpikeSampler.Profile profile = new SpikeSampler.Profile();
        for (int i = 0; i < 120; i++) {
            profile.add(Section.OTHER, sample(Section.OTHER, i < 90 ? "a.Sky.draw" : "a.Fog.draw", "a.Game.render").stack());
        }
        for (int i = 0; i < 79; i++) {
            profile.add(Section.SWAP, sample(Section.SWAP, "org.lwjgl.glfw.GLFW.glfwSwapBuffers", "a.Window.swap").stack());
        }
        profile.add(Section.HUD, sample(Section.HUD, "a.Hud.draw").stack());

        assertEquals(200, profile.count());
        assertEquals(List.of(
                "  60% other: a.Game.render",
                "    45% a.Sky.draw",
                "    15% a.Fog.draw",
                "  40% swap: org.lwjgl.glfw.GLFW.glfwSwapBuffers < Window.swap",
                "  1% elsewhere"), profile.shares(20));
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
