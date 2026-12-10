package com.aucourant.insights;

/** Calendar days as `YYYY-MM-DD` text, with plain arithmetic (no java.time, no time zones). */
final class Days {
    private Days() {
    }

    /** Days since 1970-01-01. */
    static long epochDay(String iso) {
        long y = Long.parseLong(iso.substring(0, 4));
        long m = Long.parseLong(iso.substring(5, 7));
        long d = Long.parseLong(iso.substring(8, 10));
        y -= m <= 2 ? 1 : 0;
        long era = Math.floorDiv(y, 400);
        long yoe = y - era * 400;
        long doy = (153 * (m + (m > 2 ? -3 : 9)) + 2) / 5 + d - 1;
        long doe = yoe * 365 + yoe / 4 - yoe / 100 + doy;
        return era * 146097 + doe - 719468;
    }

    static String fromEpochDay(long z) {
        z += 719468;
        long era = Math.floorDiv(z, 146097);
        long doe = z - era * 146097;
        long yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365;
        long y = yoe + era * 400;
        long doy = doe - (365 * yoe + yoe / 4 - yoe / 100);
        long mp = (5 * doy + 2) / 153;
        long d = doy - (153 * mp + 2) / 5 + 1;
        long m = mp < 10 ? mp + 3 : mp - 9;
        if (m <= 2) y++;
        return pad(y, 4) + "-" + pad(m, 2) + "-" + pad(d, 2);
    }

    private static String pad(long n, int width) {
        StringBuilder s = new StringBuilder(Long.toString(n));
        while (s.length() < width) s.insert(0, '0');
        return s.toString();
    }

    static String addDays(String iso, int n) {
        return fromEpochDay(epochDay(iso) + n);
    }

    /** 0 = Sunday .. 6 = Saturday, like JavaScript's getDay(). */
    static int weekday(String iso) {
        return (int) Math.floorMod(epochDay(iso) + 4, 7L);
    }

    /** Minutes since 1970-01-01 00:00 of a date and a `HH:MM` time (a missing time is midnight). */
    static long minutes(String iso, String time) {
        long m = 0;
        if (time != null && time.length() >= 5) m = Long.parseLong(time.substring(0, 2)) * 60 + Long.parseLong(time.substring(3, 5));
        return epochDay(iso) * 1440 + m;
    }

    static long minutes(String iso, int minuteOfDay) {
        return epochDay(iso) * 1440 + minuteOfDay;
    }
}
