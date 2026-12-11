package com.aucourant.nativebridge;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * The weekly report. Hears the alarm (com.aucourant.WEEKLY) and, to re-arm it, the system's boot, clock,
 * time zone and app-update broadcasts. Not exported: the alarm uses an explicit PendingIntent.
 * Declared in the manifest by plugins/with-aucourant-native.js.
 */
public class InsightsReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        Context app = context.getApplicationContext();
        PendingResult pending = goAsync();
        try {
            StoreModule.runOnWorker(() -> {
                try {
                    InsightsRunner.weekly(app, false);
                    WeeklyAlarm.arm(app);
                } catch (Throwable e) {
                    CrashLog.record("Weekly report failed", e.getClass().getSimpleName());
                } finally {
                    pending.finish();
                }
            });
        } catch (Throwable e) {
            CrashLog.record("Weekly report failed", e.getClass().getSimpleName());
            pending.finish();
        }
    }
}
