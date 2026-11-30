package dev.overdrive;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class OverdriveTest {
    @Test
    void givesTheRenderThreadTheHighestPriority() {
        Thread thread = new Thread(() -> { });

        Overdrive.raisePriority(thread);

        assertEquals(Thread.MAX_PRIORITY, thread.getPriority());
    }
}
