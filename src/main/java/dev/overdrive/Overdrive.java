package dev.overdrive;

import dev.overdrive.compat.RingSizes;
import dev.overdrive.config.Feature;
import dev.overdrive.config.OverdriveConfig;
import dev.overdrive.heap.HeapGrower;
import dev.overdrive.preload.Preloader;
import dev.overdrive.profiler.FrameProfiler;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class Overdrive implements ClientModInitializer {
    public static final Logger LOG = LoggerFactory.getLogger("Overdrive");

    @Override
    public void onInitializeClient() {
        OverdriveConfig config = OverdriveConfig.get();
        StringBuilder on = new StringBuilder();
        for (Feature feature : Feature.values()) {
            if (config.enabled(feature)) {
                on.append(on.isEmpty() ? "" : ", ").append(feature.key);
            }
        }
        LOG.info("Overdrive loaded, features on: {}", on.isEmpty() ? "none" : on);
        if (config.enabled(Feature.RING)) {
            RingSizes.start(FabricLoader.getInstance().getGameDir().resolve("overdrive").resolve("ring-sizes.properties"),
                    FrameProfiler::note);
        }
        if (config.enabled(Feature.HEAP)) {
            HeapGrower.start(FrameProfiler::note);
        }
        if (config.enabled(Feature.PRELOAD)) {
            Preloader.start(FabricLoader.getInstance().getGameDir().resolve("overdrive").resolve("classes.txt"),
                    Overdrive::gameStarted, FrameProfiler::note);
        }
    }

    /** True once the loading screen is gone and a screen or a world is shown. Read from the preload thread. */
    private static boolean gameStarted() {
        MinecraftClient client = MinecraftClient.getInstance();
        return client != null && client.getOverlay() == null && (client.currentScreen != null || client.world != null);
    }
}
