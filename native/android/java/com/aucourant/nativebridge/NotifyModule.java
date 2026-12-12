package com.aucourant.nativebridge;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

import androidx.annotation.NonNull;

import com.facebook.react.bridge.ActivityEventListener;
import com.facebook.react.bridge.Promise;
import com.facebook.react.bridge.ReactApplicationContext;
import com.facebook.react.bridge.ReactContextBaseJavaModule;
import com.facebook.react.bridge.ReactMethod;

/** Notification status, settings screens and the tap target. Posting is done by InsightsRunner. */
public class NotifyModule extends ReactContextBaseJavaModule implements ActivityEventListener {
    static final String NAME = "AuCourantNotify";
    private static final String PREFS = "aucourant_notify";
    private static final String ASKED = "asked";

    /** The latest target from a tap while the app was already running, until taken. */
    private volatile String pending;

    NotifyModule(ReactApplicationContext context) {
        super(context);
        context.addActivityEventListener(this);
    }

    @NonNull
    @Override
    public String getName() {
        return NAME;
    }

    private SharedPreferences prefs() {
        return getReactApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** 'granted' | 'denied' | 'ask' ('ask': Android 13+, not granted, never asked; JS calls markAsked() after it asks). */
    @ReactMethod
    public void status(Promise promise) {
        Context c = getReactApplicationContext();
        boolean granted = Notifier.allowed(c);
        if (granted) {
            promise.resolve("granted");
            return;
        }
        boolean canAsk = Build.VERSION.SDK_INT >= 33
                && c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                && !prefs().getBoolean(ASKED, false);
        promise.resolve(canAsk ? "ask" : "denied");
    }

    /** Called by the screens right after they ask for the permission. */
    @ReactMethod
    public void markAsked() {
        prefs().edit().putBoolean(ASKED, true).apply();
    }

    @ReactMethod
    public void openSettings() {
        Intent i = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, getReactApplicationContext().getPackageName());
        start(i);
    }

    @ReactMethod
    public void openDateSettings() {
        start(new Intent(Settings.ACTION_DATE_SETTINGS));
    }

    /** The weekly time or switch changed: set or cancel the alarm. */
    @ReactMethod
    public void rearm() {
        Context app = getReactApplicationContext().getApplicationContext();
        StoreModule.runOnWorker(() -> WeeklyAlarm.arm(app));
    }

    /** The target the app was opened with (a notification tap), or null; cleared once read. */
    @ReactMethod
    public void takeTarget(Promise promise) {
        String t = pending;
        pending = null;
        Activity a = getCurrentActivity();
        // A relaunch from recents redelivers the old intent with its extra: that is not a tap.
        boolean fromHistory = a != null && a.getIntent() != null && (a.getIntent().getFlags() & android.content.Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0;
        if (a != null && a.getIntent() != null && !fromHistory) {
            String fromIntent = a.getIntent().getStringExtra(Notifier.TARGET_EXTRA);
            if (fromIntent != null) {
                a.getIntent().removeExtra(Notifier.TARGET_EXTRA);
                if (t == null) t = fromIntent;
            }
        }
        promise.resolve(t);
    }

    private void start(Intent i) {
        try {
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getReactApplicationContext().startActivity(i);
        } catch (Throwable e) {
            CrashLog.record("Settings screen did not open", e.getClass().getSimpleName());
        }
    }

    @Override
    public void onNewIntent(Intent intent) {
        String t = intent == null ? null : intent.getStringExtra(Notifier.TARGET_EXTRA);
        if (t != null) {
            pending = t;
            intent.removeExtra(Notifier.TARGET_EXTRA);
        }
    }

    @Override
    public void onActivityResult(Activity activity, int requestCode, int resultCode, Intent data) {
    }
}
