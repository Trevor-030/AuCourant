package com.aucourant.nativebridge;

import android.content.Context;

import com.aucourant.insights.Budgets;
import com.aucourant.insights.Notice;
import com.aucourant.insights.Notices;
import com.aucourant.sorting.Json;
import com.aucourant.sorting.Model;
import com.aucourant.sorting.NetworkScope;
import com.aucourant.store.AuCourantDatabase;
import com.aucourant.store.Kinds;
import com.aucourant.store.RecordEntity;
import com.aucourant.store.Scanner;
import com.aucourant.store.StoreDao;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Reads Room, asks Notices what is due, writes the sent log and posts. Personal use with real
 * messages only. Never throws: a problem is recorded and the save or scan carries on.
 */
final class InsightsRunner {
    private InsightsRunner() {
    }

    /** After a save or scan. `silent` writes due keys without posting (first scan, rescan). */
    static void afterSave(Context context, boolean silent) {
        afterSave(context, silent, null);
    }

    /** `useTypeFallback` stands in for the saved use type when the screens have not saved it yet (the first scan). */
    static void afterSave(Context context, boolean silent, String useTypeFallback) {
        run(context, silent, false, useTypeFallback);
    }

    /** The weekly report, when its time has come. */
    static void weekly(Context context, boolean silent) {
        run(context, silent, true, null);
    }

    private static void run(Context context, boolean silent, boolean weekly, String useTypeFallback) {
        try {
            AuCourantDatabase db = AuCourantDatabase.get(context);
            List<Notice>[] due = newHolder();
            db.runInTransaction(() -> due[0] = decide(db.dao(), weekly, useTypeFallback));
            if (silent || due[0].isEmpty()) return;
            boolean locked = db.dao().lock() != null;
            for (Notice n : due[0]) Notifier.post(context, n, locked);
        } catch (Throwable e) {
            CrashLog.record("Notifications failed", e.getClass().getSimpleName());
        }
    }

    @SuppressWarnings("unchecked")
    private static List<Notice>[] newHolder() {
        return (List<Notice>[]) new List[1];
    }

    private static List<Notice> decide(StoreDao dao, boolean weekly, String useTypeFallback) {
        // Lists and the data source belong to the chosen network; the other settings are shared.
        String net = Scanner.network(dao);
        Object useType = setting(dao, "useType");
        if (!(useType instanceof String)) useType = useTypeFallback;
        if (!"personal".equals(useType) || !"messages".equals(setting(dao, NetworkScope.setting(net, "dataSource")))) return Collections.emptyList();

        Notices.Input in = new Notices.Input();
        in.txs = new ArrayList<>();
        for (RecordEntity r : dao.all(NetworkScope.list(net, Kinds.PTXS))) in.txs.add(Model.PTx.fromJson(Model.asMap(Json.parse(r.json))));
        in.categories = new ArrayList<>();
        for (RecordEntity r : dao.all(NetworkScope.list(net, Kinds.CATEGORIES))) in.categories.add(Model.Category.fromJson(Model.asMap(Json.parse(r.json))));
        in.budgets = new ArrayList<>();
        for (RecordEntity r : dao.all(NetworkScope.list(net, Kinds.BUDGET))) {
            Budgets.Budget b = Budgets.Budget.fromJson(Model.asMap(Json.parse(r.json)));
            if (b.amount > 0) in.budgets.add(b);
        }
        in.sent = new HashSet<>();
        for (RecordEntity r : dao.all(NetworkScope.list(net, Kinds.NOTICES))) in.sent.add(r.id);

        Calendar now = Calendar.getInstance();
        in.today = String.format(Locale.ROOT, "%04d-%02d-%02d", now.get(Calendar.YEAR), now.get(Calendar.MONTH) + 1, now.get(Calendar.DAY_OF_MONTH));
        in.minutesNow = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
        in.budgetsOn = flag(setting(dao, "notifyBudgets"));
        in.waitingOn = flag(setting(dao, "notifyWaiting"));
        in.weeklyOn = flag(setting(dao, "notifyWeekly"));
        in.weeklyDay = weeklyDay(setting(dao, "weeklyDay"));
        in.weeklyMinutes = minutes(setting(dao, "weeklyTime"));

        List<Notice> out = new ArrayList<>();
        if (weekly) {
            Notice w = Notices.weeklyDue(in);
            if (w != null) out.add(w);
        } else {
            out = Notices.afterSave(in);
        }
        List<Notice> post = new ArrayList<>();
        List<RecordEntity> keys = new ArrayList<>();
        List<String> remove = new ArrayList<>();
        for (Notice n : out) {
            if ("!waiting".equals(n.key)) {
                remove.add("waiting");
                continue;
            }
            keys.add(new RecordEntity(NetworkScope.list(net, Kinds.NOTICES), n.key, 0, "true"));
            post.add(n);
        }
        if (!keys.isEmpty()) dao.upsert(keys);
        if (!remove.isEmpty()) dao.delete(NetworkScope.list(net, Kinds.NOTICES), remove);
        return post;
    }

    /** The weekly report's settings: day 1 (Monday) to 7 (Sunday) and minutes since midnight, or null when switched off. */
    static int[] weeklySchedule(Context context) {
        StoreDao dao = AuCourantDatabase.get(context).dao();
        if (!flag(setting(dao, "notifyWeekly"))) return null;
        Object day = setting(dao, "weeklyDay");
        return new int[] {weeklyDay(day), minutes(setting(dao, "weeklyTime"))};
    }

    private static int weeklyDay(Object day) {
        return day instanceof Number ? ((Number) day).intValue() : 1;
    }

    private static Object setting(StoreDao dao, String key) {
        RecordEntity r = dao.one(Kinds.SETTINGS, key);
        return r == null ? null : Json.parse(r.json);
    }

    private static boolean flag(Object v) {
        return !Boolean.FALSE.equals(v);
    }

    /** "HH:MM" to minutes since midnight; 08:00 when missing or odd. */
    private static int minutes(Object v) {
        if (v instanceof String) {
            String[] p = ((String) v).split(":");
            if (p.length == 2) {
                try {
                    int h = Integer.parseInt(p[0].trim());
                    int m = Integer.parseInt(p[1].trim());
                    if (h >= 0 && h < 24 && m >= 0 && m < 60) return h * 60 + m;
                } catch (NumberFormatException ignored) {
                    // falls through to the default
                }
            }
        }
        return 8 * 60;
    }
}
