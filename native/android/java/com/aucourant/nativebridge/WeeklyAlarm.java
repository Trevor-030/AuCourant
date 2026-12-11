package com.aucourant.nativebridge;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

import java.util.Calendar;

/** Sets or cancels the one alarm that wakes InsightsReceiver for the weekly report. */
final class WeeklyAlarm {
    static final String ACTION = "com.aucourant.WEEKLY";

    private WeeklyAlarm() {
    }

    /** Arms the next weekly time from the saved settings, or cancels when the report is off. Never throws. */
    static void arm(Context context) {
        try {
            Context app = context.getApplicationContext();
            AlarmManager alarms = (AlarmManager) app.getSystemService(Context.ALARM_SERVICE);
            if (alarms == null) return;
            PendingIntent pi = intent(app);
            int[] schedule = InsightsRunner.weeklySchedule(app);
            if (schedule == null) {
                alarms.cancel(pi);
                return;
            }
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextTime(System.currentTimeMillis(), schedule[0], schedule[1]), pi);
        } catch (Throwable e) {
            CrashLog.record("Weekly alarm failed", e.getClass().getSimpleName());
        }
    }

    /** The first moment after `now` that is `day` (1 Monday to 7 Sunday) at `minutes` past midnight, local time. */
    static long nextTime(long now, int day, int minutes) {
        int d = Math.max(1, Math.min(7, day));
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(now);
        c.set(Calendar.HOUR_OF_DAY, minutes / 60);
        c.set(Calendar.MINUTE, minutes % 60);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        int today = (c.get(Calendar.DAY_OF_WEEK) + 5) % 7 + 1; // Calendar: Sunday 1; here Monday 1
        c.add(Calendar.DAY_OF_MONTH, (d - today + 7) % 7);
        if (c.getTimeInMillis() <= now) c.add(Calendar.DAY_OF_MONTH, 7);
        return c.getTimeInMillis();
    }

    private static PendingIntent intent(Context app) {
        Intent i = new Intent(ACTION).setClass(app, InsightsReceiver.class);
        return PendingIntent.getBroadcast(app, 0, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
