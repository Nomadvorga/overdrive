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
    }
}
