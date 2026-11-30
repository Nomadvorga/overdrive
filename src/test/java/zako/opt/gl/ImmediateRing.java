package zako.opt.gl;

import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.client.render.VertexFormat;

/**
 * Stand-in for ZakoOpt 1.1.6's immediate ring, with the same names, the same starting size and the same way of
 * growing, but no graphics calls, for the mixin tests.
 */
public final class ImmediateRing {
    private static final Map<VertexFormat, Ring> RINGS = new IdentityHashMap<>();

    private ImmediateRing() {
    }

    /** What a draw does first: the format's buffer, made on first use. */
    public static int segmentSize(VertexFormat format) {
        return ring(format).segmentSize;
    }

    /** What the end of a frame does when the frame needed {@code needed} bytes. */
    public static void endFrame(VertexFormat format, int needed) {
        Ring ring = ring(format);
        int size = (int) Math.min(134217728L, (long) Integer.highestOneBit(needed) << 1);
        if (size > ring.segmentSize) {
            allocate(ring, format, size);
        }
    }

    private static Ring ring(VertexFormat format) {
        Ring ring = RINGS.computeIfAbsent(format, f -> new Ring());
        if (ring.buffer == 0) {
            allocate(ring, format, 4194304);
        }
        return ring;
    }

    private static void allocate(Ring ring, VertexFormat format, int segmentSize) {
        ring.segmentSize = segmentSize;
        ring.buffer = 1;
    }

    private static final class Ring {
        int buffer;
        int segmentSize;
    }
}
