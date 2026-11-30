package dev.overdrive.config;

/**
 * One switchable part of the mod. Mixins of a feature live in
 * {@code dev.overdrive.mixin.<key>} and are not applied at all when the
 * feature is off or one of {@link #conflicts} is loaded.
 */
public enum Feature {
    PROFILER("profiler", true),
    OVERLAY("overlay", true);

    public final String key;
    public final boolean defaultOn;
    public final String[] conflicts;

    Feature(String key, boolean defaultOn, String... conflicts) {
        this.key = key;
        this.defaultOn = defaultOn;
        this.conflicts = conflicts;
    }

    public static Feature byKey(String key) {
        for (Feature feature : values()) {
            if (feature.key.equals(key)) {
                return feature;
            }
        }
        return null;
    }
}
