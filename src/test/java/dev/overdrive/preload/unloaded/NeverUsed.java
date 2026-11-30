package dev.overdrive.preload.unloaded;

/** Named in a preload record by {@code PreloaderTest}; nothing else may touch it, so the test sees it
 * unloaded: the build keeps JUnit from looking into this package. */
final class NeverUsed {
    static {
        System.setProperty("overdrive.test.NeverUsed.initialized", "true");
    }

    private NeverUsed() {
    }
}
