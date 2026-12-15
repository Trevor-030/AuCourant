package com.aucourant.insights;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * How far the phone's clock is from the network's, from the messages' phone time and sent time.
 * A wrong clock shifts every message by the same amount; a message the network held back only makes
 * its own gap larger. So the smallest absolute gap over the newest few messages is used.
 * A live scan reads one message at a time, so the newest stamped messages are kept between scans
 * ({@link #keep}, saved as {@link #toJson}).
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
        return gapMs(keep(new long[0][], dates, sents));
    }

    /**
     * @param pairs {phone time, sent time} pairs, as {@link #keep} returns them
     * @return the smallest absolute gap among the newest {@link #NEWEST} pairs, or null when there are none
     */
    public static Double gapMs(long[][] pairs) {
        long[][] list = keep(pairs, new long[0], new long[0]);
        Long best = null;
        for (long[] p : list) {
            long gap = p[0] - p[1];
            if (best == null || Math.abs(gap) < Math.abs(best)) best = gap;
        }
        return best == null ? null : (double) best;
    }

    /**
     * The newest {@link #NEWEST} stamped messages among those saved and those just read, newest first,
     * each message once.
     */
    public static long[][] keep(long[][] saved, long[] dates, long[] sents) {
        List<long[]> all = new ArrayList<>();
        for (long[] p : saved) add(all, p[0], p[1]);
        for (int i = 0; i < dates.length; i++) add(all, dates[i], sents[i]);
        all.sort((a, b) -> Long.compare(b[0], a[0]));
        return all.subList(0, Math.min(NEWEST, all.size())).toArray(new long[0][]);
    }

    private static void add(List<long[]> all, long date, long sent) {
        if (sent <= 0) return;
        for (long[] p : all) if (p[0] == date && p[1] == sent) return;
        all.add(new long[] {date, sent});
    }

    /** Pairs as a list of [date, sent] lists, for saving. */
    public static List<Object> toJson(long[][] pairs) {
        List<Object> out = new ArrayList<>();
        for (long[] p : pairs) out.add(Arrays.asList((double) p[0], (double) p[1]));
        return out;
    }

    /** Pairs from what {@link #toJson} saved; anything else gives none. */
    public static long[][] fromJson(Object saved) {
        List<long[]> out = new ArrayList<>();
        if (saved instanceof List) {
            for (Object o : (List<?>) saved) {
                if (!(o instanceof List) || ((List<?>) o).size() != 2) continue;
                Object d = ((List<?>) o).get(0);
                Object s = ((List<?>) o).get(1);
                if (d instanceof Number && s instanceof Number) out.add(new long[] {((Number) d).longValue(), ((Number) s).longValue()});
            }
        }
        return out.toArray(new long[0][]);
    }
}
