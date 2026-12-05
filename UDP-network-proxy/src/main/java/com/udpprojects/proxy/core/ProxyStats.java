package com.udpprojects.proxy.core;

import java.util.Locale;
import java.util.concurrent.atomic.AtomicLong;

public class ProxyStats {

    private final AtomicLong received = new AtomicLong();
    private final AtomicLong forwarded = new AtomicLong();
    private final AtomicLong dropped = new AtomicLong();
    private final AtomicLong delayed = new AtomicLong();
    private final AtomicLong duplicated = new AtomicLong();
    private final AtomicLong corrupted = new AtomicLong();

    public void recordReceived() {
        received.incrementAndGet();
    }

    public void recordForwarded() {
        forwarded.incrementAndGet();
    }

    public void recordDropped() {
        dropped.incrementAndGet();
    }

    public void recordDelayed() {
        delayed.incrementAndGet();
    }

    public void recordDuplicated() {
        duplicated.incrementAndGet();
    }

    public void recordCorrupted() {
        corrupted.incrementAndGet();
    }

    public void reset() {
        received.set(0);
        forwarded.set(0);
        dropped.set(0);
        delayed.set(0);
        duplicated.set(0);
        corrupted.set(0);
    }

    public String summary() {
        long total = received.get();
        long dropCount = dropped.get();
        double observedLoss = total == 0 ? 0.0 : (dropCount * 100.0) / total;

        return String.format(
                Locale.US,
                "received=%d | forwarded=%d | dropped=%d (observedLoss=%.2f%%) | delayed=%d | duplicated=%d | corrupted=%d",
                total,
                forwarded.get(),
                dropCount,
                observedLoss,
                delayed.get(),
                duplicated.get(),
                corrupted.get()
        );
    }
}
