package com.udpprojects.proxy.core;

import java.util.Locale;

public class NetworkRules {

    private volatile double lossPercent;
    private volatile long delayMs;
    private volatile long jitterMs;
    private volatile double duplicatePercent;
    private volatile double corruptPercent;
    private volatile boolean verbose;

    public NetworkRules() {
        this.lossPercent = 0.0;
        this.delayMs = 0;
        this.jitterMs = 0;
        this.duplicatePercent = 0.0;
        this.corruptPercent = 0.0;
        this.verbose = true;
    }

    public double getLossPercent() {
        return lossPercent;
    }

    public void setLossPercent(double lossPercent) {
        if (lossPercent < 0.0 || lossPercent > 100.0) {
            throw new IllegalArgumentException("Loss percent must be between 0 and 100.");
        }
        this.lossPercent = lossPercent;
    }

    public long getDelayMs() { return delayMs; }

    public void setDelayMs(long delayMs) {
        if (delayMs < 0) {
            throw new IllegalArgumentException("Delay must be >= 0 ms.");
        }
        this.delayMs = delayMs;
    }

    public long getJitterMs() {
        return jitterMs;
    }

    public void setJitterMs(long jitterMs) {
        if (jitterMs < 0) {
            throw new IllegalArgumentException("Jitter must be >= 0 ms.");
        }
        this.jitterMs = jitterMs;
    }

    public double getDuplicatePercent() {
        return duplicatePercent;
    }

    public void setDuplicatePercent(double duplicatePercent) {
        if (duplicatePercent < 0.0 || duplicatePercent > 100.0) {
            throw new IllegalArgumentException("Duplicate percent must be between 0 and 100.");
        }
        this.duplicatePercent = duplicatePercent;
    }

    public double getCorruptPercent() {
        return corruptPercent;
    }

    public void setCorruptPercent(double corruptPercent) {
        if (corruptPercent < 0.0 || corruptPercent > 100.0) {
            throw new IllegalArgumentException("Corrupt percent must be between 0 and 100.");
        }
        this.corruptPercent = corruptPercent;
    }

    public boolean isVerbose() {
        return verbose;
    }

    public void setVerbose(boolean verbose) {
        this.verbose = verbose;
    }

    public void reset() {
        this.lossPercent = 0.0;
        this.delayMs = 0;
        this.jitterMs = 0;
        this.duplicatePercent = 0.0;
        this.corruptPercent = 0.0;
    }

    public String summary() {
        return String.format(
                Locale.US,
                "loss=%.1f%%, delay=%dms, jitter=%dms, duplicate=%.1f%%, corrupt=%.1f%%, verbose=%s",
                lossPercent,
                delayMs,
                jitterMs,
                duplicatePercent,
                corruptPercent,
                verbose ? "on" : "off"
        );
    }
}
