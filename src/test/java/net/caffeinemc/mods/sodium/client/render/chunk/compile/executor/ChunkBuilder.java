package net.caffeinemc.mods.sodium.client.render.chunk.compile.executor;

import java.util.ArrayList;
import java.util.List;

/** Stand-in for Sodium 0.6.13's chunk builder: the same name and the same way of starting its threads. */
public class ChunkBuilder {
    public final List<Thread> threads = new ArrayList<>();

    public ChunkBuilder(int count) {
        for (int i = 0; i < count; i++) {
            Thread thread = new Thread(() -> { }, "Chunk Render Task Executor #" + i);
            thread.setPriority(Math.max(0, Thread.NORM_PRIORITY - 2));
            thread.start();
            this.threads.add(thread);
        }
    }
}
