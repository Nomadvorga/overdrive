package dev.overdrive.strings;

import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.management.ManagementFactory;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.util.Identifier;
import org.junit.jupiter.api.Test;

/** The game's real render layers, with the mixin applied by Fabric Loader. */
class RenderLayerStringTest {
    private static final Identifier BANNER = Identifier.of("minecraft", "textures/entity/banner/base.png");

    @Test
    void aLayerBuildsItsTextOnce() {
        RenderLayer layer = RenderLayer.getEntityNoOutline(BANNER);
        String text = layer.toString();

        assertTrue(text.startsWith("RenderType[entity_no_outline:CompositeState[[texture[Optional[minecraft:textures/entity/banner/"
                + "base.png]"), text);
        assertTrue(text.endsWith("outlineProperty=none]]"), text);
        assertSame(text, layer.toString());
    }

    @Test
    void everyLayerHasItsOwnText() {
        String solid = RenderLayer.getEntitySolid(BANNER).toString();

        assertNotEquals(solid, RenderLayer.getEntityNoOutline(BANNER).toString());
        assertNotEquals(solid, RenderLayer.getEntitySolid(Identifier.of("minecraft", "textures/entity/pig.png")).toString());
    }

    /** What Iris does per banner layer per frame; before the fix each call left about 5 KB of garbage. */
    @Test
    void askingAgainAllocatesNothing() {
        RenderLayer layer = RenderLayer.getEntityNoOutline(BANNER);
        layer.toString();
        com.sun.management.ThreadMXBean threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        int length = 0;
        for (int i = 0; i < 20_000; i++) {
            length += layer.toString().length();
        }

        long before = threads.getCurrentThreadAllocatedBytes();
        for (int i = 0; i < 1000; i++) {
            length += layer.toString().length();
        }
        long allocated = threads.getCurrentThreadAllocatedBytes() - before;

        assertTrue(length > 0);
        assertTrue(allocated < 100_000, "1000 requests allocated " + allocated + " bytes");
    }
}
