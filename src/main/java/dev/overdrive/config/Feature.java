package dev.overdrive.config;

/**
 * One switchable part of the mod. Mixins of a feature live in
 * {@code dev.overdrive.mixin.<key>} and are not applied at all when the
 * feature is off or one of {@link #conflicts} is loaded.
 */
public enum Feature {
    PROFILER("profiler", true),
    OVERLAY("overlay", true),
    /** Idle helper threads of ZakoOpt give up their core instead of busy-waiting on it. */
    HELPERS("helpers", true),
    /** The render thread no longer hands its core to other threads after every frame. */
    NOYIELD("noyield", true),
    /** Classes the last session loaded during play are loaded in the background once the game has started. */
    PRELOAD("preload", true),
    /** A burst of packets from the server is spread over several frames instead of stretching one. */
    PACKETS("packets", true),
    /** The text form of a render layer is built once instead of on every request. */
    STRINGS("strings", true),
    /** The Java heap is brought to most of its full size in the background, instead of growing during play. */
    HEAP("heap", true),
    /** Entities in the client's world get their brain without the AI tasks only a server runs. */
    BRAINS("brains", true),
    /** ZakoOpt's draw buffers start at the size they reached last time instead of growing during play. */
    RING("ring", true),
    /** Sodium's chunk building threads run at normal priority, so one that holds a lock is not left waiting. */
    BUILDERS("builders", true);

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
