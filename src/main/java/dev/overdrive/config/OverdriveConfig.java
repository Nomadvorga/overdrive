package dev.overdrive.config;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.Map;
import java.util.Properties;
import net.fabricmc.loader.api.FabricLoader;

/** Settings in {@code config/overdrive.properties}; read once, before mixins apply. */
public final class OverdriveConfig {
    private static OverdriveConfig instance;

    private final Map<Feature, Boolean> enabled = new EnumMap<>(Feature.class);

    private OverdriveConfig() {
    }

    public static synchronized OverdriveConfig get() {
        if (instance == null) {
            instance = load(FabricLoader.getInstance().getConfigDir().resolve("overdrive.properties"));
        }
        return instance;
    }

    /** True when the user left the feature on and no conflicting mod is loaded. */
    public boolean enabled(Feature feature) {
        return enabled.get(feature);
    }

    static OverdriveConfig load(Path file) {
        Properties props = new Properties();
        if (Files.isRegularFile(file)) {
            try (Reader reader = Files.newBufferedReader(file)) {
                props.load(reader);
            } catch (IOException | IllegalArgumentException e) {
                System.err.println("[Overdrive] cannot read " + file + ", using defaults: " + e);
            }
        }

        OverdriveConfig config = new OverdriveConfig();
        boolean missingKey = false;
        for (Feature feature : Feature.values()) {
            String raw = props.getProperty(feature.key);
            missingKey |= raw == null;
            boolean on = raw == null ? feature.defaultOn : Boolean.parseBoolean(raw.trim());
            props.setProperty(feature.key, Boolean.toString(on));
            config.enabled.put(feature, on && !conflictLoaded(feature));
        }

        if (missingKey) {
            try {
                Files.createDirectories(file.getParent());
                try (Writer writer = Files.newBufferedWriter(file)) {
                    props.store(writer, "Overdrive features: true = on, false = off. Restart the game after changes.");
                }
            } catch (IOException e) {
                System.err.println("[Overdrive] cannot write " + file + ": " + e);
            }
        }
        return config;
    }

    private static boolean conflictLoaded(Feature feature) {
        for (String modId : feature.conflicts) {
            if (FabricLoader.getInstance().isModLoaded(modId)) {
                return true;
            }
        }
        return false;
    }
}
