package com.aucourant.nativebridge;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

import com.aucourant.insights.Notice;

/** Posts a Notice: channels, a public version for the lock screen, and a tap that opens the app with a target. */
final class Notifier {
    static final String TARGET_EXTRA = "aucourantTarget";
    private static final String REPORTS = "reports";
    private static final String ALERTS = "alerts";

    private Notifier() {
    }

    /** Notifications are switched on for the app and, from Android 13, the permission is granted. */
    static boolean allowed(Context context) {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false;
        if (Build.VERSION.SDK_INT >= 33) {
            return context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
        }
        return true;
    }

    static void ensureChannels(Context context) {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = context.getSystemService(NotificationManager.class);
        if (nm == null) return;
        nm.createNotificationChannel(new NotificationChannel(REPORTS, "Reports", NotificationManager.IMPORTANCE_DEFAULT));
        nm.createNotificationChannel(new NotificationChannel(ALERTS, "Budget alerts", NotificationManager.IMPORTANCE_DEFAULT));
    }

    /** @param locked a lock is set: the lock screen shows only the public text. */
    static void post(Context context, Notice n, boolean locked) {
        if (n.text == null || !allowed(context)) return;
        ensureChannels(context);
        String channel = ALERTS.equals(n.channel) ? ALERTS : REPORTS;
        int id = n.key.hashCode();
        Intent launch = context.getPackageManager().getLaunchIntentForPackage(context.getPackageName());
        PendingIntent tap = null;
        if (launch != null) {
            launch.putExtra(TARGET_EXTRA, n.target);
            tap = PendingIntent.getActivity(context, id, launch, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        }
        NotificationCompat.Builder b = base(context, channel).setContentTitle("AuCourant").setContentText(n.text)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(n.text))
                .setAutoCancel(true)
                .setContentIntent(tap);
        if (locked) {
            b.setVisibility(NotificationCompat.VISIBILITY_PRIVATE);
            b.setPublicVersion(base(context, channel).setContentTitle("AuCourant").setContentText(n.publicText).build());
        }
        NotificationManagerCompat.from(context).notify(id, b.build());
    }

    private static NotificationCompat.Builder base(Context context, String channel) {
        // A white-on-transparent vector (res/drawable/ic_stat_aucourant.xml, copied in by the config plugin): the
        // launcher icon is adaptive and shows as a solid blob in the status bar.
        int icon = context.getResources().getIdentifier("ic_stat_aucourant", "drawable", context.getPackageName());
        return new NotificationCompat.Builder(context, channel).setSmallIcon(icon != 0 ? icon : android.R.drawable.stat_notify_chat)
                .setColor(0xFF0D5A40);
    }
}
