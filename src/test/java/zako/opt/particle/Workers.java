package zako.opt.particle;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntConsumer;

/** Stand-in for ZakoOpt 1.1.6's helper pool, with the same names and the same waiting loop, for the mixin tests. */
public final class Workers {
    private Workers() {
    }

    public static final class Stream {
        final IntConsumer task;
        final AtomicInteger next = new AtomicInteger();
        public final AtomicInteger completed = new AtomicInteger();
        volatile int ready;
        volatile int total = -1;

        public Stream(IntConsumer task) {
            this.task = task;
        }

        public void publish(int count) {
            ready = count;
        }

        public void close(int count) {
            ready = count;
            total = count;
        }

        public void work() {
            while (true) {
                int n = next.get();
                if (n < ready) {
                    if (next.compareAndSet(n, n + 1)) {
                        task.accept(n);
                        completed.incrementAndGet();
                    }
                    continue;
                }
                int t = total;
                if (t >= 0 && n >= t) {
                    return;
                }
                Thread.onSpinWait();
            }
        }
    }
}
