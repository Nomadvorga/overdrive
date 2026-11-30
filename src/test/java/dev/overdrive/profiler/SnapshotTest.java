package dev.overdrive.profiler;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SnapshotTest {
    private static Snapshot snapshot(double worstGcMs) {
        double[] average = new double[Section.values().length];
        average[Section.ENTITIES.ordinal()] = 3;
        average[Section.OTHER.ordinal()] = 1;
        double[] worst = new double[Section.values().length];
        worst[Section.TICK.ordinal()] = 31.2;
        worst[Section.ENTITIES.ordinal()] = 4;
        worst[Section.PARTICLES.ordinal()] = 2;
        worst[Section.HUD.ordinal()] = 1;
        worst[Section.SWAP.ordinal()] = 0.04;
        return new Snapshot(250, 4, 9, 38.2, average, 40, 6, 3.5, 120, worst, worstGcMs, 15);
    }

    @Test
    void logLineNamesEveryPartOfTheWorstFrame() {
        String line = snapshot(12).logLine();

        assertTrue(line.endsWith(" | gc=15ms | worst frame: tick 31.2, entities 4.0, particles 2.0, hud 1.0, gc pause 12"),
                line);
    }

    @Test
    void overlayShowsTheThreeBiggestPartsOfTheWorstFrame() {
        assertEquals("worst frame: tick 31.2, entities 4.0, particles 2.0", snapshot(0).overlayLines().get(2));
    }
}
