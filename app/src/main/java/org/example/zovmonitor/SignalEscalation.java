package org.example.zovmonitor;

/**
 * Per type+frequency state for changes in the detector's *tentative* level.
 * Not a verified estimate of distance, threat, or drone proximity.
 */
public final class SignalEscalation {
    public enum Decision { NONE, FIRST, RISING, HIGH }

    public static final int STEP = 5;
    public static final int HIGH_LEVEL = 20;
    public static final long MIN_REPEAT_MS = 3500L;

    private int lastAnnouncedLevel = -1;
    private long lastAnnouncedAt = -1L;
    private boolean highAnnounced = false;

    /** Begin a new episode after a gap or user setting change. */
    public void reset() {
        lastAnnouncedLevel = -1;
        lastAnnouncedAt = -1L;
        highAnnounced = false;
    }

    /**
     * Called on every packet for the SAME frequency+kind. Rising checks use the
     * last ANNOUNCED value, not just the preceding packet, so 12->14->17
     * announces 17 once, rather than losing two smaller steps.
     *
     * The category checkbox and threshold are respected on every packet.
     * HIGH is announced once per episode and takes precedence over STEP.
     */
    public Decision observe(int level, int threshold, boolean categoryEnabled,
                            long nowElapsed, boolean newEpisode) {
        if (newEpisode) reset();
        if (!categoryEnabled || level < 0 || level > 31
                || level < Math.max(1, Math.min(31, threshold))) {
            return Decision.NONE;
        }

        if (lastAnnouncedLevel < 0) {
            remember(level, nowElapsed);
            if (level >= HIGH_LEVEL) {
                highAnnounced = true;
                return Decision.HIGH;
            }
            return Decision.FIRST;
        }

        // If a previously lower episode reaches 20, announce this promptly,
        // even if the latest rise is smaller than the normal five-level step.
        if (level >= HIGH_LEVEL && !highAnnounced) {
            highAnnounced = true;
            remember(level, nowElapsed);
            return Decision.HIGH;
        }

        boolean cooldownExpired = lastAnnouncedAt < 0 ||
                nowElapsed - lastAnnouncedAt >= MIN_REPEAT_MS;
        if (level >= lastAnnouncedLevel + STEP && cooldownExpired) {
            remember(level, nowElapsed);
            return Decision.RISING;
        }
        // Do not re-announce a signal merely because it dipped and recovered.
        return Decision.NONE;
    }

    private void remember(int level, long nowElapsed) {
        lastAnnouncedLevel = level;
        lastAnnouncedAt = nowElapsed;
    }
}
