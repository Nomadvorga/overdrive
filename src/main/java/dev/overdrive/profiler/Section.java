package dev.overdrive.profiler;

/** Parts of a frame the profiler tells apart. Times are exclusive: nested work is billed to the inner section. */
public enum Section {
    TICK("tick"),
    TERRAIN_SETUP("terrainSetup"),
    TERRAIN_DRAW("terrainDraw"),
    ENTITIES("entities"),
    BLOCK_ENTITIES("blockEntities"),
    PARTICLES("particles"),
    BUFFER_DRAW("bufferDraw"),
    HUD("hud"),
    SWAP("swap"),
    FPS_LIMIT("fpsLimit"),
    OTHER("other");

    public final String label;

    Section(String label) {
        this.label = label;
    }
}
