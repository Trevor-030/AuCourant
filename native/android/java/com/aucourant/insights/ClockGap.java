package com.aucourant.insights;

import java.util.Arrays;

/**
 * How far the phone's clock is from the network's, from the messages' phone time and sent time.
 * A wrong clock shifts every message by the same amount; a message the network held back only makes
 * its own gap larger. So the smallest absolute gap over the newest few messages is used.
 */
public final class ClockGap {
    /** How many of the newest stamped messages are compared. */
    public static final int NEWEST = 5;

    private ClockGap() {
    }

    /**
     * @param dates phone time of each message (ms), any order
     * @param sents network sent time of each message (ms), same order; 0 or less when unknown
     * @return phone time minus network time with the smallest absolute value among the newest {@link #NEWEST}
     *         messages that have a sent time, or null when none has
     */
    public static Double gapMs(long[] dates, long[] sents) {
        int count = 0;
        long[][] stamped = new long[dates.length][];
        for (int i = 0; i < dates.length; i++) if (sents[i] > 0) stamped[count++] = new long[] {dates[i], sents[i]};
        if (count == 0) return null;
        long[][] list = Arrays.copyOf(stamped, count);
        Arrays.sort(list, (a, b) -> Long.compare(b[0], a[0]));
        Long best = null;
        for (int i = 0; i < Math.min(NEWEST, count); i++) {
            long gap = list[i][0] - list[i][1];
            if (best == null || Math.abs(gap) < Math.abs(best)) best = gap;
        }
        return (double) best;
    }
}
