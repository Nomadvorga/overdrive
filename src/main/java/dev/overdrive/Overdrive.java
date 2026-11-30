package dev.overdrive;

import dev.overdrive.config.Feature;
import dev.overdrive.config.OverdriveConfig;
import net.fabricmc.api.ClientModInitializer;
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
        if (config.enabled(Feature.PRIORITY)) {
            raisePriority(Thread.currentThread());
        }
    }

    /**
     * Client mods are started on the render thread. At normal priority Windows makes it wait a whole time slice
     * (about 16 ms) for a core whenever more threads want to run than there are cores, e.g. while helper threads of
     * other mods busy-wait.
     */
    static void raisePriority(Thread renderThread) {
        try {
            renderThread.setPriority(Thread.MAX_PRIORITY);
        } catch (RuntimeException e) {
            LOG.warn("Cannot raise the priority of {}", renderThread.getName(), e);
        }
    }
}
